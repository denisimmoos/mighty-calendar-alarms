// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static android.view.View.GONE;
import static android.view.View.VISIBLE;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Paint;
import android.os.Bundle;
import android.widget.ListAdapter;
import android.provider.CalendarContract;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.widget.NumberPicker;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentManager;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.databinding.AlarmSeriesActivityBinding;
import com.best.deskclock.events.Events;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.uicomponents.CollapsingToolbarBaseActivity;
import com.best.deskclock.uicomponents.toast.CustomToast;
import com.best.deskclock.utils.LogUtils;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.datepicker.CalendarConstraints;
import com.google.android.material.datepicker.DateValidatorPointForward;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textview.MaterialTextView;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * The word board: builds an alarm series by tapping words, such as
 * "Every · last · Wednesday · of the month · at 09:00 · for 1 h · forever", "Every · 27th",
 * "Every · year · 27 · March" or set dates such as "On the · 7 · 9 · 12 · October · at 09:30".
 * The board only offers words that fit next; numbers, times and lengths of any size come from a
 * picker. The next dates show live, and a tap on one skips it. Then title, description, location,
 * offset and calendar; Create adds the calendar event(s) and a profile that matches the title, and
 * opens it. An existing repeating event can be opened on the board, changed and saved.
 */
public final class AlarmSeriesActivity extends CollapsingToolbarBaseActivity {

    /** The calendar used last, chosen first next time. Saved in the backup like every setting. */
    static final String KEY_LAST_CALENDAR = "key_series_last_calendar_id";

    private static final int PREVIEW_DATES = 6;
    private static final String TITLE_PREFIX = "Alarm: ";
    private static final int[] OFFSETS = {0, 5, 10, 15, 30, 60};

    private static final String STATE_WORDS = "series_words";
    private static final String STATE_UNTIL = "series_until";
    private static final String STATE_START = "series_start";
    private static final String STATE_SKIPPED = "series_skipped";
    private static final String STATE_EDIT_EVENT = "series_edit_event";
    private static final String STATE_EDIT_START = "series_edit_start";
    private static final String STATE_EDIT_RULE = "series_edit_rule";
    private static final String STATE_EDIT_ALL_DAY = "series_edit_all_day";
    private static final String STATE_EDIT_CALENDAR = "series_edit_calendar";
    private static final String STATE_ANCHOR = "series_anchor";
    private static final String STATE_CALENDAR = "series_calendar";
    private static final String STATE_OFFSET = "series_offset";

    /** Tags of the pickers; the time picker's ends with the type of the word it adds. */
    private static final String TAG_TIME = "series_time_";
    private static final String TAG_LENGTH = "series_length";
    private static final String TAG_UNTIL = "series_until";
    private static final String TAG_START = "series_start";
    private static final String TAG_SKIP = "series_skip";

    private AlarmSeriesActivityBinding mBinding;
    private final AlarmSeries mSeries = new AlarmSeries();
    private List<DeviceCalendars.CalendarInfo> mCalendars = List.of();
    private DeviceCalendars.CalendarInfo mCalendar;
    /** The calendar to choose once the calendars are read, or -1 for the one used last. */
    private long mSelectCalendarId = -1;
    /** The profiles there are, to warn when one of them already rings for the title. */
    private List<CalendarProfile> mProfiles = List.of();
    /** The profile that already rings for the title, or null. */
    private CalendarProfile mOverlapWinner;
    /** Adds the event(s) to the calendar only, for the profile that already rings for them. */
    private boolean mUseExisting;
    /** The repeating event opened on the board to be changed, or -1 for a new series. */
    private long mEditEventId = -1;
    /** The calendar of the edited event: a series stays in its calendar. */
    private long mEditCalendarId = -1;
    private long mEditStart;
    private String mEditRule;
    private boolean mEditAllDay;
    private int mOffsetMinutes;

    public static Intent createIntent(Context context) {
        return new Intent(context, AlarmSeriesActivity.class);
    }

    @Override
    protected String getActivityTitle() {
        return getString(R.string.series_title);
    }

    private boolean isEditing() {
        return mEditEventId >= 0;
    }

    private final ActivityResultLauncher<String> mWritePermission = registerForActivityResult(
        new ActivityResultContracts.RequestPermission(), granted -> {
            if (granted) {
                create();
            } else {
                CustomToast.showLong(this, getString(R.string.calendar_alarm_permission_denied));
            }
        });

    private final ActivityResultLauncher<String> mReadPermission = registerForActivityResult(
        new ActivityResultContracts.RequestPermission(), granted -> {
            if (granted) {
                loadCalendars(mSelectCalendarId);
            } else {
                CustomToast.showLong(this, getString(R.string.calendar_alarm_permission_denied));
            }
        });

    /** Runs {@code action}, or asks for the calendar permission first: without it there is no calendar. */
    private void withCalendars(Runnable action) {
        if (DeviceCalendars.hasPermission(this)) {
            action.run();
        } else {
            mReadPermission.launch(Manifest.permission.READ_CALENDAR);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mBinding = AlarmSeriesActivityBinding.inflate(getLayoutInflater(), mBaseBinding.contentFrame, true);
        if (savedInstanceState == null
            && getIntent().getIntExtra(Events.EXTRA_EVENT_LABEL, 0) == R.string.label_shortcut) {
            // Lets the launcher rank the "New alarm series" shortcut by use.
            Events.sendAlarmEvent(R.string.action_create_series, R.string.label_shortcut);
        }
        mBinding.seriesUndo.setOnClickListener(v -> {
            mSeries.undo();
            update();
        });
        mBinding.seriesStartOver.setOnClickListener(v -> {
            mSeries.clear();
            update();
        });
        mBinding.seriesEditExisting.setOnClickListener(v -> withCalendars(this::chooseSeries));
        mBinding.seriesTitleInput.setText(TITLE_PREFIX);
        mBinding.seriesTitleInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                updateTitle();
            }
        });
        mBinding.seriesMatch.setOnCheckedStateChangeListener((group, ids) -> updateTitle());
        mBinding.seriesCalendar.setOnClickListener(v -> withCalendars(this::chooseCalendar));
        mBinding.seriesStart.setOnClickListener(v -> pickStart());
        mBinding.seriesSkip.setOnClickListener(v -> pickSkip());
        mBinding.seriesCreate.setOnClickListener(v -> {
            mUseExisting = false;
            create();
        });
        mBinding.seriesUseExisting.setOnClickListener(v -> {
            mUseExisting = true;
            create();
        });
        if (savedInstanceState != null) {
            mOffsetMinutes = savedInstanceState.getInt(STATE_OFFSET);
        }
        bindOffsets();
        if (savedInstanceState != null) {
            final int[] words = savedInstanceState.getIntArray(STATE_WORDS);
            if (words != null) {
                mSeries.restore(words, savedInstanceState.getLong(STATE_UNTIL),
                    savedInstanceState.getLong(STATE_START), savedInstanceState.getLongArray(STATE_SKIPPED));
            }
            mEditEventId = savedInstanceState.getLong(STATE_EDIT_EVENT, -1);
            mEditStart = savedInstanceState.getLong(STATE_EDIT_START);
            mEditRule = savedInstanceState.getString(STATE_EDIT_RULE);
            mEditAllDay = savedInstanceState.getBoolean(STATE_EDIT_ALL_DAY);
            mEditCalendarId = savedInstanceState.getLong(STATE_EDIT_CALENDAR, -1);
            mSeries.setAnchor(savedInstanceState.getLong(STATE_ANCHOR));
            mSelectCalendarId = savedInstanceState.getLong(STATE_CALENDAR, -1);
            listenToRestoredPickers();
        }
        loadCalendars(isEditing() ? mEditCalendarId : mSelectCalendarId);
        update();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putIntArray(STATE_WORDS, mSeries.toArray());
        outState.putLong(STATE_UNTIL, mSeries.until());
        outState.putLong(STATE_START, mSeries.start());
        outState.putLongArray(STATE_SKIPPED, mSeries.skippedArray());
        outState.putLong(STATE_EDIT_EVENT, mEditEventId);
        outState.putLong(STATE_EDIT_START, mEditStart);
        outState.putString(STATE_EDIT_RULE, mEditRule);
        outState.putBoolean(STATE_EDIT_ALL_DAY, mEditAllDay);
        outState.putLong(STATE_EDIT_CALENDAR, mEditCalendarId);
        outState.putLong(STATE_ANCHOR, mSeries.anchor());
        outState.putLong(STATE_CALENDAR, mCalendar == null ? mSelectCalendarId : mCalendar.id);
        outState.putInt(STATE_OFFSET, mOffsetMinutes);
    }

    @VisibleForTesting
    AlarmSeries getSeries() {
        return mSeries;
    }

    @VisibleForTesting
    AlarmSeriesActivityBinding getBinding() {
        return mBinding;
    }

    private float dp(int value) {
        return value * getResources().getDisplayMetrics().density;
    }

    /** Shows the sentence, the next dates and the board for the words so far. */
    @VisibleForTesting
    void update() {
        mSeries.pruneSkipped(System.currentTimeMillis());
        final boolean empty = mSeries.isEmpty();
        mBinding.seriesSentence.setText(empty ? getString(R.string.series_hint) : mSeries.sentence(this));
        mBinding.seriesSentence.setAlpha(empty ? 0.7f : 1f);
        mBinding.seriesEditRow.setVisibility(empty ? GONE : VISIBLE);
        mBinding.seriesEditExisting.setVisibility(empty && !isEditing() ? VISIBLE : GONE);
        setTitle(getString(isEditing() ? R.string.series_title_edit : R.string.series_title));
        updatePreview();
        updateBoard();
        final boolean complete = mSeries.isComplete();
        mBinding.seriesOptions.setVisibility(complete ? VISIBLE : GONE);
        mBinding.seriesEvent.setVisibility(complete ? VISIBLE : GONE);
        updateOptions();
        updateTitle();
    }

    private void updatePreview() {
        final long now = System.currentTimeMillis();
        final List<Long> dates = mSeries.nextDates(now, PREVIEW_DATES + 1, true);
        final List<String> notes = mSeries.notes(this, now);
        mBinding.seriesPreviewCard.setVisibility(dates.isEmpty() && notes.isEmpty() ? GONE : VISIBLE);
        mBinding.seriesNotes.setText(String.join("\n\n", notes));
        mBinding.seriesNotes.setVisibility(notes.isEmpty() ? GONE : VISIBLE);
        mBinding.seriesDates.removeAllViews();
        final java.text.DateFormat timeFormat = DateFormat.getTimeFormat(this);
        final String dateSkeleton = DateFormat.getBestDateTimePattern(
            getResources().getConfiguration().getLocales().get(0), "EEEdMMMyyyy");
        for (int i = 0; i < Math.min(PREVIEW_DATES, dates.size()); i++) {
            final long begin = dates.get(i);
            final MaterialTextView line = new MaterialTextView(this);
            String text = DateFormat.format(dateSkeleton, begin).toString();
            if (mSeries.isAllDay()) {
                text += "  ·  " + getString(R.string.series_all_day_line);
            } else if (mSeries.hasTime()) {
                text += "  ·  " + timeFormat.format(begin);
                if (mSeries.hasDuration()) {
                    text += " – " + timeFormat.format(begin + mSeries.durationMinutes() * 60_000L);
                }
            }
            if (mSeries.isSkipped(begin)) {
                text += "  (" + getString(R.string.series_skipped_mark) + ")";
                line.setPaintFlags(line.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
                line.setAlpha(0.5f);
            }
            line.setText(text);
            line.setTextSize(15);
            line.setFontFeatureSettings("tnum");
            final int pad = Math.round(dp(5));
            line.setPadding(0, pad, 0, pad);
            line.setOnClickListener(v -> {
                mSeries.toggleSkip(begin);
                update();
            });
            mBinding.seriesDates.addView(line);
        }
        if (dates.size() > PREVIEW_DATES) {
            final MaterialTextView more = new MaterialTextView(this);
            more.setText(R.string.series_more_dates);
            more.setTextSize(14);
            more.setAlpha(0.7f);
            mBinding.seriesDates.addView(more);
        }
        if (mSeries.isSingleDates()) {
            final int count = mSeries.nextDates(now, AlarmSeries.MAX_SINGLE_DATES).size();
            mBinding.seriesKind.setText(getResources().getQuantityString(R.plurals.series_single_events, count, count));
        } else {
            mBinding.seriesKind.setText(R.string.series_one_event);
        }
        mBinding.seriesKind.setVisibility(mSeries.isComplete() ? VISIBLE : GONE);
        mBinding.seriesSkipHint.setVisibility(mSeries.hasTime() ? VISIBLE : GONE);
        final String rule = mSeries.rrule();
        mBinding.seriesRrule.setText(rule);
        mBinding.seriesRrule.setVisibility(rule.isEmpty() ? GONE : VISIBLE);
    }

    private void updateBoard() {
        mBinding.seriesBoard.removeAllViews();
        final LayoutInflater inflater = LayoutInflater.from(this);
        for (AlarmSeries.Section section : mSeries.nextSections()) {
            final MaterialTextView title = new MaterialTextView(this);
            title.setText(AlarmSeries.sectionTitle(section));
            title.setTextColor(MaterialColors.getColor(title, androidx.appcompat.R.attr.colorPrimary));
            title.setTextSize(14);
            title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
            title.setPadding(0, Math.round(dp(16)), 0, Math.round(dp(4)));
            mBinding.seriesBoard.addView(title);

            final ChipGroup group = new ChipGroup(this);
            group.setChipSpacingHorizontal(Math.round(dp(6)));
            group.setChipSpacingVertical(0);
            for (AlarmSeries.Choice choice : mSeries.choices(this, section)) {
                addChip(inflater, group, choice.label(), false, () -> {
                    for (AlarmSeries.Word word : choice.words()) {
                        mSeries.add(word.type(), word.value());
                    }
                    update();
                });
            }
            switch (section) {
                case HOW -> addChip(inflater, group, getString(R.string.series_every_custom), true,
                    () -> pickNumber(R.string.series_pick_interval, 2, AlarmSeries.MAX_INTERVAL, 4,
                        n -> mSeries.add(AlarmSeries.HOW, n)));
                case TIME -> addChip(inflater, group, getString(R.string.series_other_time), true,
                    () -> pickTime(AlarmSeries.TIME));
                case ALARM_AT -> addChip(inflater, group, getString(R.string.series_other_time), true,
                    () -> pickTime(AlarmSeries.ALARM_AT));
                case DURATION -> addChip(inflater, group, getString(R.string.series_other_length), true,
                    this::pickLength);
                case END -> {
                    if (mSeries.how() != AlarmSeries.ON) {
                        addChip(inflater, group, getString(R.string.series_count_pick), true,
                            () -> pickNumber(R.string.series_pick_count, 1, AlarmSeries.MAX_COUNT, 30,
                                n -> mSeries.add(AlarmSeries.END, n)));
                        addChip(inflater, group, getString(R.string.series_until_pick), true, this::pickUntil);
                    }
                }
                default -> {
                }
            }
            mBinding.seriesBoard.addView(group);
        }
    }

    private void addChip(LayoutInflater inflater, ChipGroup group, String text, boolean picker, Runnable onClick) {
        final Chip chip = (Chip) inflater.inflate(R.layout.calendar_pause_chip, group, false);
        chip.setText(text);
        chip.setCheckable(false);
        if (picker) {
            chip.setChipIconResource(R.drawable.ic_edit);
            chip.setChipIconVisible(true);
            chip.setChipIconSize(dp(16));
        }
        chip.setOnClickListener(v -> onClick.run());
        group.addView(chip);
    }

    // Pickers

    /** Pickers still open after a rotation do what they did before. */
    private void listenToRestoredPickers() {
        final FragmentManager fragments = getSupportFragmentManager();
        for (int type : new int[]{AlarmSeries.TIME, AlarmSeries.ALARM_AT}) {
            if (fragments.findFragmentByTag(TAG_TIME + type) instanceof MaterialTimePicker picker) {
                listenToTime(picker, type);
            }
        }
        if (fragments.findFragmentByTag(TAG_LENGTH) instanceof MaterialTimePicker picker) {
            listenToLength(picker);
        }
        for (String tag : new String[]{TAG_UNTIL, TAG_START, TAG_SKIP}) {
            if (fragments.findFragmentByTag(tag) instanceof MaterialDatePicker<?> picker) {
                listenToDate(picker, tag);
            }
        }
    }

    /** Asks for a number, such as "every 4" or "after 12 times". */
    @VisibleForTesting
    AlertDialog pickNumber(int title, int min, int max, int value, java.util.function.IntConsumer onPicked) {
        final NumberPicker picker = new NumberPicker(this);
        picker.setMinValue(min);
        picker.setMaxValue(max);
        picker.setValue(Math.max(min, Math.min(max, value)));
        picker.setWrapSelectorWheel(false);
        return new MaterialAlertDialogBuilder(this)
            .setTitle(title)
            .setView(picker)
            .setPositiveButton(android.R.string.ok, (d, w) -> {
                picker.clearFocus();
                onPicked.accept(picker.getValue());
                update();
            })
            .setNegativeButton(android.R.string.cancel, null)
            .show();
    }

    private void pickTime(int type) {
        final MaterialTimePicker picker = new MaterialTimePicker.Builder()
            .setTimeFormat(DateFormat.is24HourFormat(this) ? TimeFormat.CLOCK_24H : TimeFormat.CLOCK_12H)
            .setHour(9)
            .setMinute(30)
            .build();
        listenToTime(picker, type);
        picker.show(getSupportFragmentManager(), TAG_TIME + type);
    }

    private void listenToTime(MaterialTimePicker picker, int type) {
        picker.addOnPositiveButtonClickListener(v -> {
            mSeries.add(type, picker.getHour() * 60 + picker.getMinute());
            update();
        });
    }

    /** Any length: hours and minutes, typed in. */
    @VisibleForTesting
    MaterialTimePicker pickLength() {
        final MaterialTimePicker picker = new MaterialTimePicker.Builder()
            .setTimeFormat(TimeFormat.CLOCK_24H)
            .setInputMode(MaterialTimePicker.INPUT_MODE_KEYBOARD)
            .setTitleText(R.string.series_section_duration)
            .setHour(1)
            .setMinute(0)
            .build();
        listenToLength(picker);
        picker.show(getSupportFragmentManager(), TAG_LENGTH);
        return picker;
    }

    private void listenToLength(MaterialTimePicker picker) {
        picker.addOnPositiveButtonClickListener(v -> onLengthPicked(picker.getHour(), picker.getMinute()));
    }

    @VisibleForTesting
    void onLengthPicked(int hours, int minutes) {
        final int length = hours * 60 + minutes;
        if (length > 0) {
            mSeries.add(AlarmSeries.DURATION, length);
            update();
        }
    }

    /** UTC midnight of today (local date), as the date picker counts days. */
    private static long todayUtc() {
        return AlarmSeries.toUtcDay(localMidnight(System.currentTimeMillis()));
    }

    private static long localMidnight(long millis) {
        final Calendar c = Calendar.getInstance();
        c.setTimeInMillis(millis);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /**
     * A date picker that opens on {@code selection} (UTC day), so OK can be tapped right away, and
     * starts today. What the picked day does follows from the tag, see {@link #onDayPicked}.
     */
    private MaterialDatePicker<Long> datePicker(int title, long selection, String tag) {
        return datePicker(title, selection, todayUtc(), 0, tag);
    }

    /** As above, with only the days from {@code first} to {@code last} (UTC days; 0 = no end). */
    private MaterialDatePicker<Long> datePicker(int title, long selection, long first, long last, String tag) {
        final List<CalendarConstraints.DateValidator> validators = new ArrayList<>();
        validators.add(DateValidatorPointForward.from(first));
        final CalendarConstraints.Builder constraints = new CalendarConstraints.Builder()
            .setStart(first)
            .setOpenAt(selection);
        if (last > 0) {
            validators.add(com.google.android.material.datepicker.DateValidatorPointBackward.before(
                last + 86_400_000L));
            constraints.setEnd(last);
        }
        constraints.setValidator(com.google.android.material.datepicker.CompositeDateValidator.allOf(validators));
        final MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
            .setTitleText(title)
            .setSelection(selection)
            .setCalendarConstraints(constraints.build())
            .build();
        listenToDate(picker, tag);
        picker.show(getSupportFragmentManager(), tag);
        return picker;
    }

    private void listenToDate(MaterialDatePicker<?> picker, String tag) {
        picker.addOnPositiveButtonClickListener(utc -> {
            if (utc instanceof Long day) {
                onDayPicked(tag, AlarmSeries.fromUtcDay(day));
                update();
            }
        });
    }

    /** @param day the picked day as local midnight */
    private void onDayPicked(String tag, long day) {
        switch (tag) {
            case TAG_UNTIL -> mSeries.addUntil(day);
            case TAG_START -> mSeries.setStart(day <= localMidnight(System.currentTimeMillis()) ? 0 : day);
            default -> skipDay(day);
        }
    }

    /** "Until a date...": opens a month from today. */
    @VisibleForTesting
    MaterialDatePicker<Long> pickUntil() {
        // The end cannot come before the start date.
        final long first = mSeries.start() > 0 ? Math.max(todayUtc(), AlarmSeries.toUtcDay(mSeries.start()))
            : todayUtc();
        final Calendar inAMonth = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        inAMonth.setTimeInMillis(first);
        inAMonth.add(Calendar.MONTH, 1);
        return datePicker(R.string.series_until_pick, inAMonth.getTimeInMillis(), first, 0, TAG_UNTIL);
    }

    @VisibleForTesting
    MaterialDatePicker<Long> pickStart() {
        final long start = mSeries.start() > 0 ? AlarmSeries.toUtcDay(mSeries.start()) : todayUtc();
        // The start cannot come after the end date.
        final long last = mSeries.hasUntil() ? Math.max(todayUtc(), AlarmSeries.toUtcDay(mSeries.until())) : 0;
        return datePicker(R.string.series_options, last > 0 ? Math.min(start, last) : start, todayUtc(), last,
            TAG_START);
    }

    @VisibleForTesting
    MaterialDatePicker<Long> pickSkip() {
        final List<Long> next = mSeries.nextDates(System.currentTimeMillis(), 1, false);
        final long first = next.isEmpty() ? todayUtc() : AlarmSeries.toUtcDay(localMidnight(next.get(0)));
        return datePicker(R.string.series_skip_date, first, TAG_SKIP);
    }

    /** Skips (or keeps again) the date on that day; says so when there is none. */
    @VisibleForTesting
    void skipDay(long localDay) {
        for (long begin : mSeries.nextDates(System.currentTimeMillis(), 2000, true)) {
            if (localMidnight(begin) == localDay) {
                mSeries.toggleSkip(begin);
                return;
            }
            if (begin > localDay + 86_400_000L) {
                break;
            }
        }
        CustomToast.show(this, getString(R.string.series_no_date_there));
    }

    private void updateOptions() {
        final long start = mSeries.start();
        mBinding.seriesStart.setText(start > 0
            ? getString(R.string.series_starts_on, DateFormat.getMediumDateFormat(this).format(start))
            : getString(R.string.series_start_today));
        final List<Long> skipped = mSeries.skipped();
        mBinding.seriesSkipped.setVisibility(skipped.isEmpty() ? GONE : VISIBLE);
        if (!skipped.isEmpty()) {
            final List<String> days = new ArrayList<>();
            for (long begin : skipped) {
                days.add(DateFormat.getMediumDateFormat(this).format(begin));
            }
            mBinding.seriesSkipped.setText(getString(R.string.label_with_list,
                getResources().getQuantityString(R.plurals.series_skipped_count, skipped.size(), skipped.size()),
                String.join(", ", days)));
        }
    }

    private void bindOffsets() {
        final LayoutInflater inflater = LayoutInflater.from(this);
        for (int minutes : OFFSETS) {
            final Chip chip = (Chip) inflater.inflate(R.layout.calendar_pause_chip, mBinding.seriesOffset, false);
            chip.setText(minutes == 0 ? getString(R.string.series_offset_none)
                : getString(R.string.series_offset_before, AlarmSeries.durationWord(getResources(), minutes)));
            chip.setCheckable(true);
            chip.setId(android.view.View.generateViewId());
            // Ids are new each time: the state is kept in mOffsetMinutes, not in the chips.
            chip.setSaveEnabled(false);
            mBinding.seriesOffset.addView(chip);
            chip.setChecked(minutes == mOffsetMinutes);
            chip.setOnCheckedChangeListener((c, checked) -> {
                if (checked) {
                    mOffsetMinutes = minutes;
                }
            });
        }
    }

    // Title and calendar

    private static String text(com.google.android.material.textfield.TextInputEditText input) {
        final CharSequence text = input.getText();
        return text == null ? "" : text.toString().trim();
    }

    private String title() {
        return text(mBinding.seriesTitleInput);
    }

    /** "Alarm:" of "Alarm: Team review", or "" without a colon. */
    private String prefix() {
        final String title = title();
        final int colon = title.indexOf(':');
        return colon > 0 && colon < title.length() - 1 ? title.substring(0, colon + 1) : "";
    }

    /** The title regex of the new profile: the exact title, or its prefix. */
    @VisibleForTesting
    String regex() {
        if (mBinding.seriesMatchPrefix.isChecked() && !prefix().isEmpty()) {
            final String exact = AlarmSeries.profileRegex(prefix());
            return exact.substring(0, exact.length() - 1);
        }
        return AlarmSeries.profileRegex(title());
    }

    private void updateTitle() {
        final String prefix = prefix();
        final boolean editing = isEditing();
        mBinding.seriesMatch.setVisibility(editing ? GONE : VISIBLE);
        mBinding.seriesOffsetTitle.setVisibility(editing ? GONE : VISIBLE);
        mBinding.seriesOffset.setVisibility(editing ? GONE : VISIBLE);
        mBinding.seriesMatchPrefix.setVisibility(prefix.isEmpty() ? GONE : VISIBLE);
        mBinding.seriesMatchPrefix.setText(getString(R.string.series_match_prefix, prefix));
        if (prefix.isEmpty() && !mBinding.seriesMatchExact.isChecked()) {
            mBinding.seriesMatchExact.setChecked(true);
        }
        updateOverlap();
        final String regex = regex();
        final boolean named = !title().isEmpty() && !title().equals(TITLE_PREFIX.trim());
        if (editing) {
            // A new title may no longer match the profile that rang for the series.
            final CalendarProfile ringing = ringingProfile();
            mBinding.seriesTitleLayout.setError(ringing == null && named && !mProfiles.isEmpty()
                ? getString(R.string.series_edit_no_profile) : null);
            mBinding.seriesTitleLayout.setHelperText(ringing == null ? null
                : getString(R.string.series_edit_rings_with, CalendarAlarmLog.displayName(ringing)));
        } else {
            mBinding.seriesTitleLayout.setError(null);
            mBinding.seriesTitleLayout.setHelperText(regex.isEmpty() ? null
                : getString(R.string.series_profile_matches, regex));
        }
        mBinding.seriesCalendar.setEnabled(!editing);
        mBinding.seriesCreate.setText(editing ? R.string.series_save : R.string.series_create);
        // Without the calendar permission a tap asks for it.
        mBinding.seriesCreate.setEnabled(named && (mCalendar != null || !DeviceCalendars.hasPermission(this))
            && mSeries.ringsAtAll(System.currentTimeMillis()));
    }

    /** The first profile of the series' calendar that rings for the title (in list order), or null. */
    @Nullable
    private CalendarProfile ringingProfile() {
        if (mCalendar == null) {
            return null;
        }
        for (CalendarProfile profile : mProfiles) {
            if (profile.enabled && profile.calendarId == mCalendar.id && profile.compileFilter().matches(title(),
                text(mBinding.seriesLocationInput), text(mBinding.seriesDescriptionInput))) {
                return profile;
            }
        }
        return null;
    }

    /**
     * A profile of the same calendar that already rings for the title takes the events first
     * (the new profile comes last), so the new one would never ring: say so, and offer to use it.
     */
    private void updateOverlap() {
        CalendarProfile winner = null;
        if (mCalendar != null && !title().isEmpty() && !isEditing()) {
            for (CalendarProfile profile : mProfiles) {
                // Only a switched-on profile takes events, as in the sync; with the place and
                // description typed, like ringingProfile().
                if (profile.enabled && profile.calendarId == mCalendar.id && profile.compileFilter().matches(title(),
                    text(mBinding.seriesLocationInput), text(mBinding.seriesDescriptionInput))) {
                    winner = profile;
                    break;
                }
            }
        }
        mOverlapWinner = winner;
        mBinding.seriesOverlap.setVisibility(winner == null ? GONE : VISIBLE);
        if (winner != null) {
            final String name = CalendarAlarmLog.displayName(winner);
            mBinding.seriesOverlapText.setText(getString(R.string.series_overlap, name, title()));
            mBinding.seriesUseExisting.setText(getString(R.string.series_use_existing, name));
        }
    }

    /** @param select the calendar to choose, or -1 for the one used last */
    private void loadCalendars(long select) {
        final Context appContext = getApplicationContext();
        final long last = select >= 0 ? select
            : DeskClockApplication.getDefaultSharedPreferences(this).getLong(KEY_LAST_CALENDAR, -1);
        AppExecutors.getDiskIO().execute(() -> {
            final List<DeviceCalendars.CalendarInfo> calendars = DeviceCalendars.getCalendars(appContext);
            final List<CalendarProfile> profiles = CalendarProfile.getProfiles(appContext.getContentResolver());
            AppExecutors.getMainThread().post(() -> {
                if (mBinding == null || isFinishing()) {
                    return;
                }
                mCalendars = calendars;
                mProfiles = profiles;
                // The default calendar of the settings, else the one used last, else the first
                // one that can be written to.
                mCalendar = null;
                for (DeviceCalendars.CalendarInfo info : calendars) {
                    if (info.canWrite && (mCalendar == null || info.id == last)) {
                        mCalendar = info;
                    }
                }
                final DeviceCalendars.CalendarInfo standard = DefaultCalendar.find(appContext, calendars);
                if (select < 0 && standard != null && standard.canWrite) {
                    mCalendar = standard;
                }
                bindCalendar();
            });
        });
    }

    private void bindCalendar() {
        if (mCalendar == null) {
            mBinding.seriesCalendar.setText(R.string.calendar_alarm_choose_calendar);
        } else {
            final String source = CalendarPicker.source(this, mCalendar.accountType);
            final String account = mCalendar.accountName.isEmpty() ? source : source + " · " + mCalendar.accountName;
            mBinding.seriesCalendar.setText(getString(R.string.two_lines, mCalendar.displayName, account));
            mBinding.seriesCalendar.setIconTint(android.content.res.ColorStateList.valueOf(
                mCalendar.color == 0 ? 0xFF9E9E9E : (mCalendar.color | 0xFF000000)));
        }
        updateTitle();
    }

    @VisibleForTesting
    AlertDialog chooseCalendar() {
        return CalendarPicker.show(this, mCalendars, mCalendar == null ? -1 : mCalendar.id, true, info -> {
            mCalendar = info;
            DeskClockApplication.getDefaultSharedPreferences(this).edit().putLong(KEY_LAST_CALENDAR, info.id).apply();
            bindCalendar();
        });
    }

    // Creating and saving

    private boolean canWrite() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_CALENDAR)
            == PackageManager.PERMISSION_GRANTED;
    }

    private void create() {
        if (!DeviceCalendars.hasPermission(this)) {
            mReadPermission.launch(Manifest.permission.READ_CALENDAR);
            return;
        }
        if (!canWrite()) {
            mWritePermission.launch(Manifest.permission.WRITE_CALENDAR);
            return;
        }
        if (mCalendar == null || !mSeries.isComplete()) {
            return;
        }
        mBinding.seriesCreate.setEnabled(false);
        mBinding.seriesUseExisting.setEnabled(false);
        final Context appContext = getApplicationContext();
        final String title = title();
        final DeviceCalendars.CalendarInfo calendar = mCalendar;
        final CalendarProfile existing = mUseExisting ? mOverlapWinner : null;
        final String regex = regex();
        final List<ContentValues> events = mSeries.eventValues(calendar.id, title,
            text(mBinding.seriesDescriptionInput), text(mBinding.seriesLocationInput), System.currentTimeMillis());
        final boolean editing = isEditing();
        final long eventId = mEditEventId;
        final long oldStart = mEditStart;
        final String oldRule = mEditRule;
        final boolean oldAllDay = mEditAllDay;
        final ProfileSettings settings = new ProfileSettings(mOffsetMinutes,
            mSeries.isAllDay() ? mSeries.alarmAtMinutes() : -1);
        AppExecutors.getDiskIO().execute(() -> {
            final long result;
            if (events.isEmpty()) {
                result = CalendarProfile.INVALID_ID;
            } else if (editing) {
                result = saveNow(appContext, eventId, oldStart, oldRule, oldAllDay, events,
                    System.currentTimeMillis()) ? eventId : CalendarProfile.INVALID_ID;
            } else {
                result = createNow(appContext, events, calendar, title, regex, existing, settings);
            }
            AppExecutors.getMainThread().post(() -> {
                if (result == CalendarProfile.INVALID_ID) {
                    CustomToast.showLong(this, getString(R.string.series_create_failed));
                    if (mBinding != null) {
                        mBinding.seriesCreate.setEnabled(true);
                        mBinding.seriesUseExisting.setEnabled(true);
                    }
                    return;
                }
                if (editing) {
                    CustomToast.show(this, getString(R.string.series_saved));
                } else {
                    CustomToast.show(this, getResources().getQuantityString(
                        R.plurals.series_created, events.size(), events.size()));
                    // A new profile opens in the editor; an existing one shows its upcoming alarms.
                    startActivity(existing == null
                        ? CalendarProfileEditActivity.createIntent(this, result)
                        : CalendarProfileEventsActivity.createIntent(this, result));
                }
                finish();
            });
        });
    }

    /** What the new profile gets from the board: offset and the alarm time of all-day events (-1: none). */
    record ProfileSettings(int offsetMinutes, int allDayMinutes) {
    }

    /**
     * Inserts the events and, without an existing profile, adds the matching profile; then syncs.
     *
     * @return the profile that rings for the events, or INVALID_ID if the events could not be added
     */
    @VisibleForTesting
    static long createNow(Context context, List<ContentValues> events, DeviceCalendars.CalendarInfo calendar,
                          String title, String regex, @Nullable CalendarProfile existing,
                          ProfileSettings settings) {
        final ContentResolver resolver = context.getContentResolver();
        int added = 0;
        for (ContentValues values : events) {
            try {
                if (resolver.insert(CalendarContract.Events.CONTENT_URI, values) != null) {
                    added++;
                }
            } catch (RuntimeException e) {
                LogUtils.e("AlarmSeries: could not add an event", e);
            }
        }
        if (added == 0) {
            return CalendarProfile.INVALID_ID;
        }
        final long profileId;
        if (existing != null) {
            profileId = existing.id;
        } else {
            final CalendarProfile profile = new CalendarProfile();
            profile.name = AlarmSeries.profileName(title);
            profile.calendarId = calendar.id;
            profile.calendarName = calendar.displayName;
            profile.accountName = calendar.accountName;
            profile.titleRegex = regex;
            if (settings.offsetMinutes() > 0) {
                profile.offsetEnabled = true;
                profile.offsetMinutes = settings.offsetMinutes();
            }
            if (settings.allDayMinutes() >= 0) {
                profile.allDayMinutes = settings.allDayMinutes();
            }
            profileId = profile.addProfile(resolver).id;
        }
        afterChange(context, calendar.id, profileId);
        return profileId;
    }

    private static void afterChange(Context context, long calendarId, long profileId) {
        DeviceCalendars.requestSync(context, calendarId);
        if (profileId != CalendarProfile.INVALID_ID) {
            CalendarAlarmSync.syncProfile(context, profileId);
        } else {
            CalendarAlarmSync.syncAll(context);
        }
        CalendarAlarmWorker.ensureScheduled(context);
    }

    /**
     * Saves a changed series. A series that already began keeps its past: the old event ends
     * yesterday and the changed series is added as a new event. A series that has not begun yet
     * is changed in place.
     *
     * @return true when saved; otherwise the calendar is as before
     */
    @VisibleForTesting
    static boolean saveNow(Context context, long eventId, long oldStart, String oldRule, boolean oldAllDay,
                           ContentValues changed, long now) {
        return saveNow(context, eventId, oldStart, oldRule, oldAllDay, java.util.List.of(changed), now);
    }

    /**
     * Saves the edited series. A series changed into single dates ("on the 7th, 9th and 12th,
     * once") becomes several events: the first replaces the series, the others are added.
     */
    static boolean saveNow(Context context, long eventId, long oldStart, String oldRule, boolean oldAllDay,
                           List<ContentValues> events, long now) {
        if (events.isEmpty()) {
            return false;
        }
        // Updating a repeating event into a single one must clear its rule and length.
        final ContentValues changed = new ContentValues(events.get(0));
        if (!changed.containsKey(CalendarContract.Events.RRULE)) {
            changed.putNull(CalendarContract.Events.RRULE);
        }
        if (changed.containsKey(CalendarContract.Events.DTEND) && !changed.containsKey(CalendarContract.Events.DURATION)) {
            changed.putNull(CalendarContract.Events.DURATION);
        }
        final ContentResolver resolver = context.getContentResolver();
        final android.net.Uri uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId);
        final long calendarId = changed.getAsLong(CalendarContract.Events.CALENDAR_ID);
        final List<android.net.Uri> added = new ArrayList<>();
        try {
            final long localStart = oldAllDay ? AlarmSeries.fromUtcDay(oldStart) : oldStart;
            final boolean inPlace = localStart >= (oldAllDay ? localMidnight(now) : now);
            // The new events first, the old series last: a failure never leaves the alarms without either.
            for (int i = inPlace ? 1 : 0; i < events.size(); i++) {
                final android.net.Uri event = resolver.insert(CalendarContract.Events.CONTENT_URI, events.get(i));
                if (event == null) {
                    removeAdded(resolver, added);
                    return false;
                }
                added.add(event);
            }
            final ContentValues old;
            if (inPlace) {
                old = changed;
            } else {
                // End the old series yesterday; DTSTART must be in the update (Android rebuilds
                // its occurrences only then, found 2026-11-29).
                old = new ContentValues();
                old.put(CalendarContract.Events.DTSTART, oldStart);
                old.put(CalendarContract.Events.RRULE, endedRule(oldRule, now, oldAllDay));
            }
            if (resolver.update(uri, old, null, null) <= 0) {
                removeAdded(resolver, added);
                return false;
            }
        } catch (RuntimeException e) {
            LogUtils.e("AlarmSeries: could not save the series", e);
            removeAdded(resolver, added);
            return false;
        }
        afterChange(context, calendarId, CalendarProfile.INVALID_ID);
        return true;
    }

    /** The old series could not be changed: the new events go again, so nothing rings twice. */
    private static void removeAdded(ContentResolver resolver, List<android.net.Uri> added) {
        for (android.net.Uri event : added) {
            try {
                resolver.delete(event, null, null);
            } catch (RuntimeException e) {
                LogUtils.e("AlarmSeries: could not remove an added event", e);
            }
        }
    }

    /** The old rule without its end, ending yesterday. */
    @VisibleForTesting
    static String endedRule(String rule, long now, boolean allDay) {
        final List<String> parts = new ArrayList<>();
        for (String part : rule.split(";")) {
            final String key = part.split("=")[0].trim().toUpperCase(Locale.ROOT);
            if (!key.equals("COUNT") && !key.equals("UNTIL") && !part.isEmpty()) {
                parts.add(part);
            }
        }
        // All-day series end yesterday; others just before now, so today's past dates stay.
        final Calendar yesterday = Calendar.getInstance();
        yesterday.setTimeInMillis(allDay ? localMidnight(now) - 1000L : now - 1000L);
        final String until;
        if (allDay) {
            until = String.format(Locale.ROOT, "%04d%02d%02d", yesterday.get(Calendar.YEAR),
                yesterday.get(Calendar.MONTH) + 1, yesterday.get(Calendar.DAY_OF_MONTH));
        } else {
            final java.text.SimpleDateFormat format = new java.text.SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.ROOT);
            format.setTimeZone(TimeZone.getTimeZone("UTC"));
            until = format.format(yesterday.getTime());
        }
        parts.add("UNTIL=" + until);
        // Never longer than before: a series that already ended keeps its end.
        for (String part : rule.split(";")) {
            if (part.trim().toUpperCase(Locale.ROOT).startsWith("UNTIL=")) {
                final long old = AlarmSeries.parseUntil(part.substring(part.indexOf('=') + 1).trim());
                if (old != 0 && old < AlarmSeries.parseUntil(until)) {
                    return rule;
                }
            }
        }
        return String.join(";", parts);
    }

    // Editing an existing series

    /** One repeating event that can be opened on the board. */
    record SeriesEvent(long id, long calendarId, String title, String rule, long start, String duration,
                       boolean allDay, String description, String location, String exdate, long lastDate) {

        /** Without a known end (as forever). */
        SeriesEvent(long id, long calendarId, String title, String rule, long start, String duration,
                    boolean allDay, String description, String location, String exdate) {
            this(id, calendarId, title, rule, start, duration, allDay, description, location, exdate, 0);
        }

        /** Whether it still has dates to come: the calendar's last date (0 = none) is not past. */
        boolean isCurrent(long now) {
            return lastDate == 0 || lastDate >= now;
        }
    }



    /** The repeating events of the calendars that can be written to, by title. */
    @VisibleForTesting
    static List<SeriesEvent> loadSeriesEvents(Context context, List<DeviceCalendars.CalendarInfo> calendars) {
        return loadSeriesEvents(context, calendars, System.currentTimeMillis());
    }

    /** Current series, and those that ended in the last days of the setting (30 by default). */
    @VisibleForTesting
    static List<SeriesEvent> loadSeriesEvents(Context context, List<DeviceCalendars.CalendarInfo> calendars,
                                              long now) {
        final List<Long> writable = new ArrayList<>();
        for (DeviceCalendars.CalendarInfo info : calendars) {
            if (info.canWrite) {
                writable.add(info.id);
            }
        }
        final List<SeriesEvent> events = new ArrayList<>();
        if (writable.isEmpty()) {
            return events;
        }
        // Settings > Calendars: how long finished series stay in the list.
        final long shownEnded = FinishedSeries.millis(context);
        final String[] projection = {
            CalendarContract.Events._ID, CalendarContract.Events.CALENDAR_ID, CalendarContract.Events.TITLE,
            CalendarContract.Events.RRULE, CalendarContract.Events.DTSTART, CalendarContract.Events.DURATION,
            CalendarContract.Events.ALL_DAY, CalendarContract.Events.DESCRIPTION,
            CalendarContract.Events.EVENT_LOCATION, CalendarContract.Events.EXDATE,
            CalendarContract.Events.LAST_DATE};
        final String selection = CalendarContract.Events.RRULE + " IS NOT NULL AND "
            + CalendarContract.Events.RRULE + " != '' AND " + CalendarContract.Events.DELETED + "=0";
        try (Cursor c = context.getContentResolver().query(CalendarContract.Events.CONTENT_URI, projection,
            selection, null, CalendarContract.Events.TITLE + " ASC")) {
            while (c != null && c.moveToNext()) {
                if (!writable.contains(c.getLong(1)) || c.isNull(3)) {
                    continue;
                }
                final SeriesEvent event = new SeriesEvent(c.getLong(0), c.getLong(1), c.getString(2) == null ? "" : c.getString(2),
                    c.getString(3), c.getLong(4), c.getString(5), c.getInt(6) == 1,
                    c.getString(7) == null ? "" : c.getString(7), c.getString(8) == null ? "" : c.getString(8),
                    c.getString(9), c.getColumnCount() > 10 && !c.isNull(10) ? c.getLong(10) : 0);
                if (event.isCurrent(now) || event.lastDate() >= now - shownEnded) {
                    events.add(event);
                }
            }
        } catch (RuntimeException e) {
            LogUtils.e("AlarmSeries: could not read repeating events", e);
        }
        return events;
    }

    private void chooseSeries() {
        final Context appContext = getApplicationContext();
        AppExecutors.getDiskIO().execute(() -> {
            final List<DeviceCalendars.CalendarInfo> calendars = DeviceCalendars.getCalendars(appContext);
            final List<SeriesEvent> events = loadSeriesEvents(appContext, calendars);
            AppExecutors.getMainThread().post(() -> {
                if (mBinding == null || isFinishing()) {
                    return;
                }
                if (events.isEmpty()) {
                    CustomToast.showLong(this, getString(R.string.series_no_series));
                    return;
                }
                // Grouped by calendar, in the style of the calendar picker.
                final ListAdapter adapter = seriesAdapter(this, events, calendars, System.currentTimeMillis());
                new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.series_choose_series)
                    .setAdapter(adapter, (d, which) -> {
                        final Object row = adapter.getItem(which);
                        if (row instanceof SeriesEvent event) {
                            openSeries(event);
                        }
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
            });
        });
    }

    /**
     * The series list: per calendar a header (name, source and account, as in the calendar
     * picker), then its series with the calendar's color and the rule in words. A series the
     * board cannot show is listed but cannot be tapped.
     */
    @VisibleForTesting
    static ListAdapter seriesAdapter(Context context, List<SeriesEvent> events,
                                     List<DeviceCalendars.CalendarInfo> calendars, long now) {
        final List<Object> rows = new ArrayList<>();
        final java.util.Map<Long, String> sentences = new java.util.HashMap<>();
        // Current series first, then the ones that ended lately.
        final List<SeriesEvent> sorted = new ArrayList<>(events);
        sorted.sort(java.util.Comparator.comparing((SeriesEvent e) -> !e.isCurrent(now)));
        for (DeviceCalendars.CalendarInfo info : calendars) {
            boolean header = false;
            for (SeriesEvent event : sorted) {
                if (event.calendarId() != info.id) {
                    continue;
                }
                if (!header) {
                    rows.add(info);
                    header = true;
                }
                rows.add(event);
                final AlarmSeries parsed = AlarmSeries.fromEvent(event.rule(), event.start(), event.duration(),
                    event.allDay(), event.exdate());
                if (parsed != null && event.isCurrent(now)) {
                    sentences.put(event.id(), parsed.sentence(context));
                }
            }
        }
        final LayoutInflater inflater = LayoutInflater.from(context);
        return new android.widget.BaseAdapter() {
            @Override
            public int getCount() {
                return rows.size();
            }

            @Override
            public Object getItem(int position) {
                return rows.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public int getViewTypeCount() {
                return 2;
            }

            @Override
            public int getItemViewType(int position) {
                return rows.get(position) instanceof SeriesEvent ? 1 : 0;
            }

            @Override
            public boolean areAllItemsEnabled() {
                return false;
            }

            @Override
            public boolean isEnabled(int position) {
                return rows.get(position) instanceof SeriesEvent event && sentences.containsKey(event.id());
            }

            @Override
            public android.view.View getView(int position, android.view.View convertView, android.view.ViewGroup parent) {
                final Object row = rows.get(position);
                if (row instanceof DeviceCalendars.CalendarInfo info) {
                    final android.view.View header = convertView != null ? convertView
                        : inflater.inflate(R.layout.calendar_picker_header, parent, false);
                    header.findViewById(R.id.picker_divider).setVisibility(position == 0 ? GONE : VISIBLE);
                    ((android.widget.TextView) header.findViewById(R.id.picker_source)).setText(info.displayName);
                    final String source = CalendarPicker.source(context, info.accountType);
                    ((android.widget.TextView) header.findViewById(R.id.picker_account)).setText(
                        info.accountName.isEmpty() || info.accountName.equals(info.displayName)
                            ? source : source + " · " + info.accountName);
                    header.findViewById(R.id.picker_account).setVisibility(VISIBLE);
                    return header;
                }
                final SeriesEvent event = (SeriesEvent) row;
                DeviceCalendars.CalendarInfo calendar = null;
                for (DeviceCalendars.CalendarInfo info : calendars) {
                    if (info.id == event.calendarId()) {
                        calendar = info;
                    }
                }
                final android.view.View item = convertView != null ? convertView
                    : inflater.inflate(R.layout.calendar_picker_item, parent, false);
                final android.graphics.drawable.GradientDrawable dot = new android.graphics.drawable.GradientDrawable();
                dot.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                final int color = calendar == null ? 0 : calendar.color;
                dot.setColor(color == 0 ? 0xFF9E9E9E : (color | 0xFF000000));
                item.findViewById(R.id.picker_color).setBackground(dot);
                ((android.widget.TextView) item.findViewById(R.id.picker_name)).setText(
                    event.title().isEmpty() ? context.getString(R.string.series_untitled) : event.title());
                final android.widget.TextView note = item.findViewById(R.id.picker_note);
                final String sentence = sentences.get(event.id());
                note.setText(sentence != null ? sentence : !event.isCurrent(now)
                    ? context.getString(R.string.series_ended_on, android.text.format.DateFormat
                        .getMediumDateFormat(context).format(event.allDay()
                            // All-day: the provider's last date is the UTC midnight after the last day.
                            ? AlarmSeries.fromUtcDay(event.lastDate() - 86_400_000L) : event.lastDate()))
                    : context.getString(R.string.series_cannot_edit_short));
                note.setVisibility(VISIBLE);
                item.findViewById(R.id.picker_check).setVisibility(GONE);
                item.setAlpha(sentence != null ? 1f : 0.5f);
                return item;
            }
        };
    }

    /** Puts an existing repeating event on the board, to change it. */
    @VisibleForTesting
    boolean openSeries(SeriesEvent event) {
        final AlarmSeries parsed = AlarmSeries.fromEvent(event.rule(), event.start(), event.duration(),
            event.allDay(), event.exdate());
        if (parsed == null) {
            CustomToast.showLong(this, getString(R.string.series_cannot_edit));
            return false;
        }
        final long now = System.currentTimeMillis();
        final long today = localMidnight(now);
        final long first = event.allDay() ? AlarmSeries.fromUtcDay(event.start()) : event.start();
        // Dates before this have passed (the same line as in saveNow): now, or for all-day
        // series the start of today, as today's all-day date still counts.
        final long boundary = event.allDay() ? today : now;
        parsed.setAnchor(first);
        long start = 0;
        if (first >= boundary) {
            // Not begun yet: it keeps its start date.
            start = localMidnight(first);
        } else if (parsed.count() > 0) {
            // Begun: the changed series goes on with the times that are left.
            final int left = parsed.count() - parsed.countBetween(first, boundary);
            if (left <= 0) {
                CustomToast.showLong(this, getString(R.string.series_already_ended));
                return false;
            }
            parsed.setCount(left);
        } else if (parsed.hasUntil() && parsed.until() < today) {
            CustomToast.showLong(this, getString(R.string.series_already_ended));
            return false;
        }
        mSeries.restore(parsed.toArray(), parsed.until(), start, parsed.skippedArray());
        mSeries.setAnchor(first);
        mEditCalendarId = event.calendarId();
        mEditEventId = event.id();
        mEditStart = event.start();
        mEditRule = event.rule();
        mEditAllDay = event.allDay();
        mBinding.seriesTitleInput.setText(event.title());
        mBinding.seriesDescriptionInput.setText(event.description());
        mBinding.seriesLocationInput.setText(event.location());
        loadCalendars(event.calendarId());
        update();
        return true;
    }
}
