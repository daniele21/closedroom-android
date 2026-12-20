"""Device-free evidence contract tests. Never call real helpers or a device."""
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest


class SessionTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.probe = self.root / "tools/probe"
        self.probe.mkdir(parents=True)
        self.runner = self.probe / "run_g1_session.sh"
        shutil.copy(Path(__file__).with_name(self.runner.name), self.runner)
        for name in ["doctor.sh", "build_probe.sh", "cleanup.sh"]:
            self.stub(name, ":")
        self.stub("git", "echo 123abc")
        self.stub("pgrep", 'exit "${FAKE_PGREP:-1}"')
        self.stub("fake-adb", r"""
case "$*" in
    "shell id -u") echo "${FAKE_UID:-2000}";;
    *ro.product.model) printf '%s\n' 'touch PWNED';;
    *ro.build.fingerprint) printf '%s\n' 'build`data' 'other';;
    *pgrep*)
        case "${FAKE_CLEANUP:-ok}" in
            offline) exit 1;;
            residue) echo residue;;
            ok)
                # Execute the actual POSIX check with absent fixture paths and a stub pgrep.
                script=$(printf '%s' "$2" | sed 's@/data/local/tmp/@./@g;s@/sdcard/Download/@./@g')
                sh -c "$script";;
        esac;;
    *) echo fixture;;
esac""")
        self.stub("run_capture.sh", r"""
echo started >> starts
echo "diagnostic: PRIVATE_TEXT" >&2
[ "${FAKE_EXIT:-0}" = 0 ] || exit "$FAKE_EXIT"
[ "${FAKE_MARKER:-ok}" = ok ] || exit 0
frame=2
if [ "$3" = stereo ]; then frame=4; fi
bytes=$(( ($2 + ${OFFSET:-0}) * 48000 * frame ))
echo "CRPROBE result=ok source=$1 bytes=$bytes non_zero_samples=${NONZERO:-2400} peak_abs=5 output=fixture.wav"
""")

    def stub(self, name, body):
        script = self.probe / name
        script.write_text("#!/bin/sh\nset -eu\n" + body + "\n")
        script.chmod(0o700)

    @staticmethod
    def replies(route="yes", screen="yes", live="yes", remote="intelligible",
                leakage="no", mic="yes", ended="yes", runs=3):
        one = ["yes", "yes", "", ended, mic, route, screen, live, "intelligible", remote, leakage]
        return "\n".join(one * runs) + "\n"

    def session(self, answers=None, expected=0, profile="", **extra):
        evidence_dir = self.probe / "evidence/local"
        previous = set(evidence_dir.glob("*.md"))
        env = dict(PATH=f"{self.probe}:{os.environ['PATH']}", ADB=str(self.probe / "fake-adb"),
                   G1_ROUTE="bluetooth", G1_SCREEN_STATE="screen-off")
        env.update(extra)
        replies = self.replies() if answers is None else answers
        if env["G1_ROUTE"] == "bluetooth":
            replies = profile + "\n" + replies
        result = subprocess.run(["bash", self.runner], cwd=self.root, env=env,
                                input=replies,
                                capture_output=True, text=True, timeout=8)
        self.assertEqual(result.returncode, expected, result.stderr)
        created = set(evidence_dir.glob("*.md")) - previous
        self.assertEqual(len(created), 1)
        evidence = created.pop().read_text()
        self.assertNotIn("PRIVATE_TEXT", evidence)
        self.assertFalse((self.root / "PWNED").exists())
        return evidence

    def test_exact_route_eligibility_and_literal_metadata(self):
        for config in [{}, dict(G1_ROUTE="earpiece", G1_SCREEN_STATE="foreground",
                                G1_CHANNELS="mono", G1_DURATION_SECONDS="120")]:
            evidence = self.session(**config)
            self.assertIn("source_revision: `123abc`", evidence)
            self.assertIn("build_fingerprint: `build_data other`", evidence)
            self.assertIn("model: `touch PWNED`", evidence)
            self.assertEqual(evidence.count("cleanup_verified: `yes`"), 3)
            self.assertIn("session_result: `ROUTE_GO`", evidence)
            self.assertEqual(evidence.count("call_ended: `yes`"), 3)
            self.assertEqual(evidence.count("microphone_restored: `yes`"), 3)
            if config:
                self.assertNotIn("bluetooth_profile:", evidence)
            else:
                self.assertIn("bluetooth_profile: `unknown`", evidence)

    def test_bluetooth_profile_is_categorical(self):
        for profile in ("classic", "le", "unknown"):
            evidence = self.session(profile="not-a-profile\n" + profile)
            self.assertIn(f"bluetooth_profile: `{profile}`", evidence)
            self.assertNotIn("not-a-profile", evidence)

    def test_hangup_and_recovery_required_before_listening(self):
        for flags, code in [(dict(ended="no"), 7), (dict(mic="no"), 8), (dict(mic="unknown"), 8)]:
            evidence = self.session(self.replies(**flags), expected=code)
            self.assertIn("cleanup_verified: `yes`", evidence)
            self.assertNotIn("local_voice:", evidence)
            self.assertNotIn("## Run 2", evidence)
            self.assertNotIn("session_result:", evidence)

    def test_controls_cannot_qualify(self):
        for config in [dict(G1_RUNS="1"), dict(G1_RUNS="2"), dict(G1_SOURCE="mic"),
                       dict(G1_ROUTE="speaker"), dict(G1_SCREEN_STATE="foreground"),
                       dict(G1_CARRIER_MODE="vowifi")]:
            evidence = self.session(self.replies(runs=int(config.get("G1_RUNS", 3))), **config)
            self.assertIn("session_result: `DIAGNOSTIC`", evidence)

    def test_no_capture_without_affirmation_or_on_eof(self):
        for answers, code in [("no\n", 3), ("yes\nno\n", 3), ("yes\nyes\nno\n", 3), ("", 1)]:
            self.session(answers, expected=code)
        self.session(expected=3, FAKE_UID="0")
        self.assertFalse((self.root / "starts").exists())

    def test_unknown_or_missing_evidence(self):
        for flags in [dict(route="unknown"), dict(screen="no"),
                      dict(remote="present"), dict(leakage="yes")]:
            evidence = self.session(self.replies(**flags))
            self.assertIn("session_result: `NOT_GO`", evidence)
        self.assertNotIn("session_result:", self.session(self.replies(live="no"), expected=6))

    def test_missing_or_unusable_payload(self):
        for config in [dict(FAKE_MARKER="absent"), dict(OFFSET="-2"),
                       dict(OFFSET="2"), dict(NONZERO="0"), dict(FAKE_EXIT="17")]:
            evidence = self.session(expected=int(config.get("FAKE_EXIT", 4)), **config)
            self.assertIn("capture_status: `FAIL`", evidence)
            self.assertNotIn("session_result:", evidence)

    def test_cleanup_preserves_unrelated_files(self):
        target = self.root / "ClosedRoomProbe"
        target.mkdir()
        owned = target / "closedroom-voice-call-stereo-20261220-135901.wav"
        owned.touch()
        foreign = target / "closedroom-family.wav"
        foreign.touch()
        self.stub("cleanup-adb", r"""
case "$*" in
    *"dir=/sdcard/"*)
        script=$(printf '%s' "$2" | sed 's@/sdcard/Download/@./@g')
        sh -c "$script";;
esac""")
        def clean():
            return subprocess.run(["bash", Path(__file__).with_name("cleanup.sh").resolve()],
                cwd=self.root, env=dict(PATH=os.environ["PATH"], ADB=str(self.probe / "cleanup-adb")),
                capture_output=True, timeout=5).returncode
        self.assertNotEqual(clean(), 0)
        self.assertFalse(owned.exists())
        self.assertTrue(foreign.exists())
        foreign.unlink()
        self.assertEqual(clean(), 0)
        self.assertFalse(target.exists())
        self.assertEqual(clean(), 0)

    def test_unverified_cleanup_stops_session(self):
        for flags in [dict(FAKE_CLEANUP="offline"), dict(FAKE_CLEANUP="residue"),
                      dict(FAKE_PGREP="0"), dict(FAKE_PGREP="2")]:
            evidence = self.session(expected=5, **flags)
            self.assertIn("cleanup_verified: `no`", evidence)
            self.assertNotIn("session_result:", evidence)
            self.assertNotIn("## Run 2", evidence)


if __name__ == "__main__":
    unittest.main()
