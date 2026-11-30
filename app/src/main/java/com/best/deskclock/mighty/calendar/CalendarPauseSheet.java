// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.Context;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import androidx.fragment.app.FragmentManager;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.databinding.CalendarPauseSheetBinding;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointForward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;
import java.util.concurrent.TimeUnit;

/**
 * The "Turn off until..." picker, opened by a long press on a profile's switch.
 * <p>
 * Hour chips (1 to 8) add up to at most 23 hours, day chips (1 to 6) to at most 6 days; chips that
 * would go past that are grayed out. Work week chips (1 to 5, Monday to Friday) add up to at most 5
 * work weeks; they and "Until Sunday" replace the hours and days.
 * The minus and plus buttons move the end by an hour while it is less than a day away, else by a
 * day; Date and Time set it exactly. Both replace the chips.
 */
public final class CalendarPauseSheet {

    private static final int HOUR_CHIPS = 8;
    private static final int DAY_CHIPS = 6;
    /** Work weeks that can be added up. */
    static final int MAX_WORK_WEEKS = 5;

    private final Context mContext;
    private final FragmentManager mFragmentManager;
    private final CalendarProfile mProfile;
    private final CalendarPauseSheetBinding mBinding;
    private final BottomSheetDialog mDialog;
    private final List<Chip> mHourChips = new ArrayList<>();
    private final List<Chip> mDayChips = new ArrayList<>();
    /** "Until Sunday". */
    private Chip mSundayChip;
    private final List<Chip> mWorkWeekChips = new ArrayList<>();
    /** Begins of the profile's switched-on alarms, to say how many the pause skips. */
    private final List<Long> mAlarmTimes = new ArrayList<>();
    /** Chosen with the buttons or pickers instead of the chips; 0 when the chips decide. */
    private long mCustomEnd;
    /** Set while the chips are changed from code, so their listeners don't react. */
    private boolean mUpdating;

    private CalendarPauseSheet(Context context, FragmentManager fragmentManager, CalendarProfile profile) {
        mContext = context;
        mFragmentManager = fragmentManager;
        mProfile = profile;
        mBinding = CalendarPauseSheetBinding.inflate(LayoutInflater.from(context));
        mDialog = new BottomSheetDialog(context);
        mDialog.setContentView(mBinding.getRoot());
        mDialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        mDialog.getBehavior().setSkipCollapsed(true);
    }

    /** Shows the picker for the profile. */
    public static CalendarPauseSheet show(Context context, FragmentManager fragmentManager, CalendarProfile profile) {
        final CalendarPauseSheet sheet = new CalendarPauseSheet(context, fragmentManager, profile);
        sheet.bind();
        sheet.mDialog.show();
        return sheet;
    }

    @VisibleForTesting
    CalendarPauseSheetBinding getBinding() {
        return mBinding;
    }

    @VisibleForTesting
    BottomSheetDialog getDialog() {
        return mDialog;
    }

    private void bind() {
        final String name = CalendarAlarmLog.displayName(mProfile);
        mBinding.pauseTitle.setText(mContext.getString(R.string.calendar_pause_title, name));
        final LayoutInflater inflater = LayoutInflater.from(mContext);
        for (int i = 1; i <= HOUR_CHIPS; i++) {
            mHourChips.add(addChip(inflater, mBinding.pauseHours, String.valueOf(i), i,
                mContext.getResources().getQuantityString(R.plurals.calendar_pause_hours_count, i, i)));
        }
        for (int i = 1; i <= DAY_CHIPS; i++) {
            mDayChips.add(addChip(inflater, mBinding.pauseDays, String.valueOf(i), i,
                mContext.getResources().getQuantityString(R.plurals.calendar_pause_days_count, i, i)));
        }
        mSundayChip = addChip(inflater, mBinding.pauseWeeks, mContext.getString(R.string.calendar_pause_until_sunday),
            1, null);
        for (int i = 1; i <= MAX_WORK_WEEKS; i++) {
            mWorkWeekChips.add(addChip(inflater, mBinding.pauseWorkWeeks, String.valueOf(i), i,
                mContext.getResources().getQuantityString(R.plurals.calendar_pause_work_weeks_count, i, i)));
        }

        for (Chip chip : mHourChips) {
            chip.setOnCheckedChangeListener((c, checked) -> onChipChanged(c, checked));
        }
        for (Chip chip : mDayChips) {
            chip.setOnCheckedChangeListener((c, checked) -> onChipChanged(c, checked));
        }
        mSundayChip.setOnCheckedChangeListener((c, checked) -> onChipChanged(c, checked));
        for (Chip chip : mWorkWeekChips) {
            chip.setOnCheckedChangeListener((c, checked) -> onChipChanged(c, checked));
        }

        mBinding.pauseMinus.setOnClickListener(v -> stepBy(-1));
        mBinding.pausePlus.setOnClickListener(v -> stepBy(1));
        mBinding.pausePickDate.setOnClickListener(v -> pickDate());
        mBinding.pausePickTime.setOnClickListener(v -> pickTime());
        mBinding.pauseReset.setOnClickListener(v -> reset());
        mBinding.pauseCancel.setOnClickListener(v -> mDialog.dismiss());
        mBinding.pauseConfirm.setOnClickListener(v -> confirm());

        // A paused profile starts with its current end, to change it.
        if (mProfile.isPaused() && mProfile.offUntil > System.currentTimeMillis()) {
            mCustomEnd = mProfile.offUntil;
        }
        update();
        loadAlarmTimes();
    }

    private Chip addChip(LayoutInflater inflater, ChipGroup group, String text, int value, String description) {
        final Chip chip = (Chip) inflater.inflate(R.layout.calendar_pause_chip, group, false);
        chip.setText(text);
        chip.setTag(value);
        if (description != null) {
            chip.setContentDescription(description);
        }
        group.addView(chip);
        return chip;
    }

    private void loadAlarmTimes() {
        final Context appContext = mContext.getApplicationContext();
        final long profileId = mProfile.id;
        AppExecutors.getDiskIO().execute(() -> {
            final List<Long> times = new ArrayList<>();
            for (CalendarAlarmEvent event : CalendarAlarmEvent.getEventsForProfile(
                appContext.getContentResolver(), profileId)) {
                if (event.userEnabled && !event.isDismissed()) {
                    times.add(event.begin);
                }
            }
            AppExecutors.getMainThread().post(() -> {
                mAlarmTimes.clear();
                mAlarmTimes.addAll(times);
                update();
            });
        });
    }

    // Choosing

    private static int sumOf(List<Chip> chips) {
        int sum = 0;
        for (Chip chip : chips) {
            if (chip.isChecked()) {
                sum += (Integer) chip.getTag();
            }
        }
        return sum;
    }

    /**
     * Hours and days add up with each other; work weeks add up with each other; "Until Sunday"
     * stands alone. Checking a chip of one kind clears the chips of the other kinds.
     */
    private void onChipChanged(android.widget.CompoundButton changed, boolean checked) {
        if (mUpdating) {
            return;
        }
        mUpdating = true;
        mCustomEnd = 0;
        if (checked) {
            if (mHourChips.contains(changed) || mDayChips.contains(changed)) {
                mSundayChip.setChecked(false);
                uncheck(mWorkWeekChips);
            } else if (changed == mSundayChip) {
                uncheck(mHourChips);
                uncheck(mDayChips);
                uncheck(mWorkWeekChips);
            } else {
                uncheck(mHourChips);
                uncheck(mDayChips);
                mSundayChip.setChecked(false);
            }
        }
        mUpdating = false;
        update();
    }

    private static void uncheck(List<Chip> chips) {
        for (Chip chip : chips) {
            chip.setChecked(false);
        }
    }

    /** @return the chosen end, or 0 if nothing is chosen yet */
    @VisibleForTesting
    long getEnd() {
        final long now = System.currentTimeMillis();
        if (mCustomEnd > 0) {
            return mCustomEnd;
        }
        return endFor(now, sumOf(mDayChips), sumOf(mHourChips), mSundayChip.isChecked(), sumOf(mWorkWeekChips));
    }

    /** @return the end for the chips, or 0 if none is checked */
    static long endFor(long now, int days, int hours, boolean untilSunday, int workWeeks) {
        if (untilSunday) {
            return CalendarProfilePause.untilSunday(now);
        }
        if (workWeeks > 0) {
            return CalendarProfilePause.workWeeks(now, Math.min(workWeeks, MAX_WORK_WEEKS));
        }
        return days == 0 && hours == 0 ? 0 : CalendarProfilePause.endAfter(now, days, hours);
    }

    /** Switches from the chips to an end of its own. */
    private void setCustomEnd(long end) {
        mUpdating = true;
        uncheck(mHourChips);
        uncheck(mDayChips);
        uncheck(mWorkWeekChips);
        mSundayChip.setChecked(false);
        mUpdating = false;
        mCustomEnd = CalendarProfilePause.clampEnd(end, System.currentTimeMillis());
        update();
    }

    private static boolean byHour(long end, long now) {
        return end - now < TimeUnit.DAYS.toMillis(1);
    }

    private void stepBy(int direction) {
        final long now = System.currentTimeMillis();
        final long end = getEnd();
        if (end <= 0) {
            // Nothing chosen yet: start one hour from now.
            setCustomEnd(CalendarProfilePause.endAfter(now, 0, 1));
            return;
        }
        // Under a day away: by hours. Going down from just over a day also steps by hours.
        final long left = end - now;
        final boolean hour = direction > 0 ? byHour(end, now)
            : left <= TimeUnit.DAYS.toMillis(1) + TimeUnit.HOURS.toMillis(1);
        if (direction < 0 && !CalendarProfilePause.canStepDown(end, now, hour)) {
            return;
        }
        setCustomEnd(CalendarProfilePause.step(end, now, hour, direction));
    }

    private void pickDate() {
        final long now = System.currentTimeMillis();
        final long end = getEnd() > 0 ? getEnd() : CalendarProfilePause.endAfter(now, 1, 0);
        // The date picker works in UTC days.
        final Calendar local = Calendar.getInstance();
        local.setTimeInMillis(end);
        final Calendar utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        utc.clear();
        utc.set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH));
        final Calendar today = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        final Calendar localToday = Calendar.getInstance();
        today.clear();
        today.set(localToday.get(Calendar.YEAR), localToday.get(Calendar.MONTH), localToday.get(Calendar.DAY_OF_MONTH));
        final MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
            .setSelection(utc.getTimeInMillis())
            .setCalendarConstraints(new CalendarConstraints.Builder()
                .setStart(today.getTimeInMillis())
                .setValidator(DateValidatorPointForward.from(today.getTimeInMillis()))
                .build())
            .build();
        picker.addOnPositiveButtonClickListener(selection -> {
            if (selection == null) {
                return;
            }
            final Calendar picked = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
            picked.setTimeInMillis(selection);
            final Calendar result = Calendar.getInstance();
            result.setTimeInMillis(end);
            result.set(picked.get(Calendar.YEAR), picked.get(Calendar.MONTH), picked.get(Calendar.DAY_OF_MONTH));
            setCustomEnd(result.getTimeInMillis());
        });
        picker.show(mFragmentManager, "calendar_pause_date");
    }

    private void pickTime() {
        final long now = System.currentTimeMillis();
        final long end = getEnd() > 0 ? getEnd() : CalendarProfilePause.endAfter(now, 0, 1);
        final Calendar c = Calendar.getInstance();
        c.setTimeInMillis(end);
        final MaterialTimePicker picker = new MaterialTimePicker.Builder()
            .setTimeFormat(DateFormat.is24HourFormat(mContext) ? TimeFormat.CLOCK_24H : TimeFormat.CLOCK_12H)
            .setHour(c.get(Calendar.HOUR_OF_DAY))
            .setMinute(c.get(Calendar.MINUTE))
            .build();
        picker.addOnPositiveButtonClickListener(v -> {
            final Calendar result = Calendar.getInstance();
            result.setTimeInMillis(end);
            result.set(Calendar.HOUR_OF_DAY, picker.getHour());
            result.set(Calendar.MINUTE, picker.getMinute());
            result.set(Calendar.SECOND, 0);
            result.set(Calendar.MILLISECOND, 0);
            if (result.getTimeInMillis() <= System.currentTimeMillis()) {
                // A time already past today means tomorrow.
                result.add(Calendar.DAY_OF_YEAR, 1);
            }
            setCustomEnd(result.getTimeInMillis());
        });
        picker.show(mFragmentManager, "calendar_pause_time");
    }

    private void reset() {
        mUpdating = true;
        uncheck(mHourChips);
        uncheck(mDayChips);
        uncheck(mWorkWeekChips);
        mSundayChip.setChecked(false);
        mUpdating = false;
        mCustomEnd = 0;
        update();
    }

    private void confirm() {
        final long end = getEnd();
        if (end <= System.currentTimeMillis()) {
            com.best.deskclock.uicomponents.toast.CustomToast.show(mContext, R.string.calendar_pause_too_soon);
            update();
            return;
        }
        CalendarProfilePause.pause(mContext, mProfile.id, end);
        com.best.deskclock.uicomponents.toast.CustomToast.show(mContext, mContext.getString(R.string.calendar_pause_turned_off,
            CalendarAlarmLog.displayName(mProfile), CalendarProfilePause.formatEnd(mContext, end)));
        mDialog.dismiss();
    }

    // Showing

    private void update() {
        final long now = System.currentTimeMillis();
        final int hours = sumOf(mHourChips);
        final int days = sumOf(mDayChips);
        // Gray out what would go past 23 hours or 6 days; checked chips can always be unchecked.
        for (Chip chip : mHourChips) {
            chip.setEnabled(chip.isChecked() || hours + (Integer) chip.getTag() <= CalendarProfilePause.MAX_HOURS);
        }
        for (Chip chip : mDayChips) {
            chip.setEnabled(chip.isChecked() || days + (Integer) chip.getTag() <= CalendarProfilePause.MAX_DAYS);
        }
        final int workWeeks = sumOf(mWorkWeekChips);
        for (Chip chip : mWorkWeekChips) {
            chip.setEnabled(chip.isChecked() || workWeeks + (Integer) chip.getTag() <= MAX_WORK_WEEKS);
        }

        final long end = getEnd();
        final boolean chosen = end > now;
        mBinding.pauseConfirm.setEnabled(chosen);
        mBinding.pauseReset.setEnabled(end > 0);
        if (!chosen) {
            mBinding.pauseEndDate.setText(R.string.calendar_pause_choose);
            mBinding.pauseEndTime.setText("");
            mBinding.pauseEndTime.setVisibility(View.GONE);
            mBinding.pauseDuration.setVisibility(View.GONE);
            mBinding.pauseSkipped.setVisibility(View.GONE);
            mBinding.pauseMinus.setEnabled(false);
            return;
        }
        mBinding.pauseEndDate.setText(formatDay(mContext, end, now));
        mBinding.pauseEndTime.setText(DateUtils.formatDateTime(mContext, end, DateUtils.FORMAT_SHOW_TIME));
        mBinding.pauseEndTime.setVisibility(View.VISIBLE);
        mBinding.pauseDuration.setText(mContext.getString(R.string.calendar_pause_duration,
            formatDuration(mContext, end - now)));
        mBinding.pauseDuration.setVisibility(View.VISIBLE);
        mBinding.pauseMinus.setEnabled(CalendarProfilePause.canStepDown(end, now, true));

        int skipped = 0;
        for (long time : mAlarmTimes) {
            if (time >= now && time < end) {
                skipped++;
            }
        }
        mBinding.pauseSkipped.setText(skipped == 0
            ? mContext.getString(R.string.calendar_pause_none_skipped, CalendarAlarmLog.displayName(mProfile))
            : mContext.getResources().getQuantityString(R.plurals.calendar_pause_skipped,
                skipped, skipped, CalendarAlarmLog.displayName(mProfile)));
        mBinding.pauseSkipped.setVisibility(View.VISIBLE);
    }

    /** @return "Today", "Tomorrow" or the weekday and date */
    static String formatDay(Context context, long end, long now) {
        if (DateUtils.isToday(end)) {
            return context.getString(R.string.calendar_pause_today);
        }
        final Calendar tomorrow = Calendar.getInstance();
        tomorrow.setTimeInMillis(now);
        tomorrow.add(Calendar.DAY_OF_YEAR, 1);
        final Calendar c = Calendar.getInstance();
        c.setTimeInMillis(end);
        if (c.get(Calendar.YEAR) == tomorrow.get(Calendar.YEAR)
            && c.get(Calendar.DAY_OF_YEAR) == tomorrow.get(Calendar.DAY_OF_YEAR)) {
            return context.getString(R.string.calendar_pause_tomorrow);
        }
        return DateUtils.formatDateTime(context, end, DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_ABBREV_WEEKDAY
            | DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH);
    }

    /** @return for example "6 days, 12 h" or "2 h, 30 min", rounded to the minute */
    @NonNull
    static String formatDuration(Context context, long millis) {
        final long minutesTotal = Math.max(0, (millis + TimeUnit.SECONDS.toMillis(30)) / TimeUnit.MINUTES.toMillis(1));
        final int days = (int) (minutesTotal / (24 * 60));
        final int hours = (int) (minutesTotal / 60 % 24);
        final int minutes = (int) (minutesTotal % 60);
        final List<String> parts = new ArrayList<>();
        if (days > 0) {
            parts.add(context.getResources().getQuantityString(R.plurals.calendar_pause_days_count, days, days));
        }
        if (hours > 0) {
            parts.add(context.getResources().getQuantityString(R.plurals.calendar_pause_hours_count, hours, hours));
        }
        if (minutes > 0 && days == 0) {
            parts.add(context.getResources().getQuantityString(R.plurals.calendar_pause_minutes_count, minutes, minutes));
        }
        if (parts.isEmpty()) {
            parts.add(context.getResources().getQuantityString(R.plurals.calendar_pause_minutes_count, 0, 0));
        }
        return String.join(", ", parts);
    }
}
