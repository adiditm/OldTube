package com.oldtube.app.audio;

import android.content.Context;

import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.audio.BaseAudioProcessor;

import java.nio.ByteBuffer;

/**
 * Real-time 7-band peaking biquad graphic equalizer AudioProcessor for ExoPlayer (16-bit PCM).
 * Uses RBJ Audio-EQ-Cookbook Transposed Direct Form II filters for minimal CPU usage on KitKat.
 */
public final class SevenBandEqAudioProcessor extends BaseAudioProcessor {

    private static final double FILTER_Q = 1.41421356237; // ~1 octave spacing
    private static final SevenBandEqAudioProcessor INSTANCE = new SevenBandEqAudioProcessor();

    private static final class CoeffSnapshot {
        final boolean activeDsp;
        final float[] b0 = new float[EqualizerPrefs.BAND_COUNT];
        final float[] b1 = new float[EqualizerPrefs.BAND_COUNT];
        final float[] b2 = new float[EqualizerPrefs.BAND_COUNT];
        final float[] a1 = new float[EqualizerPrefs.BAND_COUNT];
        final float[] a2 = new float[EqualizerPrefs.BAND_COUNT];
        final boolean[] bandActive = new boolean[EqualizerPrefs.BAND_COUNT];

        CoeffSnapshot(boolean activeDsp) {
            this.activeDsp = activeDsp;
        }
    }

    private volatile boolean enabled = true;
    private final int[] bandTenthDb = new int[EqualizerPrefs.BAND_COUNT];
    private volatile int configuredSampleRate = 44100;
    private volatile CoeffSnapshot coeffs = new CoeffSnapshot(false);

    // Filter delay state per channel & band: [channel][band]
    private float[][] z1 = new float[0][0];
    private float[][] z2 = new float[0][0];

    private SevenBandEqAudioProcessor() {}

    public static SevenBandEqAudioProcessor getInstance() {
        return INSTANCE;
    }

    public synchronized void loadFromPrefs(Context context) {
        EqualizerPrefs prefs = new EqualizerPrefs(context);
        this.enabled = prefs.isEnabled();
        int[] saved = prefs.getAllBandsTenthDb();
        System.arraycopy(saved, 0, this.bandTenthDb, 0, EqualizerPrefs.BAND_COUNT);
        recomputeCoeffsLocked();
    }

    public synchronized void setEnabled(boolean enabled) {
        this.enabled = enabled;
        recomputeCoeffsLocked();
    }

    public synchronized void setBandTenthDb(int bandIndex, int tenthDb) {
        if (bandIndex < 0 || bandIndex >= EqualizerPrefs.BAND_COUNT) return;
        this.bandTenthDb[bandIndex] = tenthDb;
        recomputeCoeffsLocked();
    }

    public synchronized void setAllBandsTenthDb(int[] gains) {
        if (gains == null || gains.length != EqualizerPrefs.BAND_COUNT) return;
        System.arraycopy(gains, 0, this.bandTenthDb, 0, EqualizerPrefs.BAND_COUNT);
        recomputeCoeffsLocked();
    }

    private void recomputeCoeffsLocked() {
        int fs = configuredSampleRate > 0 ? configuredSampleRate : 44100;
        if (!enabled) {
            coeffs = new CoeffSnapshot(false);
            return;
        }

        boolean anyActive = false;
        CoeffSnapshot next = new CoeffSnapshot(true);

        for (int b = 0; b < EqualizerPrefs.BAND_COUNT; b++) {
            float gainDb = bandTenthDb[b] / 10.0f;
            float fc = EqualizerPrefs.BAND_FREQS_HZ[b];
            if (Math.abs(gainDb) < 0.05f || fc >= fs * 0.45f) {
                next.bandActive[b] = false;
                continue;
            }
            anyActive = true;
            next.bandActive[b] = true;

            double a = Math.pow(10.0, gainDb / 40.0);
            double w0 = 2.0 * Math.PI * fc / fs;
            double cosW0 = Math.cos(w0);
            double alpha = Math.sin(w0) / (2.0 * FILTER_Q);

            double b0 = 1.0 + alpha * a;
            double b1 = -2.0 * cosW0;
            double b2 = 1.0 - alpha * a;
            double a0 = 1.0 + alpha / a;
            double a1 = -2.0 * cosW0;
            double a2 = 1.0 - alpha / a;

            next.b0[b] = (float) (b0 / a0);
            next.b1[b] = (float) (b1 / a0);
            next.b2[b] = (float) (b2 / a0);
            next.a1[b] = (float) (a1 / a0);
            next.a2[b] = (float) (a2 / a0);
        }

        if (!anyActive) {
            coeffs = new CoeffSnapshot(false);
        } else {
            coeffs = next;
        }
    }

    @Override
    protected AudioFormat onConfigure(AudioFormat inputAudioFormat) throws UnhandledAudioFormatException {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount <= 0) {
            throw new UnhandledAudioFormatException(inputAudioFormat);
        }
        synchronized (this) {
            configuredSampleRate = inputAudioFormat.sampleRate;
            recomputeCoeffsLocked();
        }
        z1 = new float[inputAudioFormat.channelCount][EqualizerPrefs.BAND_COUNT];
        z2 = new float[inputAudioFormat.channelCount][EqualizerPrefs.BAND_COUNT];
        return inputAudioFormat;
    }

    @Override
    public void queueInput(ByteBuffer inputBuffer) {
        int remaining = inputBuffer.remaining();
        if (remaining == 0) {
            return;
        }

        ByteBuffer outBuffer = replaceOutputBuffer(remaining);
        CoeffSnapshot snap = this.coeffs;

        if (!snap.activeDsp || inputAudioFormat.channelCount <= 0) {
            outBuffer.put(inputBuffer);
            outBuffer.flip();
            return;
        }

        int channels = inputAudioFormat.channelCount;
        if (z1.length != channels) {
            z1 = new float[channels][EqualizerPrefs.BAND_COUNT];
            z2 = new float[channels][EqualizerPrefs.BAND_COUNT];
        }

        int pos = inputBuffer.position();
        int limit = inputBuffer.limit();
        int channel = 0;

        while (pos + 1 < limit) {
            // Read little-endian 16-bit signed PCM sample
            int low = inputBuffer.get(pos) & 0xFF;
            int high = inputBuffer.get(pos + 1);
            short sampleShort = (short) ((high << 8) | low);
            float x = sampleShort / 32768.0f;

            float[] chZ1 = z1[channel];
            float[] chZ2 = z2[channel];

            for (int b = 0; b < EqualizerPrefs.BAND_COUNT; b++) {
                if (!snap.bandActive[b]) continue;
                float y = x * snap.b0[b] + chZ1[b];
                chZ1[b] = x * snap.b1[b] - y * snap.a1[b] + chZ2[b];
                chZ2[b] = x * snap.b2[b] - y * snap.a2[b];
                x = y;
            }

            int scaled = Math.round(x * 32768.0f);
            if (scaled > 32767) scaled = 32767;
            else if (scaled < -32768) scaled = -32768;

            outBuffer.put((byte) (scaled & 0xFF));
            outBuffer.put((byte) ((scaled >> 8) & 0xFF));

            pos += 2;
            channel++;
            if (channel >= channels) {
                channel = 0;
            }
        }

        inputBuffer.position(limit);
        outBuffer.flip();
    }

    @Override
    protected void onFlush() {
        clearFilterState();
    }

    @Override
    protected void onReset() {
        z1 = new float[0][0];
        z2 = new float[0][0];
    }

    private void clearFilterState() {
        for (int ch = 0; ch < z1.length; ch++) {
            for (int b = 0; b < EqualizerPrefs.BAND_COUNT; b++) {
                z1[ch][b] = 0.0f;
                z2[ch][b] = 0.0f;
            }
        }
    }
}
