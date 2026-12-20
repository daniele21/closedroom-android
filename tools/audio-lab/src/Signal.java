package app.closedroom.audiolab;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Locale;

/** Streaming PCM16 measurements. No retained audio, speaker inference or automatic acceptance. */
final class Signal {
    static final int FLOOR_DB = -50;
    private static final double LIMIT = 32768.0 * 32768.0 * Math.pow(10, FLOOR_DB / 10.0);
    private static final int BINS = 512;
    final int rate, channels;
    final int[][] envelope;
    private final double[] sum, squares, window;
    private final long[] quiet;
    private int windowsPerBin = 1, inWindow, windows;
    private long frames;
    private double product;
    private boolean equal = true;

    Signal(int rate, int channels) {
        if (rate < 8000 || rate > 192000 || (channels != 1 && channels != 2))
            throw new IllegalArgumentException("Expected one or two PCM channels");
        this.rate = rate;
        this.channels = channels;
        envelope = new int[channels][BINS];
        sum = new double[channels];
        squares = new double[channels];
        quiet = new long[channels];
        window = new double[channels];
    }

    void feed(ByteBuffer pcm) {
        if (pcm.remaining() % (channels * 2) != 0) throw new IllegalArgumentException("Partial frame");
        pcm.order(ByteOrder.LITTLE_ENDIAN);
        while (pcm.hasRemaining()) {
            if (windows == windowsPerBin * BINS) {
                for (int[] row : envelope) {
                    for (int i = 0; i < BINS / 2; i++)
                        row[i] = Math.max(row[2 * i], row[2 * i + 1]);
                    java.util.Arrays.fill(row, BINS / 2, BINS, 0);
                }
                windowsPerBin *= 2;
            }
            int bin = windows / windowsPerBin;
            int first = sample(0, bin, pcm.getShort());
            if (channels == 2) {
                int second = sample(1, bin, pcm.getShort());
                product += (double) first * second;
                equal &= first == second;
            }
            frames++;
            if (++inWindow == rate / 50) flush();
            if (frames > (long) rate * 3601 || frames * channels * 2 > 512L * 1024 * 1024)
                throw new IllegalArgumentException("Lab length limit exceeded");
        }
    }

    private int sample(int c, int bin, int x) {
        sum[c] += x;
        squares[c] += x * x;
        window[c] += x * x;
        envelope[c][bin] = Math.max(envelope[c][bin], Math.abs(x));
        return x;
    }

    private void flush() {
        for (int c = 0; c < channels; c++) {
            if (window[c] < LIMIT * inWindow) quiet[c] += inWindow;
            window[c] = 0;
        }
        windows++;
        inWindow = 0;
    }

    Signal finish() {
        if (frames == 0) throw new IllegalArgumentException("Empty audio");
        if (inWindow != 0) flush();
        return this;
    }

    int bins() { return (windows + windowsPerBin - 1) / windowsPerBin; }
    long millis() { return Math.round(1000.0 * frames / rate); }
    double db(int c) { return 10 * Math.log10(squares[c] / frames / (32768.0 * 32768.0)); }
    double silence(int c) { return 100.0 * quiet[c] / frames; }
    boolean identical() { return channels == 2 && equal; }

    double correlation() {
        if (channels != 2) return Double.NaN;
        double a = squares[0] - sum[0] * sum[0] / frames;
        double b = squares[1] - sum[1] * sum[1] / frames;
        if (a <= 0 || b <= 0) return Double.NaN;
        double r = (product - sum[0] * sum[1] / frames) / Math.sqrt(a * b);
        return Math.max(-1, Math.min(1, r));
    }

    String note() {
        if (quiet[0] == frames && (channels == 1 || quiet[1] == frames))
            return "Segnale sotto soglia su tutta la traccia.";
        if (channels == 1) return "Mono. Ascolta entrambe le frasi nel mix.";
        if (quiet[0] == frames || quiet[1] == frames) return "Un canale è sotto soglia. Verifica il mix.";
        if (identical()) return "I due canali sono identici. Verifica le voci nel mix.";
        if (Math.abs(correlation()) >= 0.995) return "Canali molto correlati. Controlla se ripetono lo stesso mix.";
        return "Canali diversi. Verifica a orecchio se le voci sono separate.";
    }

    // Only fixed keys and numeric/derived fields. Never include a URI, device, file name or envelope.
    String report(long expectedMs) {
        StringBuilder text = new StringBuilder("closedroom_lab=0.4.1\n");
        text.append("rate_hz=").append(rate).append("\nchannels=").append(channels);
        text.append("\nduration_ms=").append(millis()).append("\nthreshold_dbfs=").append(FLOOR_DB);
        if (expectedMs > 0) text.append("\nexpected_ms=").append(expectedMs)
            .append("\ndelta_ms=").append(millis() - expectedMs);
        for (int c = 0; c < channels; c++) {
            text.append("\nrms_dbfs_").append(c+1).append('=').append(level(c));
            text.append("\nquiet_pct_").append(c+1).append('=').append(decimal(silence(c)));
        }
        if (channels == 2) text.append("\nidentical=").append(identical())
            .append("\npearson=").append(Double.isNaN(correlation()) ? "undefined" : decimal(correlation()));
        return text + "\nvoices=unverified\nroute=unverified\n";
    }

    String level(int c) { return squares[c] == 0 ? "-inf" : decimal(db(c)); }
    static String decimal(double x) { return String.format(Locale.ROOT, "%.3f", x); }
}
