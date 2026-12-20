package app.closedroom.audiolab;

import android.content.res.AssetFileDescriptor;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.SystemClock;
import java.io.IOException;
import java.nio.ByteBuffer;

/** First audio track only. Bounded PCM streaming for the probe WAV and platform decoders. */
final class Decode {
    private static final long TIMEOUT_MS = 120_000;

    static Signal read(AssetFileDescriptor fd) throws IOException {
        MediaExtractor input = new MediaExtractor();
        try {
            input.setDataSource(fd);
            for (int i = 0; i < input.getTrackCount(); i++) {
                MediaFormat format = input.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime == null || !mime.startsWith("audio/")) continue;
                input.selectTrack(i);
                long deadline = SystemClock.elapsedRealtime() + TIMEOUT_MS;
                if ("audio/raw".equals(mime)) {
                    Signal signal = formatOf(format);
                    ByteBuffer buf = ByteBuffer.allocateDirect(1024 * 1024);
                    while (input.getSampleTime() >= 0) {
                        checkTime(deadline);
                        buf.clear();
                        int n = input.readSampleData(buf, 0);
                        if (n <= 0) throw new IOException("Incomplete frame");
                        buf.position(0).limit(n);
                        signal.feed(buf);
                        input.advance();
                    }
                    return signal.finish();
                }
                return compressed(input, format, mime, deadline);
            }
            throw new IOException("No audio track");
        } finally {
            input.release();
        }
    }

    private static Signal formatOf(MediaFormat f) throws IOException {
        if (f.containsKey(MediaFormat.KEY_PCM_ENCODING)
                && f.getInteger(MediaFormat.KEY_PCM_ENCODING) != AudioFormat.ENCODING_PCM_16BIT)
            throw new IOException("Unsupported PCM");
        return new Signal(f.getInteger(MediaFormat.KEY_SAMPLE_RATE), f.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
    }

    private static void checkTime(long deadline) throws IOException {
        if (Thread.currentThread().isInterrupted() || SystemClock.elapsedRealtime() >= deadline)
            throw new IOException("Analysis cancelled");
    }

    private static Signal compressed(MediaExtractor input, MediaFormat format, String mime,
                                     long deadline) throws IOException {
        MediaCodec decoder = MediaCodec.createDecoderByType(mime);
        final int eos = MediaCodec.BUFFER_FLAG_END_OF_STREAM;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        Signal signal = null;
        try {
            decoder.configure(format, null, null, 0);
            decoder.start();
            boolean drained = false;
            while (true) {
                checkTime(deadline);
                int in = drained ? -1 : decoder.dequeueInputBuffer(2000);
                if (in >= 0) {
                    ByteBuffer buffer = decoder.getInputBuffer(in);
                    long time = input.getSampleTime();
                    int bytes = input.readSampleData(buffer, 0);
                    drained = bytes < 0;
                    decoder.queueInputBuffer(in, 0, Math.max(0, bytes), Math.max(0, time), drained ? eos : 0);
                    if (!drained) input.advance();
                }
                int out = decoder.dequeueOutputBuffer(info, 2000);
                if (out < 0) continue;
                try {
                    if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        MediaFormat f = decoder.getOutputFormat(out);
                        if (signal == null) signal = formatOf(f);
                        if (signal.channels != f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                                || signal.rate != f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                                || (f.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                                    f.getInteger(MediaFormat.KEY_PCM_ENCODING) != AudioFormat.ENCODING_PCM_16BIT))
                            throw new IOException("Format changed");
                        signal.feed(decoder.getOutputBuffer(out));
                    }
                } finally {
                    decoder.releaseOutputBuffer(out, false);
                }
                if ((info.flags & eos) != 0) break;
            }
            if (signal == null) throw new IOException("No decoded frames");
            return signal.finish();
        } finally {
            decoder.release();
        }
    }
}
