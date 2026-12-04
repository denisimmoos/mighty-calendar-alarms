// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.AttributeSet;
import android.widget.HorizontalScrollView;

import androidx.annotation.Nullable;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.google.android.material.chip.Chip;

/**
 * The chips below the 60-minute face: a signal every minute, every 5 minutes, and whether the
 * minutes count since the start or what is left. Each timer keeps its own choice
 * ({@link TimerDiskVibrationChoice}).
 */
public final class TimerDiskVibrationRow extends HorizontalScrollView {

    private Chip mMinuteChip;
    private Chip mFiveChip;
    private Chip mCountChip;

    public TimerDiskVibrationRow(Context context) {
        super(context);
    }

    public TimerDiskVibrationRow(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public TimerDiskVibrationRow(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        mMinuteChip = findViewById(R.id.timer_vibrate_minute_chip);
        mFiveChip = findViewById(R.id.timer_vibrate_five_chip);
        mCountChip = findViewById(R.id.timer_vibrate_count_chip);
    }

    /**
     * Shows the choice of a timer, or hides the row.
     *
     * @param timerId the timer, or a negative id to hide the row
     */
    public void bind(int timerId) {
        setVisibility(timerId >= 0 ? VISIBLE : GONE);
        if (timerId < 0) {
            return;
        }
        final SharedPreferences prefs = DeskClockApplication.getDefaultSharedPreferences(getContext());
        final TimerDiskVibrationChoice c = TimerDiskVibrationChoice.get(prefs, timerId);
        mMinuteChip.setOnCheckedChangeListener(null);
        mFiveChip.setOnCheckedChangeListener(null);
        mMinuteChip.setChecked(c.everyMinute());
        mFiveChip.setChecked(c.everyFive());
        setCountText(c.sinceStart());
        mMinuteChip.setOnCheckedChangeListener((b, checked) -> {
            final TimerDiskVibrationChoice now = TimerDiskVibrationChoice.get(prefs, timerId);
            new TimerDiskVibrationChoice(checked, now.everyFive(), now.sinceStart(), now.vibrate()).save(prefs, timerId);
        });
        mFiveChip.setOnCheckedChangeListener((b, checked) -> {
            final TimerDiskVibrationChoice now = TimerDiskVibrationChoice.get(prefs, timerId);
            new TimerDiskVibrationChoice(now.everyMinute(), checked, now.sinceStart(), now.vibrate()).save(prefs, timerId);
        });
        mCountChip.setOnClickListener(v -> {
            final TimerDiskVibrationChoice now = TimerDiskVibrationChoice.get(prefs, timerId);
            final TimerDiskVibrationChoice next =
                new TimerDiskVibrationChoice(now.everyMinute(), now.everyFive(), !now.sinceStart(), now.vibrate());
            next.save(prefs, timerId);
            setCountText(next.sinceStart());
        });
    }

    private void setCountText(boolean sinceStart) {
        mCountChip.setText(sinceStart ? R.string.timer_disk_count_elapsed : R.string.timer_disk_count_left);
    }
}
