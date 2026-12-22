// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.Context;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentManager;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.databinding.CalendarPauseSheetBinding;
import com.best.deskclock.mighty.mute.GlobalMuteController;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.uicomponents.toast.CustomToast;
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
 * Two kinds of chips: six presets in two rows of three: 1 hour, until tomorrow,
 * until Sunday (back on Monday 00:00), 1 week, 2 weeks, until the end of the month; one at a time.
 * And work weeks 1 to 5 (Monday to Friday, back on Saturday 00:00), which add up to at most 5 work
 * weeks and replace the preset.
 * Any other end is set with Date and Time, which replace the chips. "Until tomorrow" is chosen when
 * the picker opens, so it can always be saved, also when no alarm falls into the pause: events may still be added.
 */
public final class CalendarPauseSheet {

    /** Work weeks that can be added up. */
    static final int MAX_WORK_WEEKS = 5;

    private static final String TAG_DATE = "calendar_pause_date";
    private static final String TAG_TIME = "calendar_pause_time";

    /** The presets, in the order of the chips. */
    static final int PRESET_HOUR = 1;
    static final int PRESET_TOMORROW = 2;
    static final int PRESET_SUNDAY = 3;
    static final int PRESET_WEEK = 4;
    static final int PRESET_TWO_WEEKS = 5;
    static final int PRESET_MONTH = 6;

    private final Context mContext;
    private final FragmentManager mFragmentManager;
    private final CalendarProfile mProfile;
    private final CalendarPauseSheetBinding mBinding;
    private final BottomSheetDialog mDialog;
    /** "Until Sunday". */
    private Chip mSundayChip;
    /** "Until tomorrow": checked when the picker opens and when nothing else is. */
    private Chip mDefaultChip;
    /** All presets, "Until Sunday" included; at most one is checked. */
    private final List<Chip> mPresetChips = new ArrayList<>();
    private final List<Chip> mWorkWeekChips = new ArrayList<>();
    /** Begins of the profile's switched-on alarms, to say how many the pause skips. */
    private final List<Long> mAlarmTimes = new ArrayList<>();
    /** Set with Date or Time instead of the chips; 0 when the chips decide. */
    private long mCustomEnd;
    /** Set while the chips are changed from code, so their listeners don't react. */
    private boolean mUpdating;
    /** "Silence until..." (bell, #36) instead of "Turn off until...". */
    private final boolean mSilence;
    /**
     * For all alarms (Settings > Quiet time) instead of one profile: "Global off" or, with
     * {@link #mSilence}, "Global mute". {@link #mProfile} is {@code null} then.
     */
    private final boolean mGlobal;
    /** Global mute: the mode chips, "Vibrate" and "Silent". */
    private Chip mVibrateChip;
    /** Called after a global choice is saved, to update the settings row. */
    private Runnable mOnSaved;
    /** Settings > Morning agenda: "Off until" for the agenda instead of alarms. */
    private boolean mAgenda;
    /** Tasker task of the profile editor (#77): gets the chosen end instead of saving it. */
    @androidx.annotation.Nullable
    private java.util.function.LongConsumer mTaskerOnEnd;
    /** The Tasker task's current "Off until", 0 if none. */
    private long mTaskerCurrentEnd;
    /** Title and hint of an editor switch's sheet: Tasker's, or the task list's. */
    private int mEditorTitle = R.string.tasker_sheet_title;
    private int mEditorHint = R.string.tasker_sheet_hint;

    private CalendarPauseSheet(Context context, FragmentManager fragmentManager, CalendarProfile profile,
            boolean silence) {
        mContext = context;
        mSilence = silence;
        mGlobal = profile == null;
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
        return show(context, fragmentManager, profile, false);
    }

    /**
     * Shows the picker for the profile: with {@code silence}, the same picker for "Silence until..."
     * (long press on the bell, #36): the alarms still show and vibrate, without sound.
     */
    public static CalendarPauseSheet show(Context context, FragmentManager fragmentManager, CalendarProfile profile,
            boolean silence) {
        final CalendarPauseSheet sheet = new CalendarPauseSheet(context, fragmentManager, profile, silence);
        sheet.bind();
        sheet.mDialog.show();
        return sheet;
    }

    /**
     * Shows the picker for all alarms (Settings > Quiet time): with {@code mute}, "Global mute" (the
     * alarms show without sound, they vibrate or not as chosen); otherwise "Global off" (no alarm
     * rings at all). {@code onSaved} runs after saving.
     */
    public static CalendarPauseSheet showGlobal(Context context, FragmentManager fragmentManager, boolean mute,
            Runnable onSaved) {
        final CalendarPauseSheet sheet = new CalendarPauseSheet(context, fragmentManager, null, mute);
        sheet.mOnSaved = onSaved;
        sheet.bind();
        sheet.mDialog.show();
        return sheet;
    }

    /**
     * Shows the picker for the morning agenda (Settings > Morning agenda): no agenda until the
     * chosen end, then it comes back by itself. {@code onSaved} runs after saving.
     */
    public static CalendarPauseSheet showAgenda(Context context, FragmentManager fragmentManager, Runnable onSaved) {
        final CalendarPauseSheet sheet = new CalendarPauseSheet(context, fragmentManager, null, false);
        sheet.mAgenda = true;
        sheet.mOnSaved = onSaved;
        sheet.bind();
        sheet.mDialog.show();
        return sheet;
    }

    /**
     * Shows the picker for a profile's Tasker task in the profile editor (#77). The chosen end
     * goes to {@code onEnd}; the editor saves it with the profile.
     *
     * @param currentEnd the task's current "Off until", 0 if none
     */
    public static CalendarPauseSheet showTasker(Context context, FragmentManager fragmentManager, long currentEnd,
            java.util.function.LongConsumer onEnd) {
        return showForEditor(context, fragmentManager, currentEnd, onEnd,
            R.string.tasker_sheet_title, R.string.tasker_sheet_hint);
    }

    /**
     * Shows the picker for a profile's task list in the profile editor, like
     * {@link #showTasker}: the chosen end goes to {@code onEnd}.
     */
    public static CalendarPauseSheet showTaskList(Context context, FragmentManager fragmentManager, long currentEnd,
            java.util.function.LongConsumer onEnd) {
        return showForEditor(context, fragmentManager, currentEnd, onEnd,
            R.string.task_list_sheet_title, R.string.task_list_sheet_hint);
    }

    /** "Off until" for a profile's Focus in the profile editor (#112), like {@link #showTaskList}. */
    public static CalendarPauseSheet showFocus(Context context, FragmentManager fragmentManager, long currentEnd,
            java.util.function.LongConsumer onEnd) {
        return showForEditor(context, fragmentManager, currentEnd, onEnd,
            R.string.focus_sheet_title, R.string.focus_sheet_hint);
    }

    /**
     * "Off until" for Settings > Widgets > Statistics when empty (#113): the chosen end goes to
     * {@code onEnd}.
     */
    public static CalendarPauseSheet showWidgetStats(Context context, FragmentManager fragmentManager,
            java.util.function.LongConsumer onEnd) {
        return showForEditor(context, fragmentManager, WidgetStats.getOffUntil(context), onEnd,
            R.string.widget_stats_sheet_title, R.string.widget_stats_sheet_hint);
    }

    /**
     * "Off until" for a switch of the profile editor: the chosen end goes to {@code onEnd}, which
     * the editor saves with the profile.
     */
    private static CalendarPauseSheet showForEditor(Context context, FragmentManager fragmentManager,
            long currentEnd, java.util.function.LongConsumer onEnd, int title, int hint) {
        final CalendarPauseSheet sheet = new CalendarPauseSheet(context, fragmentManager, null, false);
        sheet.mTaskerOnEnd = onEnd;
        sheet.mTaskerCurrentEnd = currentEnd;
        sheet.mEditorTitle = title;
        sheet.mEditorHint = hint;
        sheet.bind();
        sheet.mDialog.show();
        return sheet;
    }

    /**
     * "Off until" for "Bring back" in Settings > Task lists (#114): task lists closed before they
     * are done don't come back before the chosen end, which goes to {@code onEnd}.
     */
    public static CalendarPauseSheet showBringBack(Context context, FragmentManager fragmentManager,
            long currentEnd, java.util.function.LongConsumer onEnd) {
        return showForEditor(context, fragmentManager, currentEnd, onEnd,
            R.string.task_list_back_sheet_title, R.string.task_list_back_sheet_hint);
    }

    /**
     * "Off until" for a task list's regex coupling (list editor): like {@link #showTaskList}, saved
     * with the list.
     */
    public static CalendarPauseSheet showRegexCoupling(Context context, FragmentManager fragmentManager,
            long currentEnd, java.util.function.LongConsumer onEnd) {
        final CalendarPauseSheet sheet = new CalendarPauseSheet(context, fragmentManager, null, false);
        sheet.mTaskerOnEnd = onEnd;
        sheet.mTaskerCurrentEnd = currentEnd;
        sheet.mEditorTitle = R.string.task_list_coupling_sheet_title;
        sheet.mEditorHint = R.string.task_list_coupling_sheet_hint;
        sheet.bind();
        sheet.mDialog.show();
        return sheet;
    }

    /** @return {@code true} if the picker is not about alarms, so it counts none. */
    private boolean countsNoAlarms() {
        return mAgenda || mTaskerOnEnd != null;
    }

    @VisibleForTesting
    CalendarPauseSheetBinding getBinding() {
        return mBinding;
    }

    public BottomSheetDialog getDialog() {
        return mDialog;
    }

    private void bind() {
        if (mTaskerOnEnd != null) {
            mBinding.pauseTitle.setText(mEditorTitle);
        } else if (mAgenda) {
            mBinding.pauseTitle.setText(R.string.morning_agenda_sheet_title);
        } else if (mGlobal) {
            mBinding.pauseTitle.setText(mSilence ? R.string.global_mute_sheet_title : R.string.global_off_sheet_title);
        } else {
            mBinding.pauseTitle.setText(mContext.getString(
                mSilence ? R.string.calendar_silence_title : R.string.calendar_pause_title,
                CalendarAlarmLog.displayName(mProfile)));
        }
        if (mTaskerOnEnd != null) {
            mBinding.pauseHint.setText(mEditorHint);
            mBinding.pauseSkipped.setVisibility(View.GONE);
        } else if (mAgenda) {
            mBinding.pauseHint.setText(R.string.morning_agenda_sheet_hint);
            mBinding.pauseSkipped.setVisibility(View.GONE);
        } else if (mGlobal) {
            mBinding.pauseHint.setText(mSilence ? R.string.global_mute_sheet_hint : R.string.global_off_sheet_hint);
            mBinding.pauseBackOn.setText(mSilence ? R.string.calendar_silence_back_on : R.string.calendar_pause_back_on);
            mBinding.pauseConfirm.setText(mSilence ? R.string.calendar_silence_confirm : R.string.calendar_pause_confirm);
        } else if (mSilence) {
            mBinding.pauseHint.setText(R.string.calendar_silence_hint);
            mBinding.pauseBackOn.setText(R.string.calendar_silence_back_on);
            mBinding.pauseConfirm.setText(R.string.calendar_silence_confirm);
        }
        final LayoutInflater inflater = LayoutInflater.from(mContext);
        // Two rows of three, so the rows look the same in every language.
        mPresetChips.add(addChip(inflater, mBinding.pauseWeeks,
            mContext.getString(R.string.calendar_pause_preset_hour), PRESET_HOUR, null));
        mDefaultChip = addChip(inflater, mBinding.pauseWeeks,
            mContext.getString(R.string.calendar_pause_preset_tomorrow), PRESET_TOMORROW, null);
        mPresetChips.add(mDefaultChip);
        mSundayChip = addChip(inflater, mBinding.pauseWeeks, mContext.getString(R.string.calendar_pause_until_sunday),
            PRESET_SUNDAY, null);
        mPresetChips.add(mSundayChip);
        mPresetChips.add(addChip(inflater, mBinding.pausePresetsMore,
            mContext.getString(R.string.calendar_pause_preset_week), PRESET_WEEK, null));
        mPresetChips.add(addChip(inflater, mBinding.pausePresetsMore,
            mContext.getString(R.string.calendar_pause_preset_two_weeks), PRESET_TWO_WEEKS, null));
        mPresetChips.add(addChip(inflater, mBinding.pausePresetsMore,
            mContext.getString(R.string.calendar_pause_preset_month), PRESET_MONTH, null));
        for (int i = 1; i <= MAX_WORK_WEEKS; i++) {
            mWorkWeekChips.add(addChip(inflater, mBinding.pauseWorkWeeks, String.valueOf(i), i,
                mContext.getResources().getQuantityString(R.plurals.calendar_pause_work_weeks_count, i, i)));
        }
        for (Chip chip : mPresetChips) {
            chip.setOnCheckedChangeListener((c, checked) -> onChipChanged(c, checked));
        }
        for (Chip chip : mWorkWeekChips) {
            chip.setOnCheckedChangeListener((c, checked) -> onChipChanged(c, checked));
        }

        mBinding.pausePickDate.setOnClickListener(v -> pickDate());
        mBinding.pausePickTime.setOnClickListener(v -> pickTime());
        mBinding.pauseReset.setOnClickListener(v -> reset());
        mBinding.pauseCancel.setOnClickListener(v -> mDialog.dismiss());
        mBinding.pauseConfirm.setOnClickListener(v -> confirm());

        if (mGlobal && mSilence) {
            mBinding.pauseModeSection.setVisibility(View.VISIBLE);
            mBinding.pauseMode.setVisibility(View.VISIBLE);
            final boolean active = GlobalMuteController.isActive(mContext);
            final GlobalMuteController.Mode mode = active
                ? GlobalMuteController.getMode(mContext)
                : GlobalMuteController.getLastMode(mContext);
            mVibrateChip = addChip(inflater, mBinding.pauseMode,
                mContext.getString(R.string.global_mute_mode_vibrate), 1, null);
            final Chip silentChip = addChip(inflater, mBinding.pauseMode,
                mContext.getString(R.string.global_mute_mode_silent), 0, null);
            mBinding.pauseMode.setSingleSelection(true);
            mBinding.pauseMode.setSelectionRequired(true);
            (mode == GlobalMuteController.Mode.SILENT ? silentChip : mVibrateChip)
                .setChecked(true);
        }

        final long currentEnd = !mGlobal ? 0 : mTaskerOnEnd != null ? mTaskerCurrentEnd
            : mAgenda ? MorningAgenda.getOffUntil(mContext) : mSilence
            ? GlobalMuteController.getEndTime(mContext)
            : GlobalMuteController.getOffEndTime(mContext);
        if (mGlobal && currentEnd > System.currentTimeMillis()
                && currentEnd != GlobalMuteController.FOREVER) {
            // An active global choice starts with its current end, to change it.
            mCustomEnd = currentEnd;
        } else if (mGlobal) {
            checkDefaultOnly();
        } else if (mSilence && mProfile.isSilentUntil() && mProfile.silentUntil > System.currentTimeMillis()) {
            // A silenced profile starts with the current end of its silence, to change it.
            mCustomEnd = mProfile.silentUntil;
        } else if (!mSilence && mProfile.isPaused() && mProfile.offUntil > System.currentTimeMillis()) {
            // A paused profile starts with its current end, to change it.
            mCustomEnd = mProfile.offUntil;
        } else {
            checkDefaultOnly();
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
        if (countsNoAlarms()) {
            return;
        }
        final Context appContext = mContext.getApplicationContext();
        final long profileId = mGlobal ? -1 : mProfile.id;
        AppExecutors.getDiskIO().execute(() -> {
            final List<Long> times = new ArrayList<>();
            // For all alarms: only those of switched-on profiles, without profile tests.
            final java.util.Set<Long> onProfiles = new java.util.HashSet<>();
            if (mGlobal) {
                for (CalendarProfile profile : CalendarProfile.getProfiles(appContext.getContentResolver())) {
                    if (profile.enabled) {
                        onProfiles.add(profile.id);
                    }
                }
            }
            for (CalendarAlarmEvent event : mGlobal
                ? CalendarAlarmEvent.getAllEvents(appContext.getContentResolver())
                : CalendarAlarmEvent.getEventsForProfile(appContext.getContentResolver(), profileId)) {
                if (mGlobal && (event.isTest() || !onProfiles.contains(event.profileId))) {
                    continue;
                }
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

    private int workWeeks() {
        int sum = 0;
        for (Chip chip : mWorkWeekChips) {
            if (chip.isChecked()) {
                sum += (Integer) chip.getTag();
            }
        }
        return sum;
    }

    /** @return the checked preset, or 0 */
    private int preset() {
        for (Chip chip : mPresetChips) {
            if (chip.isChecked()) {
                return (Integer) chip.getTag();
            }
        }
        return 0;
    }

    /**
     * Work weeks add up; a preset stands alone. With no chip left and no date of its own,
     * "Until tomorrow" comes back, so there is always an end to save.
     */
    private void onChipChanged(android.widget.CompoundButton changed, boolean checked) {
        if (mUpdating) {
            return;
        }
        mUpdating = true;
        mCustomEnd = 0;
        if (checked) {
            if (mPresetChips.contains(changed)) {
                uncheck(mWorkWeekChips);
                for (Chip chip : mPresetChips) {
                    if (chip != changed) {
                        chip.setChecked(false);
                    }
                }
            } else {
                uncheck(mPresetChips);
            }
        } else if (workWeeks() == 0 && preset() == 0) {
            mDefaultChip.setChecked(true);
        }
        mUpdating = false;
        update();
    }

    private static void uncheck(List<Chip> chips) {
        for (Chip chip : chips) {
            chip.setChecked(false);
        }
    }

    private void checkDefaultOnly() {
        mUpdating = true;
        uncheck(mWorkWeekChips);
        uncheck(mPresetChips);
        mDefaultChip.setChecked(true);
        mUpdating = false;
    }

    /** @return the chosen end */
    @VisibleForTesting
    long getEnd() {
        if (mCustomEnd > 0) {
            return mCustomEnd;
        }
        final int workWeeks = workWeeks();
        return workWeeks > 0 ? endFor(System.currentTimeMillis(), workWeeks)
            : presetEnd(System.currentTimeMillis(), preset());
    }

    /** @return the end for the chips: the work weeks, or "Until Sunday" when none is checked */
    static long endFor(long now, int workWeeks) {
        return workWeeks > 0
            ? CalendarProfilePause.workWeeks(now, Math.min(workWeeks, MAX_WORK_WEEKS))
            : CalendarProfilePause.untilSunday(now);
    }

    /** @return the end of a preset; "Until tomorrow" for none */
    static long presetEnd(long now, int preset) {
        switch (preset) {
            case PRESET_HOUR:
                return CalendarProfilePause.hoursFromNow(now, 1);
            case PRESET_WEEK:
                return CalendarProfilePause.weeksFromNow(now, 1);
            case PRESET_TWO_WEEKS:
                return CalendarProfilePause.weeksFromNow(now, 2);
            case PRESET_MONTH:
                return CalendarProfilePause.untilEndOfMonth(now);
            case PRESET_SUNDAY:
                return CalendarProfilePause.untilSunday(now);
            default:
                return CalendarProfilePause.untilTomorrow(now);
        }
    }

    /** Switches from the chips to an end of its own. */
    private void setCustomEnd(long end) {
        mUpdating = true;
        uncheck(mWorkWeekChips);
        uncheck(mPresetChips);
        mUpdating = false;
        mCustomEnd = CalendarProfilePause.clampEnd(end, System.currentTimeMillis());
        update();
    }

    private void pickDate() {
        final long end = getEnd();
        // The date picker works in UTC days.
        final Calendar local = Calendar.getInstance();
        local.setTimeInMillis(end);
        final Calendar utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        utc.clear();
        utc.set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH));
        final Calendar localToday = Calendar.getInstance();
        final Calendar today = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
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
            // The day changes, the time of day stays.
            final Calendar result = Calendar.getInstance();
            result.setTimeInMillis(end);
            result.set(picked.get(Calendar.YEAR), picked.get(Calendar.MONTH), picked.get(Calendar.DAY_OF_MONTH));
            setCustomEnd(result.getTimeInMillis());
        });
        picker.show(mFragmentManager, TAG_DATE);
    }

    private void pickTime() {
        final long end = getEnd();
        final Calendar c = Calendar.getInstance();
        c.setTimeInMillis(end);
        final MaterialTimePicker picker = new MaterialTimePicker.Builder()
            .setTimeFormat(DateFormat.is24HourFormat(mContext) ? TimeFormat.CLOCK_24H : TimeFormat.CLOCK_12H)
            .setHour(c.get(Calendar.HOUR_OF_DAY))
            .setMinute(c.get(Calendar.MINUTE))
            .build();
        picker.addOnPositiveButtonClickListener(v -> setCustomEnd(withTime(end, picker.getHour(), picker.getMinute(),
            System.currentTimeMillis())));
        picker.show(mFragmentManager, TAG_TIME);
    }

    /**
     * After a rotation Android shows an open Date or Time picker again, but this sheet is gone:
     * the picker would set nothing, so it closes too.
     */
    public static void dismissRestoredPickers(FragmentManager fragmentManager) {
        for (String tag : new String[]{TAG_DATE, TAG_TIME}) {
            if (fragmentManager.findFragmentByTag(tag) instanceof DialogFragment picker) {
                picker.dismissAllowingStateLoss();
            }
        }
    }

    /** @return the day of {@code end} at the time; a time already past today means tomorrow */
    static long withTime(long end, int hour, int minute, long now) {
        final Calendar result = Calendar.getInstance();
        result.setTimeInMillis(end);
        result.set(Calendar.HOUR_OF_DAY, hour);
        result.set(Calendar.MINUTE, minute);
        result.set(Calendar.SECOND, 0);
        result.set(Calendar.MILLISECOND, 0);
        if (result.getTimeInMillis() <= now) {
            result.add(Calendar.DAY_OF_YEAR, 1);
        }
        return result.getTimeInMillis();
    }

    private void reset() {
        mCustomEnd = 0;
        checkDefaultOnly();
        update();
    }

    private void confirm() {
        // The same end as is saved (at least a minute ahead), so the message tells the truth.
        final long end = CalendarProfilePause.clampEnd(getEnd(), System.currentTimeMillis());
        if (mTaskerOnEnd != null) {
            mTaskerOnEnd.accept(end);
            mDialog.dismiss();
            return;
        }
        if (mAgenda) {
            MorningAgenda.offUntil(mContext, end);
            CustomToast.show(mContext, mContext.getString(R.string.morning_agenda_off_done,
                CalendarProfilePause.formatEnd(mContext, end)));
            if (mOnSaved != null) {
                mOnSaved.run();
            }
            mDialog.dismiss();
            return;
        }
        if (mGlobal) {
            if (mSilence) {
                GlobalMuteController.enableUntil(mContext, end,
                    mVibrateChip.isChecked() ? GlobalMuteController.Mode.VIBRATE
                        : GlobalMuteController.Mode.SILENT);
            } else {
                GlobalMuteController.offUntil(mContext, end);
            }
            CustomToast.show(mContext, mContext.getString(
                mSilence ? R.string.global_mute_done : R.string.global_off_done,
                CalendarProfilePause.formatEnd(mContext, end)));
            if (mOnSaved != null) {
                mOnSaved.run();
            }
            mDialog.dismiss();
            return;
        }
        if (mSilence) {
            CalendarProfilePause.silence(mContext, mProfile.id, end);
        } else {
            CalendarProfilePause.pause(mContext, mProfile.id, end);
        }
        CustomToast.show(mContext, mContext.getString(
            mSilence ? R.string.calendar_silence_done : R.string.calendar_pause_turned_off,
            CalendarAlarmLog.displayName(mProfile), CalendarProfilePause.formatEnd(mContext, end)));
        mDialog.dismiss();
    }

    // Showing

    private void update() {
        final long now = System.currentTimeMillis();
        // Gray out work weeks that would go past 5; checked ones can always be unchecked.
        final int workWeeks = workWeeks();
        for (Chip chip : mWorkWeekChips) {
            chip.setEnabled(chip.isChecked() || workWeeks + (Integer) chip.getTag() <= MAX_WORK_WEEKS);
        }
        mBinding.pauseReset.setEnabled(mCustomEnd > 0 || workWeeks > 0 || preset() != PRESET_TOMORROW);

        final long end = getEnd();
        mBinding.pauseEndDate.setText(formatDay(mContext, end, now));
        mBinding.pauseEndTime.setText(DateUtils.formatDateTime(mContext, end, DateUtils.FORMAT_SHOW_TIME));
        mBinding.pauseDuration.setText(mContext.getString(
            mSilence ? R.string.calendar_silence_duration : R.string.calendar_pause_duration,
            formatDuration(mContext, end - now)));

        if (countsNoAlarms()) {
            return;
        }
        // Only for information: saving works the same with no alarm in the pause.
        int skipped = 0;
        for (long time : mAlarmTimes) {
            if (time >= now && time < end) {
                skipped++;
            }
        }
        if (mGlobal) {
            mBinding.pauseSkipped.setText(skipped == 0
                ? mContext.getString(R.string.global_none_in_time)
                : mContext.getResources().getQuantityString(
                    mSilence ? R.plurals.global_mute_count : R.plurals.global_off_count, skipped, skipped));
            return;
        }
        mBinding.pauseSkipped.setText(skipped == 0
            ? mContext.getString(R.string.calendar_pause_none_skipped, CalendarAlarmLog.displayName(mProfile))
            : mContext.getResources().getQuantityString(
                mSilence ? R.plurals.calendar_silence_silent : R.plurals.calendar_pause_skipped,
                skipped, skipped, CalendarAlarmLog.displayName(mProfile)));
    }

    /** @return "Today", "Tomorrow" or the weekday and date */
    static String formatDay(Context context, long end, long now) {
        final Calendar c = Calendar.getInstance();
        c.setTimeInMillis(end);
        final Calendar day = Calendar.getInstance();
        day.setTimeInMillis(now);
        if (sameDay(c, day)) {
            return context.getString(R.string.calendar_pause_today);
        }
        day.add(Calendar.DAY_OF_YEAR, 1);
        if (sameDay(c, day)) {
            return context.getString(R.string.calendar_pause_tomorrow);
        }
        return DateUtils.formatDateTime(context, end, DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_ABBREV_WEEKDAY
            | DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH);
    }

    private static boolean sameDay(Calendar a, Calendar b) {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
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
