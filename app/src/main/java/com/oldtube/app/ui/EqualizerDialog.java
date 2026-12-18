package com.oldtube.app.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.media.AudioManager;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.appcompat.widget.SwitchCompat;

import com.oldtube.app.R;
import com.oldtube.app.audio.EqualizerPrefs;
import com.oldtube.app.audio.SevenBandEqAudioProcessor;
import com.oldtube.app.ui.view.VerticalEqSeekBar;

import java.util.Locale;

/**
 * Reusable 7-band Graphic Equalizer + Volume dialog accessible from both MainActivity and PlayerActivity.
 */
public final class EqualizerDialog {

    private static final int[] PRESET_STRING_IDS = {
            R.string.eq_preset_normal,
            R.string.eq_preset_bass,
            R.string.eq_preset_vocal,
            R.string.eq_preset_pop,
            R.string.eq_preset_rock,
            R.string.eq_preset_jazz,
            R.string.eq_preset_treble,
            R.string.eq_preset_custom
    };

    private EqualizerDialog() {}

    public static void show(final Context context) {
        final EqualizerPrefs eqPrefs = new EqualizerPrefs(context);
        final SevenBandEqAudioProcessor dsp = SevenBandEqAudioProcessor.getInstance();
        dsp.loadFromPrefs(context);

        View root = LayoutInflater.from(context).inflate(R.layout.dialog_equalizer, null, false);
        final AlertDialog dialog = new AlertDialog.Builder(context)
                .setView(root)
                .create();

        final SwitchCompat switchEnabled = root.findViewById(R.id.switch_eq_enabled);
        final SeekBar sbVolume = root.findViewById(R.id.sb_eq_volume);
        final TextView tvVolumePct = root.findViewById(R.id.tv_eq_volume_pct);
        final LinearLayout llPresets = root.findViewById(R.id.ll_eq_presets);
        final LinearLayout llBands = root.findViewById(R.id.ll_eq_bands);
        final Button btnReset = root.findViewById(R.id.btn_eq_reset);
        final Button btnClose = root.findViewById(R.id.btn_eq_close);

        // 1. Master Volume (STREAM_MUSIC)
        final AudioManager audioManager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        final int maxVol = audioManager != null ? Math.max(1, audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)) : 15;
        int curVol = audioManager != null ? audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) : (maxVol / 2);
        sbVolume.setMax(maxVol);
        sbVolume.setProgress(curVol);
        tvVolumePct.setText(Math.round(curVol * 100f / maxVol) + "%");

        sbVolume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                tvVolumePct.setText(Math.round(progress * 100f / maxVol) + "%");
                if (fromUser && audioManager != null) {
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, progress, 0);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        // 2. Preset pill buttons
        final TextView[] presetViews = new TextView[PRESET_STRING_IDS.length];
        float density = context.getResources().getDisplayMetrics().density;
        int hPad = (int) (12 * density);
        int vPad = (int) (6 * density);
        int chipMargin = (int) (6 * density);

        final VerticalEqSeekBar[] sliders = new VerticalEqSeekBar[EqualizerPrefs.BAND_COUNT];
        final TextView[] dbLabels = new TextView[EqualizerPrefs.BAND_COUNT];

        for (int i = 0; i < PRESET_STRING_IDS.length; i++) {
            final int presetIdx = i;
            TextView tv = new TextView(context);
            tv.setText(PRESET_STRING_IDS[i]);
            tv.setTextColor(0xFFFFFFFF);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            tv.setPadding(hPad, vPad, hPad, vPad);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            lp.rightMargin = chipMargin;
            tv.setLayoutParams(lp);

            if (i < EqualizerPrefs.PRESET_CUSTOM) {
                tv.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        int[] gains = eqPrefs.applyPreset(presetIdx);
                        dsp.setAllBandsTenthDb(gains);
                        updateSlidersFromArray(sliders, dbLabels, gains);
                        updatePresetHighlight(presetViews, presetIdx);
                    }
                });
            }
            presetViews[i] = tv;
            llPresets.addView(tv);
        }
        updatePresetHighlight(presetViews, eqPrefs.getPresetIndex());

        // 3. Seven vertical frequency sliders (60Hz..15kHz)
        boolean enabled = eqPrefs.isEnabled();
        int[] initialGains = eqPrefs.getAllBandsTenthDb();
        int sliderHeight = (int) (165 * density);

        for (int b = 0; b < EqualizerPrefs.BAND_COUNT; b++) {
            final int bandIndex = b;
            LinearLayout col = new LinearLayout(context);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            col.setLayoutParams(new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            final TextView tvDb = new TextView(context);
            tvDb.setText(formatDb(initialGains[b]));
            tvDb.setTextColor(0xFFE0E0E4);
            tvDb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            tvDb.setGravity(Gravity.CENTER);
            col.addView(tvDb);

            VerticalEqSeekBar slider = new VerticalEqSeekBar(context);
            slider.setRange(EqualizerPrefs.MIN_TENTH_DB, EqualizerPrefs.MAX_TENTH_DB);
            slider.setValue(initialGains[b]);
            slider.setEqEnabled(enabled);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, sliderHeight);
            slider.setLayoutParams(slp);
            slider.setOnValueChangeListener(new VerticalEqSeekBar.OnValueChangeListener() {
                @Override
                public void onValueChanged(int tenthDb, boolean fromUser) {
                    tvDb.setText(formatDb(tenthDb));
                    if (fromUser) {
                        eqPrefs.setBandTenthDb(bandIndex, tenthDb);
                        dsp.setBandTenthDb(bandIndex, tenthDb);
                        updatePresetHighlight(presetViews, EqualizerPrefs.PRESET_CUSTOM);
                    }
                }
            });
            col.addView(slider);

            TextView tvFreq = new TextView(context);
            tvFreq.setText(EqualizerPrefs.BAND_LABELS[b]);
            tvFreq.setTextColor(0xFFA0A0A8);
            tvFreq.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            tvFreq.setGravity(Gravity.CENTER);
            col.addView(tvFreq);

            sliders[b] = slider;
            dbLabels[b] = tvDb;
            llBands.addView(col);
        }

        // 4. Power Switch
        switchEnabled.setChecked(enabled);
        switchEnabled.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                eqPrefs.setEnabled(isChecked);
                dsp.setEnabled(isChecked);
                for (VerticalEqSeekBar s : sliders) {
                    s.setEqEnabled(isChecked);
                }
            }
        });

        // 5. Reset & Close
        btnReset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int[] flat = eqPrefs.applyPreset(EqualizerPrefs.PRESET_NORMAL);
                dsp.setAllBandsTenthDb(flat);
                updateSlidersFromArray(sliders, dbLabels, flat);
                updatePresetHighlight(presetViews, EqualizerPrefs.PRESET_NORMAL);
            }
        });

        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });

        dialog.show();
    }

    private static void updateSlidersFromArray(VerticalEqSeekBar[] sliders, TextView[] labels, int[] gains) {
        for (int i = 0; i < EqualizerPrefs.BAND_COUNT; i++) {
            sliders[i].setValue(gains[i]);
            labels[i].setText(formatDb(gains[i]));
        }
    }

    private static void updatePresetHighlight(TextView[] views, int activeIdx) {
        for (int i = 0; i < views.length; i++) {
            views[i].setBackgroundResource(i == activeIdx ? R.drawable.bg_btn_red : R.drawable.bg_btn_dark);
        }
    }

    private static String formatDb(int tenthDb) {
        if (tenthDb == 0) return "0";
        float db = tenthDb / 10.0f;
        String sign = db > 0 ? "+" : "";
        if (tenthDb % 10 == 0) {
            return sign + (tenthDb / 10);
        }
        return sign + String.format(Locale.US, "%.1f", db);
    }
}
