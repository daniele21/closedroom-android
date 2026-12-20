package app.closedroom.audiolab;

import android.app.Activity;
import android.content.Intent;
import android.content.res.AssetFileDescriptor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;

public final class Lab extends Activity {
    static final int BLUE = 0xff164fc2, TEAL = 0xff006d65;
    private static final int INK = 0xff102645, DIM = 0xff435976;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private Future<?> job;
    private int revision;
    private LinearLayout body;
    private ScrollView scroll;
    private TextView status;
    private MediaPlayer player;
    private boolean ready, visible;
    private String export;
    private Uri shared;
    private final Handler timer = new Handler(android.os.Looper.getMainLooper());
    private MediaRecorder recorder;
    private ParcelFileDescriptor memo;
    private boolean checking;

    private int dp(int x) { return Math.round(x * getResources().getDisplayMetrics().density); }
    private TextView text(String label, int size, int color) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setPadding(0, dp(5), 0, dp(5));
        if (size >= 19) t.setTypeface(null, Typeface.BOLD);
        body.addView(t);
        return t;
    }

    private Button action(String title, boolean primary, Runnable fn) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(title);
        b.setTextSize(16);
        b.setTextColor(primary ? 0xffffffff : BLUE);
        b.setMinimumHeight(dp(50));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(14));
        bg.setColor(primary ? BLUE : 0xffe1ebff);
        b.setBackground(bg);
        b.setOnClickListener(v -> fn.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        body.addView(b, lp);
        return b;
    }

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xfff6f9ff);
        scroll.setOnApplyWindowInsetsListener((v, i) -> {
            v.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(),
                i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom());
            return i;
        });
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(22), dp(14), dp(22), dp(32));
        scroll.addView(body);
        setContentView(scroll);
        if (Intent.ACTION_SEND.equals(getIntent().getAction())) {
            try {
                Uri u = (Uri) getIntent().getParcelableExtra(Intent.EXTRA_STREAM);
                if (u != null && "content".equals(u.getScheme())) shared = u;
            } catch (RuntimeException ignored) { /* Fall back to the local picker. */ }
        }
        sample(true).delete();
        home("");
    }

    private void reset(String title) {
        discard();
        revision++;
        if (job != null) job.cancel(true);
        ready = false;
        if (player != null) player.release();
        player = null;
        body.removeAllViews();
        scroll.scrollTo(0, 0);
        text("CLOSEDROOM     /     AUDIO LAB    0.4.1", 13, BLUE).setLetterSpacing(.08f);
        text(title, 28, INK);
    }

    private void home(String message) {
        checking = false;
        reset("Audio Lab");
        if (!message.isEmpty()) text(message, 16, 0xff9f3308);
        if (sample(false).exists()) {
            action("Riascolta e analizza la prova", true, () -> {
                if (audio().getMode() == AudioManager.MODE_NORMAL) open(Uri.fromFile(sample(false)));
                else home("Riaggancia prima di ascoltare.");
            });
            action("Elimina la prova", false, () -> new android.app.AlertDialog.Builder(this)
                .setMessage("Eliminare la registrazione locale?")
                .setPositiveButton("Elimina", (d, w) -> home(sample(false).delete() ? "Prova eliminata." : "Eliminazione non riuscita."))
                .setNegativeButton("Annulla", null).show());
        }
        text("Registrazione telefonica sospesa", 19, INK);
        text("Il microfono può essere silenziato durante la chiamata. Usa il test del microfono solo dopo aver riagganciato.", 16, DIM);
        action("Controlla Bluetooth", true, this::checkRoute);
        text("Apri una registrazione di prova e controlla se si capiscono entrambe le voci.", 17, DIM);
        if (shared != null) action("Analizza il file condiviso", true, () -> open(shared));
        action("Apri audio locale", shared == null, () -> pick(new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .setType("audio/*").putExtra(Intent.EXTRA_MIME_TYPES,
                new String[]{"audio/*","application/octet-stream","video/mp4"}), 1));
        action("Prova con due toni", false, () -> open(null));
        text("Nessun accesso alla rete o alla linea telefonica.", 14, TEAL);
    }

    private AudioManager audio() { return getSystemService(AudioManager.class); }

    private String route() {
        if (Build.VERSION.SDK_INT < 31) return "Percorso non disponibile su questa versione.";
        AudioDeviceInfo d = audio().getCommunicationDevice();
        if (d == null) return "Percorso di comunicazione sconosciuto";
        switch (d.getType()) {
            case AudioDeviceInfo.TYPE_BLUETOOTH_SCO: return "Bluetooth classico";
            case AudioDeviceInfo.TYPE_BLE_HEADSET: return "Cuffie Bluetooth LE";
            case AudioDeviceInfo.TYPE_BUILTIN_EARPIECE: return "Auricolare del telefono";
            case AudioDeviceInfo.TYPE_BUILTIN_SPEAKER: return "Altoparlante";
            default: return "Altro dispositivo";
        }
    }

    private void checkRoute() {
        checking = true;
        reset("Controllo Bluetooth");
        try { text(route(), 20, TEAL); }
        catch (RuntimeException e) { text("Percorso sconosciuto", 17, DIM); }
        text("È il percorso di comunicazione segnalato ora da Android. Non conferma che la voce remota sia registrabile.", 15, DIM);
        boolean granted = checkSelfPermission("android.permission.CAPTURE_AUDIO_OUTPUT") == 0;
        text(granted ? "Accesso di sistema da verificare" : "Audio telefonata non accessibile", 18, INK);
        text("Dopo aver riagganciato puoi verificare se il microfono funziona.", 16, DIM);
        action("Aggiorna percorso", false, this::checkRoute);
        action("Test microfono · 10 secondi", true, this::startMemo);
        action("Torna al laboratorio", false, () -> home(""));
        status = text("Il test si cancella quando lasci questa schermata.", 15, DIM);
    }

    private File sample(boolean pending) {
        return new File(getNoBackupFilesDir(), pending ? "trial.partial" : "trial.m4a");
    }

    private void startMemo() {
        if (!visible || audio().getMode() != AudioManager.MODE_NORMAL) {
            status.setText("Termina la chiamata o la comunicazione audio prima del test.");
            return;
        }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != 0) {
            status.setText("Dopo il consenso, premi di nuovo Test microfono per iniziare.");
            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, 3);
            return;
        }
        reset("Test microfono");
        try {
            // Unlink before writing. Only the open file descriptor keeps the memo alive.
            File tmp = File.createTempFile("memo", ".m4a", getCacheDir());
            memo = ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_WRITE);
            if (!tmp.delete()) throw new IOException();
            recorder = new MediaRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setOutputFile(memo.getFileDescriptor());
            recorder.setMaxDuration(11000);
            recorder.prepare();
            recorder.start();
            status = text("Registrazione locale in corso. Pronuncia una breve frase.", 17, TEAL);
            action("Stop e riascolto", true, this::stopMemo);
            action("Annulla ed elimina", false, this::checkRoute);
            timer.post(new Runnable() {
                int ticks;
                public void run() {
                    if (recorder == null) return;
                    if (audio().getMode() != AudioManager.MODE_NORMAL) { checkRoute(); return; }
                    if (ticks++ >= 40) { stopMemo(); return; }
                    timer.postDelayed(this, 250);
                }
            });
        } catch (Exception e) { checkRoute(); status.setText("Microfono non disponibile."); }
    }

    private void stopMemo() {
        if (recorder == null) return;
        try {
            recorder.stop();
            recorder.release();
            recorder = null;
            timer.removeCallbacksAndMessages(null);
            body.removeAllViews();
            text("Verifica il microfono", 24, INK);
            text("Ascolta la frase prima di confermare che il microfono funziona.", 16, DIM);
            status = text("Preparazione…", 15, TEAL);
            Button play = action("Riascolta il test", true, () -> listen(1, 1, "Test locale"));
            action("Elimina e torna", false, this::checkRoute);
            player = new MediaPlayer();
            player.setDataSource(memo.getFileDescriptor(), 0, memo.getStatSize());
            player.setOnPreparedListener(p -> {
                if (player == p) { ready = true; status.setText("Ascolto disponibile"); }
            });
            player.setOnErrorListener((p, a, b) -> {
                if (p == player) playbackFailed(play);
                return true;
            });
            player.prepareAsync();
        } catch (Exception e) { checkRoute(); status.setText("Test incompleto. Riprova dopo la chiamata."); }
    }

    private void discard() {
        timer.removeCallbacksAndMessages(null);
        if (recorder != null) { recorder.release(); recorder = null; }
        if (memo != null) {
            try { memo.close(); } catch (IOException ignored) {}
            memo = null;
        }
    }

    private void pick(Intent i, int request) {
        try {
            startActivityForResult(i.addCategory(Intent.CATEGORY_OPENABLE)
                .putExtra(Intent.EXTRA_LOCAL_ONLY, true), request);
        } catch (android.content.ActivityNotFoundException e) {
            export = null;
            Toast.makeText(this, "Selettore di file non disponibile", Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        String payload = export;
        export = null;
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (!"content".equals(uri.getScheme())) return;
        if (request == 1) open(uri);
        if (request == 2 && payload != null) worker.submit(() -> {
            try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                if (out == null) throw new IOException();
                out.write(payload.getBytes(StandardCharsets.UTF_8));
            } catch (Exception e) {
                notice("Salvataggio non riuscito.");
                return;
            }
            notice("Report salvato. Nessun audio incluso.");
        });
    }

    private void notice(String message) {
        runOnUiThread(() -> { if (!isDestroyed()) Toast.makeText(this, message, Toast.LENGTH_LONG).show(); });
    }

    private AssetFileDescriptor input(Uri uri) throws IOException {
        if (uri != null && uri.equals(Uri.fromFile(sample(false))))
            return new AssetFileDescriptor(ParcelFileDescriptor.open(sample(false),
                ParcelFileDescriptor.MODE_READ_ONLY), 0, sample(false).length());
        AssetFileDescriptor fd = uri == null ? getAssets().openFd("stereo.wav")
            : getContentResolver().openAssetFileDescriptor(uri, "r");
        if (fd == null) throw new IOException();
        return fd;
    }

    private void open(Uri uri) {
        shared = null;
        reset("Analisi in corso…");
        text("Misuro durata, livelli e silenzio sul dispositivo.", 16, DIM);
        action("Annulla", false, () -> home(""));
        final int request = revision;
        job = worker.submit(() -> {
            try (AssetFileDescriptor fd = input(uri)) {
                Signal s = Decode.read(fd);
                runOnUiThread(() -> { if (request == revision) results(uri, s); });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (request == revision) home("Analisi non riuscita. Prova un WAV PCM16 locale mono o stereo, entro 60 minuti e 512 MiB.");
                });
            }
        });
    }

    private void results(Uri uri, Signal s) {
        job = null;
        reset(uri == null ? "Controllo stereo" : "Risultati");
        text(Signal.decimal(s.millis() / 1000.0) + " s   ·   " + s.rate + " Hz   ·   " +
            (s.channels == 1 ? "Mono" : "Stereo"), 15, DIM);
        body.addView(new Wave(this, s), new LinearLayout.LayoutParams(-1, dp(61 * s.channels)));
        for (int c = 0; c < s.channels; c++) {
            String name = s.channels == 1 ? "Mix" : (c == 0 ? "Sinistro" : "Destro");
            text(name + "   " + s.level(c) + " dBFS   ·   " +
                Math.round(s.silence(c)) + "% silenzio", 15, c == 0 ? BLUE : TEAL);
        }
        if (s.channels == 2) text("Correlazione   " + (Double.isNaN(s.correlation())
            ? "non definita" : Signal.decimal(s.correlation())), 15, DIM);
        text(s.note(), 16, INK);
        if (uri == null) text("Il tono grave suona a sinistra, quello acuto a destra, a secondi alterni.", 15, DIM);
        status = text("Preparo l’ascolto…", 14, TEAL);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        Button play = action("Ascolta", true, () -> listen(1, 1, "Audio completo"));
        if (s.channels == 2) {
            action("Solo sinistro", false, () -> listen(1, 0, "Sinistro"));
            action("Solo destro", false, () -> listen(0, 1, "Destro"));
        }
        action("Pausa / Riprendi", false, () -> {
            if (!ready || !visible) return;
            if (player.isPlaying()) { player.pause(); status.setText("In pausa"); }
            else { player.start(); status.setText("In ascolto"); }
        });
        action("Chiudi file", false, () -> home(""));
        text("\nConfronta la durata", 19, INK);
        EditText expected = new EditText(this);
        expected.setHint("Secondi previsti, facoltativi");
        expected.setInputType(InputType.TYPE_CLASS_NUMBER);
        expected.setSingleLine();
        expected.setMinHeight(dp(48));
        if (uri == null) expected.setText("4");
        body.addView(expected);
        TextView delta = text("", 15, DIM);
        Runnable compare = () -> {
            int seconds = seconds(expected);
            if (seconds < 0) expected.setError("Inserisci da 1 a 3600 secondi");
            delta.setText(seconds > 0 ? "Scarto   " + (s.millis() - 1000L * seconds) + " ms" : "");
        };
        action("Calcola scarto", false, compare);
        text("Silenzio stimato in finestre di 20 ms sotto −50 dBFS. Il report contiene solo misure numeriche e indicatori tecnici. Le voci vanno verificate ascoltando.", 14, DIM);
        action("Salva report locale", false, () -> {
            compare.run();
            int secs = seconds(expected);
            if (secs < 0) return;
            export = s.report(secs * 1000L);
            pick(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("text/plain")
                .putExtra(Intent.EXTRA_TITLE, "ClosedRoom-misure.txt"), 2);
        });
        prepare(uri, play);
    }

    private static int seconds(EditText input) {
        String raw = input.getText().toString();
        if (raw.isEmpty()) return 0;
        if (!raw.matches("[0-9]{1,4}")) return -1;
        int n = Integer.parseInt(raw);
        return (n > 0 && n <= 3600) ? n : -1;
    }

    private void prepare(Uri uri, Button play) {
        MediaPlayer p = player = new MediaPlayer();
        p.setOnPreparedListener(mp -> {
            if (mp != player) return;
            ready = true;
            status.setText("Pronto per l’ascolto");
        });
        p.setOnCompletionListener(mp -> { if (mp == player) status.setText("Fine ascolto"); });
        p.setOnErrorListener((mp, code, extra) -> {
            if (mp == player) playbackFailed(play);
            return true;
        });
        try (AssetFileDescriptor fd = input(uri)) {
            p.setDataSource(fd);
            p.prepareAsync();
        } catch (Exception e) { playbackFailed(play); }
    }

    private void playbackFailed(Button play) {
        ready = false;
        play.setEnabled(false);
        status.setText("Riproduzione non disponibile. Riascolta in un lettore locale.");
    }

    private void listen(float left, float right, String label) {
        if (!ready || !visible) return;
        player.setVolume(left, right);
        player.seekTo(0);
        player.start();
        status.setText(label);
    }

    @Override protected void onResume() { super.onResume(); visible = true; if (checking && memo == null) checkRoute(); }
    @Override protected void onPause() {
        visible = false;
        if (memo != null) checkRoute();
        if (ready && player.isPlaying()) {
            player.pause();
            status.setText("In pausa");
        }
        super.onPause();
    }
    @Override protected void onDestroy() {
        revision++;
        if (player != null) player.release();
        discard();
        worker.shutdownNow();
        super.onDestroy();
    }
}
