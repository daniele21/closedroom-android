package app.closedroom.audiolab;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public final class SignalTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
    private static void reject(Runnable fn) {
        try { fn.run(); } catch (IllegalArgumentException ok) { return; }
        throw new AssertionError("Invalid input accepted");
    }
    private static ByteBuffer tone(int n, int left, int right) {
        ByteBuffer data = ByteBuffer.allocate(n * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < n; i++) {
            int sign = (i % 2 == 0) ? 1 : -1;
            data.putShort((short) (sign * left)).putShort((short) (sign * right));
        }
        data.flip();
        return data;
    }
    private static Signal stereo(int l, int r) {
        Signal s = new Signal(48000, 2);
        s.feed(tone(48000, l, r));
        return s.finish();
    }
    public static void main(String[] args) {
        Signal same = stereo(16384, 16384);
        check(same.identical() && same.correlation() == 1 && same.millis() == 1000);
        check(Math.abs(same.db(0) + 6.0206) < 0.0001 && same.silence(1) == 0);
        check(same.note().contains("identici"));
        Signal inverse = stereo(2000, -4000);
        check(!inverse.identical() && inverse.correlation() == -1 && inverse.note().contains("correlati"));
        Signal missing = stereo(0, 1000);
        check(missing.silence(0) == 100 && Double.isNaN(missing.correlation()));
        check(missing.note().contains("sotto soglia"));
        Signal silent = stereo(0, 0);
        check(silent.silence(1) == 100 && silent.report(0).contains("pearson=undefined"));
        check(stereo(103, 104).silence(0) == 100 && stereo(103, 104).silence(1) == 0);
        Signal alternating = new Signal(48000, 2);
        alternating.feed(tone(48000, 5000, 0));
        alternating.feed(tone(48000, 0, 5000));
        alternating.finish();
        check(alternating.correlation() == 0 && alternating.silence(1) == 50);
        String report = alternating.report(60000);
        check(report.contains("delta_ms=-58000") && report.contains("voices=unverified"));
        for (String line : report.split("\n"))
            check(line.matches("(closedroom_lab|rate_hz|channels|duration_ms|threshold_dbfs|expected_ms|delta_ms|rms_dbfs_[12]|quiet_pct_[12]|identical|pearson|voices|route)=[a-z0-9.\\-]+"));
        Signal mono = new Signal(8000, 1);
        mono.feed(ByteBuffer.allocate(320));
        mono.feed(ByteBuffer.wrap(new byte[] {0, (byte) 128}));
        mono.finish();
        check(mono.bins() == 2 && mono.envelope[0][1] == 32768 && !mono.identical());
        check(Math.abs(mono.silence(0) - 100.0 * 160 / 161) < 0.001);
        reject(() -> new Signal(48000, 3));
        reject(() -> new Signal(0, 1));
        reject(() -> new Signal(8000, 1).finish());
        reject(() -> new Signal(16000, 2).feed(ByteBuffer.allocate(2)));
        Signal longRun = new Signal(48000, 2);
        ByteBuffer one = tone(48000, 12000, 4000);
        for (int i = 0; i < 1800; i++) {
            one.rewind();
            longRun.feed(one);
        }
        longRun.finish();
        check(longRun.millis() == 1800000 && longRun.bins() <= 512);
        for (int i = 0; i < longRun.bins(); i++) check(longRun.envelope[1][i] == 4000);
        check(longRun.report(1800000).contains("delta_ms=0"));
        System.out.println("Signal checks OK, including 30 min stereo PCM at 48 kHz");
    }
}
