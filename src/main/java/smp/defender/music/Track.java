package smp.defender.music;

import java.io.*;
import java.nio.file.*;
import javazoom.jl.decoder.*;

/** Reads an MP3 bit by bit as 20 ms pieces of 48 kHz mono, with volume and bass. next() runs on a voice chat thread. */
final class Track implements Closeable {
    static final int FRAME = 960, RATE = 48000;
    private final Bitstream stream;
    private final Decoder decoder = new Decoder();
    private short[] block = new short[0];   // the last decoded MP3 frame
    private int channels = 1, length, rate = RATE;
    private double at;                      // where we are in it
    private double p0, p1, p2, p3;          // the four samples around that place
    private long played;
    private boolean ended, closed;
    private volatile double gain = 0.3, bass;
    private double z1, z2, b0 = 1, b1, b2, a1, a2, tuned = -1;

    Track(Path file) throws IOException { this(new BufferedInputStream(Files.newInputStream(file), 1 << 15)); }
    Track(InputStream in) { stream = new Bitstream(in); }

    /** Both go from 0 to 10. */
    void set(int volume, int bassLevel) { gain = Math.pow(volume / 10.0, 1.7); bass = bassLevel * 1.2; }

    synchronized int seconds() { return (int) (played / RATE); }
    synchronized boolean ended() { return ended; }
    synchronized boolean silent() { return played < RATE / 4; }

    /** The next 20 ms, or null at the end. */
    synchronized short[] next() {
        if (ended || closed) return null;
        if (tuned != bass) tune();
        short[] out = new short[FRAME];
        int n = 0;
        double g = gain;
        for (; n < FRAME; n++) {
            while (at >= 1) { if (!advance()) { ended = true; break; } at--; }
            if (ended) break;
            double t = at, x = p1 + 0.5 * t * (p2 - p0 + t * (2 * p0 - 5 * p1 + 4 * p2 - p3 + t * (3 * (p1 - p2) + p3 - p0)));
            double y = b0 * x + z1;
            z1 = b1 * x - a1 * y + z2;
            z2 = b2 * x - a2 * y;
            out[n] = (short) (soft(y * g) * 32767);
            at += (double) rate / RATE;
        }
        if (n == 0) return null;
        played += n;
        return out;
    }

    private int pos;
    private boolean advance() {
        if (pos >= length && !decode()) return false;
        double s = 0;
        for (int c = 0; c < channels; c++) s += block[pos++];
        p0 = p1; p1 = p2; p2 = p3; p3 = s / channels / 32768;
        return true;
    }

    private boolean decode() {
        int broken = 0;
        while (broken < 20) {
            try {
                Header h = stream.readFrame();
                if (h == null) return false;
                try {
                    SampleBuffer b = (SampleBuffer) decoder.decodeFrame(h, stream);
                    block = b.getBuffer(); length = b.getBufferLength(); channels = b.getChannelCount(); rate = b.getSampleFrequency(); pos = 0;
                } finally { stream.closeFrame(); }
                if (length > 0) return true;
            } catch (JavaLayerException | RuntimeException e) { /* skip a damaged frame */ }
            broken++;
        }
        return false;
    }

    /** A low shelf at 110 Hz: lifts the bass and leaves the rest alone. */
    private void tune() {
        tuned = bass;
        double a = Math.pow(10, tuned / 40), w = 2 * Math.PI * 110 / RATE, cos = Math.cos(w), k = Math.sin(w) / Math.sqrt(2) * 2 * Math.sqrt(a);
        double d = (a + 1) + (a - 1) * cos + k;
        b0 = a * ((a + 1) - (a - 1) * cos + k) / d;
        b1 = 2 * a * ((a - 1) - (a + 1) * cos) / d;
        b2 = a * ((a + 1) - (a - 1) * cos - k) / d;
        a1 = -2 * ((a - 1) + (a + 1) * cos) / d;
        a2 = ((a + 1) + (a - 1) * cos - k) / d;
    }

    /** Rounds off peaks above 0.7, so loud bass squashes instead of crackling. */
    private static double soft(double x) {
        double m = Math.abs(x);
        return m <= 0.7 ? x : Math.signum(x) * (0.7 + 0.3 * Math.tanh((m - 0.7) / 0.3));
    }

    /** Seconds, or 0 when it is not an MP3. Only reads the frame headers. */
    static int length(byte[] mp3) {
        Bitstream s = new Bitstream(new ByteArrayInputStream(mp3));
        double ms = 0;
        int frames = 0;
        try {
            for (Header h; (h = s.readFrame()) != null; frames++) { ms += h.ms_per_frame(); s.closeFrame(); }
        } catch (JavaLayerException | RuntimeException e) { /* count what was readable */ }
        finally { try { s.close(); } catch (JavaLayerException ignored) { } }
        return frames < 20 ? 0 : Math.max(1, (int) Math.round(ms / 1000));
    }

    @Override public synchronized void close() {
        closed = true;
        try { stream.close(); } catch (JavaLayerException ignored) { }
    }
}
