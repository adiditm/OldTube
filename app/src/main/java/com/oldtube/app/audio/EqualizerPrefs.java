package com.oldtube.app.audio;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Persists 7-band graphic equalizer settings (enable state, preset index, and per-band dB gains).
 */
public class EqualizerPrefs {

    public static final int BAND_COUNT = 7;
    public static final int[] BAND_FREQS_HZ = {60, 150, 400, 1000, 2400, 6000, 15000};
    public static final String[] BAND_LABELS = {"60Hz", "150Hz", "400Hz", "1kHz", "2.4kHz", "6kHz", "15kHz"};

    /** Gains stored in tenths of dB: -120 (-12.0 dB) to +120 (+12.0 dB). */
    public static final int MIN_TENTH_DB = -120;
    public static final int MAX_TENTH_DB = 120;

    public static final int PRESET_NORMAL = 0;
    public static final int PRESET_BASS = 1;
    public static final int PRESET_VOCAL = 2;
    public static final int PRESET_POP = 3;
    public static final int PRESET_ROCK = 4;
    public static final int PRESET_JAZZ = 5;
    public static final int PRESET_TREBLE = 6;
    public static final int PRESET_CUSTOM = 7;

    private static final int[][] PRESET_GAINS = {
            {0, 0, 0, 0, 0, 0, 0},         // Normal
            {80, 65, 30, 0, 0, 10, 10},    // Bass Boost
            {-30, -10, 25, 60, 50, 20, 0}, // Vocal / Speech
            {-15, 20, 45, 50, 30, 10, -10},// Pop
            {50, 35, -10, -15, 20, 45, 60},// Rock
            {35, 20, -15, 25, 25, 40, 35}, // Jazz
            {0, 0, 0, 15, 40, 65, 80}      // Treble Boost
    };

    private static final String PREF_NAME = "oldtube_eq_prefs";
    private static final String KEY_ENABLED = "eq_enabled";
    private static final String KEY_PRESET = "eq_preset";
    private static final String KEY_BAND_PREFIX = "eq_band_";

    private final SharedPreferences prefs;

    public EqualizerPrefs(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public boolean isEnabled() {
        return prefs.getBoolean(KEY_ENABLED, true);
    }

    public void setEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply();
    }

    public int getPresetIndex() {
        return prefs.getInt(KEY_PRESET, PRESET_NORMAL);
    }

    public void setPresetIndex(int presetIndex) {
        prefs.edit().putInt(KEY_PRESET, presetIndex).apply();
    }

    public int getBandTenthDb(int bandIndex) {
        if (bandIndex < 0 || bandIndex >= BAND_COUNT) return 0;
        int raw = prefs.getInt(KEY_BAND_PREFIX + bandIndex, 0);
        return Math.max(MIN_TENTH_DB, Math.min(MAX_TENTH_DB, raw));
    }

    public int[] getAllBandsTenthDb() {
        int[] gains = new int[BAND_COUNT];
        for (int i = 0; i < BAND_COUNT; i++) {
            gains[i] = getBandTenthDb(i);
        }
        return gains;
    }

    public void setBandTenthDb(int bandIndex, int tenthDb) {
        if (bandIndex < 0 || bandIndex >= BAND_COUNT) return;
        int clamped = Math.max(MIN_TENTH_DB, Math.min(MAX_TENTH_DB, tenthDb));
        prefs.edit()
                .putInt(KEY_BAND_PREFIX + bandIndex, clamped)
                .putInt(KEY_PRESET, PRESET_CUSTOM)
                .apply();
    }

    public int[] applyPreset(int presetIndex) {
        if (presetIndex < 0 || presetIndex >= PRESET_GAINS.length) {
            presetIndex = PRESET_NORMAL;
        }
        int[] vals = PRESET_GAINS[presetIndex];
        SharedPreferences.Editor ed = prefs.edit().putInt(KEY_PRESET, presetIndex);
        for (int i = 0; i < BAND_COUNT; i++) {
            ed.putInt(KEY_BAND_PREFIX + i, vals[i]);
        }
        ed.apply();
        int[] copy = new int[BAND_COUNT];
        System.arraycopy(vals, 0, copy, 0, BAND_COUNT);
        return copy;
    }
}
