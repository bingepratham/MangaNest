package com.example.manhwanest;

import android.app.Activity;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.SeekBar;
import android.widget.TextView;

import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.ArrayList;
import java.util.List;

/** Bottom sheet for reader preferences. Every change is saved at once and applied live. */
public final class ReaderSettingsSheet {

    private ReaderSettingsSheet() {}

    private interface OnPick {
        void pick(int index);
    }

    public static void show(Activity activity, Runnable onChanged) {
        BottomSheetDialog dialog = new BottomSheetDialog(activity);
        View v = LayoutInflater.from(activity).inflate(R.layout.sheet_reader_settings, null);
        dialog.setContentView(v);
        ((View) v.getParent()).setBackgroundColor(Color.TRANSPARENT);

        // ---- choice groups ----
        group(activity, v.findViewById(R.id.grpMode), new String[]{"Webtoon", "Paged"},
                ReaderPrefs.isPaged(activity) ? 1 : 0, i -> {
                    ReaderPrefs.setPaged(activity, i == 1);
                    onChanged.run();
                });

        group(activity, v.findViewById(R.id.grpDirection), new String[]{"Left to right", "Right to left"},
                ReaderPrefs.isRtl(activity) ? 1 : 0, i -> {
                    ReaderPrefs.setRtl(activity, i == 1);
                    onChanged.run();
                });

        group(activity, v.findViewById(R.id.grpFit), new String[]{"Fit screen", "Fit width"},
                ReaderPrefs.isFitWidth(activity) ? 1 : 0, i -> {
                    ReaderPrefs.setFitWidth(activity, i == 1);
                    onChanged.run();
                });

        final int[] gaps = {0, 8, 16};
        int gapIndex = 0;
        for (int i = 0; i < gaps.length; i++) if (gaps[i] == ReaderPrefs.gapDp(activity)) gapIndex = i;
        group(activity, v.findViewById(R.id.grpGap), new String[]{"None", "Small", "Large"}, gapIndex, i -> {
            ReaderPrefs.setGapDp(activity, gaps[i]);
            onChanged.run();
        });

        // ---- switches ----
        toggle(v, R.id.swAutoContinue, ReaderPrefs.autoContinue(activity), (b, on) -> {
            ReaderPrefs.setAutoContinue(activity, on);
            onChanged.run();
        });
        toggle(v, R.id.swTapZones, ReaderPrefs.tapZones(activity), (b, on) -> {
            ReaderPrefs.setTapZones(activity, on);
            onChanged.run();
        });
        toggle(v, R.id.swVolume, ReaderPrefs.volumeKeys(activity), (b, on) -> {
            ReaderPrefs.setVolumeKeys(activity, on);
            onChanged.run();
        });
        toggle(v, R.id.swKeepOn, ReaderPrefs.keepScreenOn(activity), (b, on) -> {
            ReaderPrefs.setKeepScreenOn(activity, on);
            onChanged.run();
        });
        toggle(v, R.id.swFullscreen, ReaderPrefs.fullscreen(activity), (b, on) -> {
            ReaderPrefs.setFullscreen(activity, on);
            onChanged.run();
        });

        // ---- brightness ----
        final SeekBar seek = v.findViewById(R.id.brightnessSeek);
        seek.setProgress(Math.round(ReaderPrefs.brightness(activity) * 100f));
        seek.setEnabled(ReaderPrefs.customBrightness(activity));
        seek.setAlpha(seek.isEnabled() ? 1f : 0.4f);

        toggle(v, R.id.swBrightness, ReaderPrefs.customBrightness(activity), (b, on) -> {
            ReaderPrefs.setCustomBrightness(activity, on);
            seek.setEnabled(on);
            seek.setAlpha(on ? 1f : 0.4f);
            onChanged.run();
        });
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                if (!fromUser) return;
                ReaderPrefs.setBrightness(activity, Math.max(0.05f, progress / 100f));
                onChanged.run();
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) { }

            @Override
            public void onStopTrackingTouch(SeekBar s) { }
        });

        dialog.show();
    }

    private static void toggle(View root, int id, boolean checked, CompoundButton.OnCheckedChangeListener l) {
        MaterialSwitch sw = root.findViewById(id);
        sw.setChecked(checked);
        sw.setOnCheckedChangeListener(l);
    }

    private static void group(Activity activity, ViewGroup group, String[] labels, int selected, OnPick onPick) {
        List<TextView> chips = new ArrayList<>();
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            TextView chip = UiChips.make(activity, labels[i], i == selected);
            chip.setOnClickListener(x -> {
                for (int j = 0; j < chips.size(); j++) UiChips.style(chips.get(j), j == index);
                onPick.pick(index);
            });
            group.addView(chip);
            chips.add(chip);
        }
    }
}
