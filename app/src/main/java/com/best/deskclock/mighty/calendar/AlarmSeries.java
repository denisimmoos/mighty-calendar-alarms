// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.ContentValues;
import android.content.Context;
import android.content.res.Resources;
import android.provider.CalendarContract;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.best.deskclock.R;

import java.text.DateFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.TreeSet;

/**
 * An alarm series built on the word board: the words the user tapped, in order.
 * <p>
 * The words make a sentence like "Every last Wednesday of the month at 09:00 for 1 h, forever",
 * "Every 2nd month on the 27th" or "Every year on the 27th of March". From them come the words that
 * may follow, the next dates and the calendar rule (RRULE). Undo removes the last word, so the series
 * is always rebuilt from the words. A start date and dates to skip are kept beside the words.
 */
public final class AlarmSeries {

    // Word types.
    /** How often: every N (1 to 99) of the unit, or {@link #ON} set dates. */
    public static final int HOW = 1;
    /** What: {@link #DAY}, {@link #WORKDAY}, {@link #WEEK}, {@link #MONTH}, {@link #YEAR} or a weekday. */
    public static final int UNIT = 2;
    /** Which one in the month: 1 to 4, or -1 (last) and -2 (second to last). Several may follow. */
    public static final int ORDINAL = 3;
    /** A day of the month, 1 to 31, or -1 (last day) and -2 (second to last). */
    public static final int MONTH_DAY = 5;
    /** A month: {@link Calendar#JANUARY}... */
    public static final int MONTH_NAME = 6;
    /** Minutes after midnight, or {@link #ALL_DAY}. */
    public static final int TIME = 7;
    /** Minutes. */
    public static final int DURATION = 8;
    /** {@link #FOREVER}, {@link #ONCE}, {@link #YEARLY}, a count (1 to 999) or {@link #UNTIL}. */
    public static final int END = 9;
    /** For all-day events: when the alarm rings, minutes after midnight. */
    public static final int ALARM_AT = 10;

    /** {@link #HOW}: set dates. */
    public static final int ON = 0;

    public static final int DAY = 100;
    public static final int WORKDAY = 101;
    public static final int MONTH = 102;
    public static final int WEEK = 103;
    public static final int YEAR = 104;

    public static final int LAST = -1;
    public static final int SECOND_LAST = -2;

    public static final int ALL_DAY = -1;

    public static final int FOREVER = 0;
    public static final int ONCE = -1;
    public static final int YEARLY = -2;
    public static final int UNTIL = -3;

    public static final int MAX_INTERVAL = 99;
    public static final int MAX_COUNT = 999;

    /** The sections of the board. */
    public enum Section {
        HOW, UNIT, ORDINAL, MORE_ORDINALS, ORDINAL_UNIT, DAY_NUMBERS, WEEK_DAYS, MORE_WEEKDAYS, MONTH_DAYS,
        MORE_MONTH_DAYS, MONTH_NAME, TIME, ALARM_AT, DURATION, END
    }

    /** One tapped word. */
    public record Word(int type, int value) {
    }

    /** One chip on the board: the words it adds and its label. */
    public record Choice(List<Word> words, String label) {
        Choice(Word word, String label) {
            this(List.of(word), label);
        }
    }

    private final List<Word> mWords = new ArrayList<>();
    /** The last day of {@link #UNTIL}, local midnight; 0 when not set. */
    private long mUntil;
    /** The first day of the series, local midnight; 0 for today. */
    private long mStart;
    /**
     * Begin of the first date of a series read from the calendar (local time), or 0. The
     * interval counts from it, so "every 2nd week" stays on the same weeks after a change.
     */
    private long mAnchor;
    /** Begins of occurrences that are skipped. */
    private final TreeSet<Long> mSkipped = new TreeSet<>();

    // Words

    public List<Word> words() {
        return Collections.unmodifiableList(mWords);
    }

    public void add(int type, int value) {
        mWords.add(new Word(type, value));
    }

    public void addUntil(long localDay) {
        mUntil = localDay;
        add(END, UNTIL);
    }

    public void undo() {
        if (!mWords.isEmpty()) {
            mWords.remove(mWords.size() - 1);
        }
    }

    public void clear() {
        mWords.clear();
        mUntil = 0;
        mStart = 0;
        mAnchor = 0;
        mSkipped.clear();
    }

    public boolean isEmpty() {
        return mWords.isEmpty();
    }

    public long until() {
        return mUntil;
    }

    public long anchor() {
        return mAnchor;
    }

    /** @param begin the first date of the series in the calendar, local time; 0 for none */
    public void setAnchor(long begin) {
        mAnchor = begin;
    }

    /** The number of times, or 0 when the series does not end after a number of times. */
    public int count() {
        final int end = first(END, FOREVER);
        return end > 0 ? end : 0;
    }

    /** Replaces the end word with another number of times. */
    public void setCount(int count) {
        for (int i = 0; i < mWords.size(); i++) {
            if (mWords.get(i).type() == END) {
                mWords.set(i, new Word(END, count));
            }
        }
    }

    /** How many dates of the series (skipped ones too) begin from {@code from} up to before {@code before}. */
    public int countBetween(long from, long before) {
        if (!hasPattern()) {
            return 0;
        }
        // Day by day, without the look-ahead limit of nextDates: a series may run for decades.
        final int minutes = timeMinutes();
        final int interval = how() == ON ? 1 : interval();
        final Calendar c = Calendar.getInstance();
        c.setTimeInMillis(from);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        long firstPeriod = Long.MIN_VALUE;
        if (mAnchor != 0) {
            final Calendar anchor = Calendar.getInstance();
            anchor.setTimeInMillis(mAnchor);
            firstPeriod = period(anchor);
        }
        int n = 0;
        while (n <= MAX_COUNT) {
            c.set(Calendar.HOUR_OF_DAY, minutes / 60);
            c.set(Calendar.MINUTE, minutes % 60);
            final long begin = c.getTimeInMillis();
            if (begin >= before) {
                break;
            }
            // Dates are whole minutes: a start with seconds still counts its own minute.
            if (begin >= from - Math.floorMod(from, 60_000L) && matchesDay(c)) {
                final long period = period(c);
                if (firstPeriod == Long.MIN_VALUE) {
                    firstPeriod = period;
                }
                if ((period - firstPeriod) % interval == 0) {
                    n++;
                }
            }
            c.add(Calendar.DAY_OF_YEAR, 1);
        }
        return n;
    }

    /** Drops skipped dates the series no longer has, after its words or start changed. */
    public void pruneSkipped(long now) {
        if (mSkipped.isEmpty() || !isComplete()) {
            return;
        }
        final java.util.Set<Long> dates = new java.util.HashSet<>(
            nextDates(now, 5000, true));
        mSkipped.removeIf(begin -> !dates.contains(begin));
    }

    /** Whether the series ends on a date. */
    public boolean hasUntil() {
        return first(END, FOREVER) == UNTIL;
    }

    public long start() {
        return mStart;
    }

    /** @param localDay local midnight of the first day, or 0 for today */
    public void setStart(long localDay) {
        mStart = localDay;
    }

    public List<Long> skipped() {
        return new ArrayList<>(mSkipped);
    }

    /** Skips the occurrence that begins at {@code begin}, or takes it back. */
    public void toggleSkip(long begin) {
        if (!mSkipped.remove(begin)) {
            mSkipped.add(begin);
        }
    }

    public boolean isSkipped(long begin) {
        return mSkipped.contains(begin);
    }

    /** The words as numbers (type, value, type, value...), to keep them on rotation. */
    public int[] toArray() {
        final int[] array = new int[mWords.size() * 2];
        for (int i = 0; i < mWords.size(); i++) {
            array[2 * i] = mWords.get(i).type;
            array[2 * i + 1] = mWords.get(i).value;
        }
        return array;
    }

    public long[] skippedArray() {
        final long[] array = new long[mSkipped.size()];
        int i = 0;
        for (long begin : mSkipped) {
            array[i++] = begin;
        }
        return array;
    }

    public void restore(int[] words, long until, long start, long[] skipped) {
        mWords.clear();
        for (int i = 0; i + 1 < words.length; i += 2) {
            add(words[i], words[i + 1]);
        }
        mUntil = until;
        mStart = start;
        mSkipped.clear();
        if (skipped != null) {
            for (long begin : skipped) {
                mSkipped.add(begin);
            }
        }
    }

    // Reading the words

    private int first(int type, int fallback) {
        for (Word w : mWords) {
            if (w.type == type) {
                return w.value;
            }
        }
        return fallback;
    }

    private boolean has(int type) {
        return first(type, Integer.MIN_VALUE) != Integer.MIN_VALUE;
    }

    private List<Integer> all(int type) {
        final List<Integer> values = new ArrayList<>();
        for (Word w : mWords) {
            if (w.type == type) {
                values.add(w.value);
            }
        }
        return values;
    }

    private boolean hasUnit(int unit) {
        return all(UNIT).contains(unit);
    }

    private Word last() {
        return mWords.isEmpty() ? null : mWords.get(mWords.size() - 1);
    }

    /** @return the interval (every N), or {@link #ON}; -1 before the first word */
    public int how() {
        return first(HOW, -1);
    }

    private int interval() {
        return Math.max(1, how());
    }

    static boolean isWeekday(int unit) {
        return unit >= Calendar.SUNDAY && unit <= Calendar.SATURDAY;
    }

    /** The weekdays that repeat (not the day the ordinals count), Monday first. */
    private List<Integer> weekdays() {
        final List<Integer> days = new ArrayList<>();
        if (has(ORDINAL)) {
            return days;
        }
        for (int unit : all(UNIT)) {
            if (isWeekday(unit) && !days.contains(unit)) {
                days.add(unit);
            }
        }
        days.sort((a, b) -> Integer.compare(mondayFirst(a), mondayFirst(b)));
        return days;
    }

    private static int mondayFirst(int day) {
        return (day + 5) % 7;
    }

    /** Positive days in order, then the second to last and the last day. */
    private static List<Integer> sortDays(List<Integer> values) {
        final List<Integer> days = new ArrayList<>(new TreeSet<>(values));
        final List<Integer> negative = new ArrayList<>();
        for (int day : days) {
            if (day < 0) {
                negative.add(day);
            }
        }
        days.removeAll(negative);
        // -2 before -1.
        Collections.sort(negative);
        days.addAll(negative);
        return days;
    }

    private List<Integer> monthDays() {
        return sortDays(all(MONTH_DAY));
    }

    private List<Integer> ordinals() {
        return sortDays(all(ORDINAL));
    }

    /** What the ordinals count: a weekday, {@link #DAY} or {@link #WORKDAY}; 0 when not chosen. */
    private int ordinalUnit() {
        int target = 0;
        boolean afterOrdinal = false;
        for (Word w : mWords) {
            if (w.type == ORDINAL) {
                afterOrdinal = true;
            } else if (w.type == UNIT && afterOrdinal) {
                target = w.value;
            }
        }
        return target;
    }

    /** The repeat unit: {@link #DAY}, {@link #WEEK}, {@link #MONTH} or {@link #YEAR}; 0 when not known yet. */
    private int frequency() {
        final int how = how();
        if (how == ON) {
            return first(END, FOREVER) == YEARLY ? YEAR : 0;
        }
        if (hasUnit(YEAR)) {
            return YEAR;
        }
        if (hasUnit(MONTH) || has(ORDINAL)) {
            return MONTH;
        }
        if (hasUnit(WEEK) || !weekdays().isEmpty() || hasUnit(WORKDAY)) {
            return WEEK;
        }
        if (hasUnit(DAY)) {
            return DAY;
        }
        return 0;
    }

    /** @return true once the pattern of days is known, so dates can be shown */
    public boolean hasPattern() {
        final int how = how();
        if (how < 0) {
            return false;
        }
        if (how == ON || hasUnit(YEAR)) {
            return has(MONTH_NAME) && has(MONTH_DAY);
        }
        if (has(ORDINAL)) {
            return ordinalUnit() != 0;
        }
        if (hasUnit(MONTH)) {
            return has(MONTH_DAY);
        }
        if (hasUnit(WEEK)) {
            return !weekdays().isEmpty();
        }
        return frequency() != 0;
    }

    public boolean isComplete() {
        return has(END) && hasPattern();
    }

    public boolean hasTime() {
        return has(TIME);
    }

    public boolean isAllDay() {
        return first(TIME, 0) == ALL_DAY;
    }

    /** The start time; for all-day events midnight. */
    public int timeMinutes() {
        final int time = first(TIME, 9 * 60);
        return time == ALL_DAY ? 0 : time;
    }

    /** When the alarm of an all-day event rings, or -1. */
    public int alarmAtMinutes() {
        return first(ALARM_AT, -1);
    }

    public boolean hasDuration() {
        return has(DURATION);
    }

    public int durationMinutes() {
        return first(DURATION, 60);
    }

    /** @return true for "On the 7th, 9th and 12th of October, once": one event per date, no rule */
    public boolean isSingleDates() {
        return how() == ON && first(END, FOREVER) == ONCE;
    }

    // The board

    /** The sections the board shows now, in order. */
    @NonNull
    public List<Section> nextSections() {
        final List<Section> sections = new ArrayList<>();
        final Word last = last();
        if (last == null) {
            sections.add(Section.HOW);
            return sections;
        }
        if (has(END)) {
            return sections;
        }
        switch (last.type) {
            case HOW -> {
                if (last.value == ON) {
                    sections.add(Section.MONTH_DAYS);
                } else {
                    sections.add(Section.UNIT);
                    if (last.value == 1) {
                        // Shortcuts: "Every 27th" (of the month), "Every last Wednesday".
                        sections.add(Section.DAY_NUMBERS);
                        sections.add(Section.ORDINAL);
                    }
                }
            }
            case ORDINAL -> {
                sections.add(Section.MORE_ORDINALS);
                sections.add(Section.ORDINAL_UNIT);
            }
            case UNIT -> {
                if (has(ORDINAL)) {
                    sections.add(Section.TIME);
                } else if (last.value == MONTH) {
                    sections.add(Section.MONTH_DAYS);
                    sections.add(Section.ORDINAL);
                } else if (last.value == YEAR) {
                    sections.add(Section.MONTH_DAYS);
                } else if (last.value == WEEK) {
                    sections.add(Section.WEEK_DAYS);
                } else if (isWeekday(last.value)) {
                    if (weekdays().size() < 7) {
                        sections.add(Section.MORE_WEEKDAYS);
                    }
                    sections.add(Section.TIME);
                } else {
                    sections.add(Section.TIME);
                }
            }
            case MONTH_DAY -> {
                sections.add(Section.MORE_MONTH_DAYS);
                sections.add(how() == ON || hasUnit(YEAR) ? Section.MONTH_NAME : Section.TIME);
            }
            case MONTH_NAME -> sections.add(Section.TIME);
            case TIME -> sections.add(last.value == ALL_DAY ? Section.ALARM_AT : Section.DURATION);
            case ALARM_AT, DURATION -> sections.add(Section.END);
            default -> {
            }
        }
        return sections;
    }

    /** The chips of a section. The screen adds the chips that open a picker. */
    @NonNull
    public List<Choice> choices(Context context, Section section) {
        final Resources res = context.getResources();
        final List<Choice> choices = new ArrayList<>();
        final String[] weekdayNames = DateFormatSymbols.getInstance(locale(context)).getWeekdays();
        switch (section) {
            case HOW -> {
                for (int n = 1; n <= 3; n++) {
                    choices.add(new Choice(new Word(HOW, n), everyChip(res, n)));
                }
                choices.add(new Choice(new Word(HOW, ON), res.getString(R.string.series_on_dates)));
            }
            case UNIT -> {
                choices.add(new Choice(new Word(UNIT, DAY), res.getString(R.string.series_day)));
                if (how() == 1) {
                    choices.add(new Choice(new Word(UNIT, WORKDAY), res.getString(R.string.series_workday_chip)));
                }
                addWeekdays(choices, weekdayNames, List.of());
                choices.add(new Choice(new Word(UNIT, WEEK), res.getString(R.string.series_week)));
                choices.add(new Choice(new Word(UNIT, MONTH), res.getString(R.string.series_month)));
                choices.add(new Choice(new Word(UNIT, YEAR), res.getString(R.string.series_year)));
            }
            case DAY_NUMBERS -> {
                for (int day = 1; day <= 31; day++) {
                    choices.add(new Choice(List.of(new Word(UNIT, MONTH), new Word(MONTH_DAY, day)),
                        dayNumber(context, day)));
                }
                for (int day : new int[]{SECOND_LAST, LAST}) {
                    choices.add(new Choice(List.of(new Word(UNIT, MONTH), new Word(MONTH_DAY, day)),
                        lastDayWord(res, day)));
                }
            }
            case ORDINAL, MORE_ORDINALS -> {
                final List<Integer> chosen = all(ORDINAL);
                for (int ordinal : new int[]{1, 2, 3, 4, SECOND_LAST, LAST}) {
                    if (!chosen.contains(ordinal)) {
                        choices.add(new Choice(new Word(ORDINAL, ordinal), ordinalWord(res, ordinal)));
                    }
                }
            }
            case ORDINAL_UNIT -> {
                addWeekdays(choices, weekdayNames, List.of());
                choices.add(new Choice(new Word(UNIT, DAY), res.getString(R.string.series_day)));
                choices.add(new Choice(new Word(UNIT, WORKDAY), res.getString(R.string.series_workday_chip)));
            }
            case WEEK_DAYS, MORE_WEEKDAYS -> addWeekdays(choices, weekdayNames, weekdays());
            case MONTH_DAYS, MORE_MONTH_DAYS -> {
                final List<Integer> chosen = all(MONTH_DAY);
                for (int day = 1; day <= 31; day++) {
                    if (!chosen.contains(day)) {
                        choices.add(new Choice(new Word(MONTH_DAY, day), String.valueOf(day)));
                    }
                }
                if (how() != ON && !hasUnit(YEAR)) {
                    for (int day : new int[]{SECOND_LAST, LAST}) {
                        if (!chosen.contains(day)) {
                            choices.add(new Choice(new Word(MONTH_DAY, day), lastDayWord(res, day)));
                        }
                    }
                }
            }
            case MONTH_NAME -> {
                final String[] months = DateFormatSymbols.getInstance(locale(context)).getMonths();
                for (int month = Calendar.JANUARY; month <= Calendar.DECEMBER; month++) {
                    if (monthHolds(month, all(MONTH_DAY))) {
                        choices.add(new Choice(new Word(MONTH_NAME, month), months[month]));
                    }
                }
            }
            case TIME, ALARM_AT -> {
                final int type = section == Section.TIME ? TIME : ALARM_AT;
                for (int hour : new int[]{6, 7, 8, 9, 10, 12, 14, 18}) {
                    choices.add(new Choice(new Word(type, hour * 60), formatTime(context, hour * 60)));
                }
                if (section == Section.TIME) {
                    choices.add(new Choice(new Word(TIME, ALL_DAY), res.getString(R.string.series_all_day)));
                }
            }
            case DURATION -> {
                for (int minutes : new int[]{15, 30, 60, 120, 180}) {
                    choices.add(new Choice(new Word(DURATION, minutes), durationWord(res, minutes)));
                }
            }
            case END -> {
                if (how() == ON) {
                    choices.add(new Choice(new Word(END, ONCE), res.getString(R.string.series_once)));
                    choices.add(new Choice(new Word(END, YEARLY), res.getString(R.string.series_yearly)));
                } else {
                    choices.add(new Choice(new Word(END, FOREVER), res.getString(R.string.series_forever)));
                    for (int count : new int[]{5, 10, 20}) {
                        choices.add(new Choice(new Word(END, count),
                            res.getQuantityString(R.plurals.series_times, count, count)));
                    }
                }
            }
            default -> {
            }
        }
        return choices;
    }

    /** The most days a month has, in a leap year. */
    static int daysIn(int month) {
        return switch (month) {
            case Calendar.FEBRUARY -> 29;
            case Calendar.APRIL, Calendar.JUNE, Calendar.SEPTEMBER, Calendar.NOVEMBER -> 30;
            default -> 31;
        };
    }

    /** Whether the month has at least one of the days (31 April does not exist). */
    static boolean monthHolds(int month, List<Integer> days) {
        for (int day : days) {
            if (day <= daysIn(month)) {
                return true;
            }
        }
        return days.isEmpty();
    }

    private static void addWeekdays(List<Choice> choices, String[] names, List<Integer> skip) {
        for (int i = 0; i < 7; i++) {
            final int day = (Calendar.MONDAY + i - 1) % 7 + 1;
            if (!skip.contains(day)) {
                choices.add(new Choice(new Word(UNIT, day), names[day]));
            }
        }
    }

    /** The heading of a section. */
    public static int sectionTitle(Section section) {
        return switch (section) {
            case HOW -> R.string.series_section_how;
            case UNIT -> R.string.series_section_unit;
            case DAY_NUMBERS -> R.string.series_section_day_numbers;
            case ORDINAL -> R.string.series_section_ordinal;
            case MORE_ORDINALS -> R.string.series_section_more_ordinals;
            case ORDINAL_UNIT -> R.string.series_section_ordinal_unit;
            case WEEK_DAYS -> R.string.series_section_week_days;
            case MORE_WEEKDAYS, MORE_MONTH_DAYS -> R.string.series_section_more_days;
            case MONTH_DAYS -> R.string.series_section_month_days;
            case MONTH_NAME -> R.string.series_section_month;
            case TIME -> R.string.series_section_time;
            case ALARM_AT -> R.string.series_section_alarm_at;
            case DURATION -> R.string.series_section_duration;
            case END -> R.string.series_section_end;
        };
    }

    // The sentence

    private static Locale locale(Context context) {
        return context.getResources().getConfiguration().getLocales().get(0);
    }

    /** "2nd" in English, "2." in German. */
    static String nth(Context context, int n) {
        if (!"en".equals(locale(context).getLanguage())) {
            return n + ".";
        }
        final int mod100 = n % 100;
        final String suffix = mod100 >= 11 && mod100 <= 13 ? "th"
            : switch (n % 10) {
                case 1 -> "st";
                case 2 -> "nd";
                case 3 -> "rd";
                default -> "th";
            };
        return n + suffix;
    }

    static String dayNumber(Context context, int day) {
        return nth(context, day);
    }

    private static String everyChip(Resources res, int n) {
        return switch (n) {
            case 1 -> res.getString(R.string.series_every);
            case 2 -> res.getString(R.string.series_every_2);
            default -> res.getString(R.string.series_every_3);
        };
    }

    private static String ordinalWord(Resources res, int ordinal) {
        final String[] words = res.getStringArray(R.array.series_ordinals);
        return switch (ordinal) {
            case LAST -> words[5];
            case SECOND_LAST -> words[4];
            default -> words[ordinal - 1];
        };
    }

    private static String lastDayWord(Resources res, int day) {
        return res.getString(day == LAST ? R.string.series_last_day : R.string.series_second_last_day);
    }

    static String durationWord(Resources res, int minutes) {
        if (minutes < 60) {
            return res.getString(R.string.series_minutes, minutes);
        }
        if (minutes % 60 == 0) {
            return res.getString(R.string.series_hours, minutes / 60);
        }
        return res.getString(R.string.series_hours_minutes, minutes / 60, minutes % 60);
    }

    static String formatTime(Context context, int minutes) {
        final Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, minutes / 60);
        c.set(Calendar.MINUTE, minutes % 60);
        return android.text.format.DateFormat.getTimeFormat(context).format(c.getTime());
    }

    /** "Monday, Wednesday and Friday". */
    private static String joinList(Resources res, List<String> items) {
        if (items.isEmpty()) {
            return "";
        }
        if (items.size() == 1) {
            return items.get(0);
        }
        final String head = String.join(", ", items.subList(0, items.size() - 1));
        return res.getString(R.string.series_and, head, items.get(items.size() - 1));
    }

    /** German "Jeden", "Jede" or "Jedes" for the unit (with the interval); English "Every". */
    private String everyWord(Context context) {
        final Resources res = context.getResources();
        final int n = how();
        final int form = hasUnit(YEAR) ? 2 : hasUnit(WEEK) ? 1 : 0;
        final String every = res.getStringArray(R.array.series_every_forms)[form];
        return n <= 1 ? every : res.getString(R.string.series_every_nth, every, nth(context, n));
    }

    private String dayList(Context context, List<Integer> days) {
        final Resources res = context.getResources();
        final List<String> texts = new ArrayList<>();
        for (int day : days) {
            texts.add(day < 0 ? res.getString(day == LAST ? R.string.series_last_day_in_sentence
                : R.string.series_second_last_day_in_sentence) : dayNumber(context, day));
        }
        return joinList(res, texts);
    }

    private static List<String> names(String[] weekdayNames, List<Integer> days) {
        final List<String> names = new ArrayList<>();
        for (int day : days) {
            names.add(weekdayNames[day]);
        }
        return names;
    }

    /** The sentence of the words so far, with "…" while it is not complete. */
    @NonNull
    public String sentence(Context context) {
        final Resources res = context.getResources();
        final Locale locale = locale(context);
        final String[] weekdayNames = DateFormatSymbols.getInstance(locale).getWeekdays();
        final String[] months = DateFormatSymbols.getInstance(locale).getMonths();
        final int how = how();
        if (how < 0) {
            return "";
        }
        final List<String> parts = new ArrayList<>();
        final List<Integer> monthDays = monthDays();
        final List<Integer> weekdays = weekdays();
        if (how == ON) {
            parts.add(res.getString(R.string.series_on));
            if (!monthDays.isEmpty()) {
                parts.add(dayList(context, monthDays));
            }
            if (has(MONTH_NAME)) {
                parts.add(res.getString(R.string.series_of_month_name, months[first(MONTH_NAME, 0)]));
            }
        } else if (has(ORDINAL)) {
            final List<String> ordinalTexts = new ArrayList<>();
            for (int ordinal : ordinals()) {
                ordinalTexts.add(ordinalWord(res, ordinal).toLowerCase(locale));
            }
            final int target = ordinalUnit();
            final String targetText = target == 0 ? "" : isWeekday(target) ? weekdayNames[target]
                : res.getString(target == DAY ? R.string.series_day : R.string.series_workday);
            parts.add(everyWord(context));
            if (hasUnit(MONTH)) {
                // "Every 2nd month on the first and third Tuesday"
                parts.add(res.getString(R.string.series_month));
                parts.add(res.getString(R.string.series_on_the_ordinal,
                    (joinList(res, ordinalTexts) + " " + targetText).trim()));
            } else {
                // "Every last Wednesday of the month"
                parts.add(joinList(res, ordinalTexts));
                if (!targetText.isEmpty()) {
                    parts.add(targetText);
                    parts.add(res.getString(R.string.series_of_the_month));
                }
            }
        } else {
            parts.add(everyWord(context));
            if (hasUnit(YEAR)) {
                parts.add(res.getString(R.string.series_year));
                if (!monthDays.isEmpty()) {
                    parts.add(res.getString(R.string.series_on_month_days, dayList(context, monthDays)));
                }
                if (has(MONTH_NAME)) {
                    parts.add(res.getString(R.string.series_of_month_name, months[first(MONTH_NAME, 0)]));
                }
            } else if (hasUnit(MONTH)) {
                parts.add(res.getString(R.string.series_month));
                if (!monthDays.isEmpty()) {
                    parts.add(res.getString(R.string.series_on_month_days, dayList(context, monthDays)));
                }
            } else if (hasUnit(WEEK)) {
                parts.add(res.getString(R.string.series_week));
                if (!weekdays.isEmpty()) {
                    parts.add(res.getString(R.string.series_on_weekdays,
                        joinList(res, names(weekdayNames, weekdays))));
                }
            } else if (!weekdays.isEmpty()) {
                parts.add(joinList(res, names(weekdayNames, weekdays)));
            } else if (hasUnit(WORKDAY)) {
                parts.add(res.getString(R.string.series_workday));
            } else if (hasUnit(DAY)) {
                parts.add(res.getString(R.string.series_day));
            }
        }
        if (has(TIME)) {
            parts.add(isAllDay() ? res.getString(R.string.series_all_day_in_sentence)
                : res.getString(R.string.series_at_time, formatTime(context, timeMinutes())));
        }
        if (has(ALARM_AT)) {
            parts.add(res.getString(R.string.series_alarm_at, formatTime(context, alarmAtMinutes())));
        }
        if (has(DURATION)) {
            parts.add(res.getString(R.string.series_for_duration, durationWord(res, durationMinutes())));
        }
        String text = String.join(" ", parts);
        if (has(END)) {
            text = res.getString(R.string.series_with_end, text, endWord(context).toLowerCase(locale));
        } else {
            text += " …";
        }
        return text;
    }

    private String endWord(Context context) {
        final Resources res = context.getResources();
        final int end = first(END, FOREVER);
        if (end == UNTIL) {
            return res.getString(R.string.series_until_date,
                android.text.format.DateFormat.getMediumDateFormat(context).format(mUntil));
        }
        if (end == ONCE) {
            return res.getString(R.string.series_once);
        }
        if (end == YEARLY) {
            return res.getString(R.string.series_yearly);
        }
        if (end == FOREVER) {
            return res.getString(R.string.series_forever);
        }
        return res.getQuantityString(R.plurals.series_times, end, end);
    }

    // Dates

    private static long epochDay(Calendar c) {
        final GregorianCalendar utc = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
        utc.clear();
        utc.set(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH));
        return Math.floorDiv(utc.getTimeInMillis(), 86_400_000L);
    }

    private static boolean isWorkday(Calendar c) {
        final int dow = c.get(Calendar.DAY_OF_WEEK);
        return dow != Calendar.SATURDAY && dow != Calendar.SUNDAY;
    }

    /** Whether the day of month matches a day: 1 to 31, -1 last, -2 second to last. */
    private static boolean dayMatches(int dom, int max, int day) {
        return day > 0 ? dom == day : dom == max + 1 + day;
    }

    private boolean matchesDay(Calendar c) {
        final int dom = c.get(Calendar.DAY_OF_MONTH);
        final int max = c.getActualMaximum(Calendar.DAY_OF_MONTH);
        final int dow = c.get(Calendar.DAY_OF_WEEK);
        if (how() == ON || hasUnit(YEAR)) {
            if (c.get(Calendar.MONTH) != first(MONTH_NAME, 0)) {
                return false;
            }
            for (int day : all(MONTH_DAY)) {
                if (dayMatches(dom, max, day)) {
                    return true;
                }
            }
            return false;
        }
        if (has(ORDINAL)) {
            final int target = ordinalUnit();
            for (int ordinal : all(ORDINAL)) {
                if (target == DAY && dayMatches(dom, max, ordinal)) {
                    return true;
                }
                if (target == WORKDAY && dom == nthWorkday(c, ordinal)) {
                    return true;
                }
                if (isWeekday(target) && dow == target) {
                    final int index = ordinal > 0 ? (dom - 1) / 7 + 1 : -((max - dom) / 7 + 1);
                    if (index == ordinal) {
                        return true;
                    }
                }
            }
            return false;
        }
        if (hasUnit(MONTH)) {
            for (int day : all(MONTH_DAY)) {
                if (dayMatches(dom, max, day)) {
                    return true;
                }
            }
            return false;
        }
        final List<Integer> weekdays = weekdays();
        if (!weekdays.isEmpty()) {
            return weekdays.contains(dow);
        }
        if (hasUnit(WORKDAY)) {
            return isWorkday(c);
        }
        return hasUnit(DAY);
    }

    /** @return the n-th (1-based; -1 last, -2 second to last) workday of c's month, or 0 */
    private static int nthWorkday(Calendar c, int n) {
        final Calendar d = (Calendar) c.clone();
        final List<Integer> days = new ArrayList<>();
        for (int day = 1; day <= c.getActualMaximum(Calendar.DAY_OF_MONTH); day++) {
            d.set(Calendar.DAY_OF_MONTH, day);
            if (isWorkday(d)) {
                days.add(day);
            }
        }
        final int index = n > 0 ? n - 1 : days.size() + n;
        return index >= 0 && index < days.size() ? days.get(index) : 0;
    }

    /** The number of the period the interval counts: day, week (from Monday), month or year. */
    private long period(Calendar c) {
        return switch (frequency()) {
            case YEAR -> c.get(Calendar.YEAR);
            case MONTH -> c.get(Calendar.YEAR) * 12L + c.get(Calendar.MONTH);
            case WEEK -> Math.floorDiv(epochDay(c) + 3, 7);
            default -> epochDay(c);
        };
    }

    /**
     * The next dates of the series from now (or from the start day), as begins. For all-day events
     * the begin is local midnight. Skipped dates are left out unless {@code withSkipped}.
     */
    @NonNull
    public List<Long> nextDates(long now, int max, boolean withSkipped) {
        final List<Long> dates = new ArrayList<>();
        if (!hasPattern()) {
            return dates;
        }
        final int end = first(END, FOREVER);
        final int count = end > 0 ? end : Integer.MAX_VALUE;
        final int minutes = timeMinutes();
        final Calendar c = Calendar.getInstance();
        c.setTimeInMillis(Math.max(now, mStart));
        c.set(Calendar.HOUR_OF_DAY, minutes / 60);
        c.set(Calendar.MINUTE, minutes % 60);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (hasTime() && !isAllDay() && c.getTimeInMillis() <= now) {
            c.add(Calendar.DAY_OF_YEAR, 1);
        }
        final int interval = how() == ON ? 1 : interval();
        // "Once": each date only once, the next time it comes (29 February within 4 years).
        // Yearly series may need many years.
        final int days = end == ONCE ? 366 * 4 + 1
            : frequency() == YEAR ? 366 * Math.min(interval * 12, 120) : 3660;
        final java.util.Set<Integer> once = new java.util.HashSet<>();
        long firstPeriod = Long.MIN_VALUE;
        if (mAnchor != 0) {
            final Calendar anchor = Calendar.getInstance();
            anchor.setTimeInMillis(mAnchor);
            firstPeriod = period(anchor);
        }
        // The end of the until day; a day can have 23 or 25 hours.
        long untilEnd = Long.MAX_VALUE;
        if (end == UNTIL) {
            final Calendar next = Calendar.getInstance();
            next.setTimeInMillis(mUntil);
            next.add(Calendar.DAY_OF_YEAR, 1);
            next.set(Calendar.HOUR_OF_DAY, 0);
            untilEnd = next.getTimeInMillis();
        }
        int counted = 0;
        for (int i = 0; i < days && dates.size() < max && counted < count; i++, c.add(Calendar.DAY_OF_YEAR, 1)) {
            // Set the time every day: on the day clocks go forward a time may not exist and
            // moves on by an hour, which must not carry over to the next days.
            c.set(Calendar.HOUR_OF_DAY, minutes / 60);
            c.set(Calendar.MINUTE, minutes % 60);
            if (c.getTimeInMillis() >= untilEnd) {
                break;
            }
            if (!matchesDay(c)) {
                continue;
            }
            if (end == ONCE && !once.add(c.get(Calendar.DAY_OF_MONTH))) {
                continue;
            }
            final long period = period(c);
            if (firstPeriod == Long.MIN_VALUE) {
                firstPeriod = period;
            }
            if ((period - firstPeriod) % interval != 0) {
                continue;
            }
            counted++;
            if (withSkipped || !mSkipped.contains(c.getTimeInMillis())) {
                dates.add(c.getTimeInMillis());
            }
        }
        return dates;
    }

    /**
     * Whether a date of the series falls into the hour skipped when clocks go forward, so the
     * calendar moves it (usually by an hour) on that day.
     */
    public boolean hitsClockChange(long now) {
        if (!hasTime() || isAllDay()) {
            return false;
        }
        final Calendar c = Calendar.getInstance();
        for (long begin : nextDates(now, 400, true)) {
            c.setTimeInMillis(begin);
            if (c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE) != timeMinutes()) {
                return true;
            }
        }
        return false;
    }

    /** Things the series does that may surprise: skipped months, leap years, clock changes, no alarm. */
    @NonNull
    public List<String> notes(Context context, long now) {
        final Resources res = context.getResources();
        final List<String> notes = new ArrayList<>();
        final List<Integer> days = all(MONTH_DAY);
        if (how() == ON || hasUnit(YEAR)) {
            if (first(MONTH_NAME, -1) == Calendar.FEBRUARY && days.contains(29)) {
                notes.add(res.getString(how() == ON && first(END, FOREVER) == ONCE
                    ? R.string.series_note_leap_once : R.string.series_note_leap));
            }
        } else if (hasUnit(MONTH) && !has(ORDINAL)) {
            int highest = 0;
            for (int day : days) {
                highest = Math.max(highest, day);
            }
            if (highest >= 29) {
                notes.add(res.getString(highest == 29 ? R.string.series_note_day29
                    : highest == 30 ? R.string.series_note_day30 : R.string.series_note_day31));
            }
        }
        if (isComplete()) {
            if (nextDates(now, 1).isEmpty()) {
                notes.add(res.getString(R.string.series_note_no_alarm));
            } else if (hitsClockChange(now)) {
                notes.add(res.getString(R.string.series_note_clock_change, formatTime(context, timeMinutes())));
            }
            final int end = first(END, FOREVER);
            if (end > 0 && !mSkipped.isEmpty()) {
                notes.add(res.getQuantityString(R.plurals.series_note_count_skips, end, end));
            }
        }
        return notes;
    }

    /** Whether the series makes at least one alarm. */
    public boolean ringsAtAll(long now) {
        return isComplete() && !nextDates(now, 1).isEmpty();
    }

    public List<Long> nextDates(long now, int max) {
        return nextDates(now, max, false);
    }

    // The calendar rule

    private static final String[] BYDAY = {"", "SU", "MO", "TU", "WE", "TH", "FR", "SA"};

    private static String join(List<Integer> values) {
        final List<String> texts = new ArrayList<>();
        for (int value : values) {
            texts.add(String.valueOf(value));
        }
        return String.join(",", texts);
    }

    /** @return the RRULE of the series, or "" for single dates */
    @NonNull
    public String rrule() {
        if (!hasPattern() || isSingleDates()) {
            return "";
        }
        final StringBuilder rule = new StringBuilder();
        final int interval = how() == ON ? 1 : interval();
        final int frequency = frequency();
        switch (frequency) {
            case YEAR -> rule.append("FREQ=YEARLY");
            case MONTH -> rule.append("FREQ=MONTHLY");
            case WEEK -> rule.append("FREQ=WEEKLY");
            default -> rule.append("FREQ=DAILY");
        }
        if (interval > 1) {
            rule.append(";INTERVAL=").append(interval);
        }
        if (frequency == YEAR) {
            rule.append(";BYMONTH=").append(first(MONTH_NAME, 0) + 1)
                .append(";BYMONTHDAY=").append(join(monthDays()));
        } else if (has(ORDINAL)) {
            final int target = ordinalUnit();
            if (target == DAY) {
                rule.append(";BYMONTHDAY=").append(join(ordinals()));
            } else if (target == WORKDAY) {
                rule.append(";BYDAY=MO,TU,WE,TH,FR;BYSETPOS=").append(join(ordinals()));
            } else {
                final List<String> days = new ArrayList<>();
                for (int ordinal : ordinals()) {
                    days.add(ordinal + BYDAY[target]);
                }
                rule.append(";BYDAY=").append(String.join(",", days));
            }
        } else if (frequency == MONTH) {
            rule.append(";BYMONTHDAY=").append(join(monthDays()));
        } else if (frequency == WEEK) {
            final List<String> days = new ArrayList<>();
            if (weekdays().isEmpty()) {
                days.addAll(List.of("MO", "TU", "WE", "TH", "FR"));
            } else {
                for (int day : weekdays()) {
                    days.add(BYDAY[day]);
                }
            }
            rule.append(";BYDAY=").append(String.join(",", days));
            if (interval > 1) {
                rule.append(";WKST=MO");
            }
        }
        final int end = first(END, FOREVER);
        if (end > 0) {
            rule.append(";COUNT=").append(end);
        } else if (end == UNTIL) {
            rule.append(";UNTIL=").append(untilUtc(mUntil, isAllDay()));
        }
        return rule.toString();
    }

    /** The end of the local day, in UTC; for all-day events the day itself. */
    private static String untilUtc(long localDay, boolean allDay) {
        if (allDay) {
            final Calendar local = Calendar.getInstance();
            local.setTimeInMillis(localDay);
            return String.format(Locale.ROOT, "%04d%02d%02d", local.get(Calendar.YEAR),
                local.get(Calendar.MONTH) + 1, local.get(Calendar.DAY_OF_MONTH));
        }
        final Calendar endOfDay = Calendar.getInstance();
        endOfDay.setTimeInMillis(localDay);
        endOfDay.set(Calendar.HOUR_OF_DAY, 23);
        endOfDay.set(Calendar.MINUTE, 59);
        endOfDay.set(Calendar.SECOND, 59);
        return utcFormat().format(endOfDay.getTime());
    }

    private static SimpleDateFormat utcFormat() {
        final SimpleDateFormat format = new SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.ROOT);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format;
    }

    /** Local midnight to UTC midnight of the same date, as all-day events need. */
    static long toUtcDay(long localMidnight) {
        final Calendar local = Calendar.getInstance();
        local.setTimeInMillis(localMidnight);
        final Calendar utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        utc.clear();
        utc.set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH));
        return utc.getTimeInMillis();
    }

    /** UTC midnight of a date to local midnight of the same date. */
    static long fromUtcDay(long utcMidnight) {
        final Calendar utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        utc.setTimeInMillis(utcMidnight);
        final Calendar local = Calendar.getInstance();
        local.clear();
        local.set(utc.get(Calendar.YEAR), utc.get(Calendar.MONTH), utc.get(Calendar.DAY_OF_MONTH));
        return local.getTimeInMillis();
    }

    // Events

    /** Most single dates created at once. */
    static final int MAX_SINGLE_DATES = 100;

    /**
     * The calendar events of the series: one repeating event with its rule, or one event per date
     * for single dates. Empty while the series is not complete.
     */
    @NonNull
    public List<ContentValues> eventValues(long calendarId, String title, @Nullable String description,
                                           @Nullable String location, long now) {
        final List<ContentValues> events = new ArrayList<>();
        if (!isComplete()) {
            return events;
        }
        final boolean allDay = isAllDay();
        final boolean single = isSingleDates();
        final long duration = durationMinutes() * 60_000L;
        // A repeating event starts on its first date, also when that date is skipped.
        final List<Long> dates = nextDates(now, single ? MAX_SINGLE_DATES : 1, !single);
        for (long begin : dates) {
            final ContentValues values = new ContentValues();
            values.put(CalendarContract.Events.CALENDAR_ID, calendarId);
            values.put(CalendarContract.Events.TITLE, title);
            values.put(CalendarContract.Events.DESCRIPTION, description == null ? "" : description);
            values.put(CalendarContract.Events.EVENT_LOCATION, location == null ? "" : location);
            if (allDay) {
                final long day = toUtcDay(begin);
                values.put(CalendarContract.Events.ALL_DAY, 1);
                values.put(CalendarContract.Events.EVENT_TIMEZONE, "UTC");
                values.put(CalendarContract.Events.DTSTART, day);
                if (single) {
                    values.put(CalendarContract.Events.DTEND, day + 86_400_000L);
                } else {
                    values.put(CalendarContract.Events.DURATION, "P1D");
                }
            } else {
                values.put(CalendarContract.Events.ALL_DAY, 0);
                values.put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().getID());
                values.put(CalendarContract.Events.DTSTART, begin);
                if (single) {
                    values.put(CalendarContract.Events.DTEND, begin + duration);
                } else {
                    // A repeating event has a duration instead of an end.
                    values.put(CalendarContract.Events.DURATION, "PT" + durationMinutes() + "M");
                }
            }
            if (!single) {
                values.put(CalendarContract.Events.RRULE, rrule());
                // Always set, so a change that keeps every date again clears the old ones.
                final String exdate = exdate();
                if (exdate.isEmpty()) {
                    values.putNull(CalendarContract.Events.EXDATE);
                } else {
                    values.put(CalendarContract.Events.EXDATE, exdate);
                }
            }
            events.add(values);
        }
        return events;
    }

    /** The skipped dates for EXDATE, in UTC. */
    @NonNull
    String exdate() {
        final List<String> dates = new ArrayList<>();
        final SimpleDateFormat format = utcFormat();
        for (long begin : mSkipped) {
            dates.add(format.format(isAllDay() ? toUtcDay(begin) : begin));
        }
        return String.join(",", dates);
    }

    /** "Team review" of "Alarm: Team review": the name of the new profile. */
    @NonNull
    public static String profileName(String title) {
        final String trimmed = title == null ? "" : title.trim();
        final int colon = trimmed.indexOf(':');
        final String name = colon >= 0 ? trimmed.substring(colon + 1).trim() : trimmed;
        return name.isEmpty() ? trimmed : name;
    }

    /** The title regex of the new profile: the exact title. */
    @NonNull
    public static String profileRegex(String title) {
        final String trimmed = title == null ? "" : title.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        final StringBuilder regex = new StringBuilder("^");
        for (char ch : trimmed.toCharArray()) {
            if (".[]{}()\\*+?^$|".indexOf(ch) >= 0) {
                regex.append('\\');
            }
            regex.append(ch);
        }
        return regex.append('$').toString();
    }

    // Reading a series back, to edit it on the board

    /**
     * Builds the words of an existing repeating event.
     *
     * @param durationText the event's DURATION (P1D, PT60M, P3600S...), or null
     * @return the series, or null when the rule can't be shown on the board
     */
    @Nullable
    public static AlarmSeries fromEvent(String rrule, long dtstart, @Nullable String durationText, boolean allDay,
                                        @Nullable String exdate) {
        if (rrule == null || rrule.isEmpty()) {
            return null;
        }
        String freq = null;
        int interval = 1;
        final List<String> byDay = new ArrayList<>();
        final List<Integer> byMonthDay = new ArrayList<>();
        final List<Integer> bySetPos = new ArrayList<>();
        int byMonth = 0;
        int count = 0;
        String until = null;
        for (String part : rrule.split(";")) {
            final int eq = part.indexOf('=');
            if (eq < 0) {
                continue;
            }
            final String key = part.substring(0, eq).trim().toUpperCase(Locale.ROOT);
            final String value = part.substring(eq + 1).trim().toUpperCase(Locale.ROOT);
            try {
                switch (key) {
                    case "FREQ" -> freq = value;
                    case "INTERVAL" -> interval = Integer.parseInt(value);
                    case "BYDAY" -> byDay.addAll(List.of(value.split(",")));
                    case "BYMONTHDAY" -> {
                        for (String day : value.split(",")) {
                            byMonthDay.add(Integer.parseInt(day));
                        }
                    }
                    case "BYSETPOS" -> {
                        for (String pos : value.split(",")) {
                            bySetPos.add(Integer.parseInt(pos));
                        }
                    }
                    case "BYMONTH" -> {
                        if (value.contains(",")) {
                            return null;
                        }
                        byMonth = Integer.parseInt(value);
                    }
                    case "COUNT" -> count = Integer.parseInt(value);
                    case "UNTIL" -> until = value;
                    case "WKST" -> {
                    }
                    default -> {
                        return null;
                    }
                }
            } catch (NumberFormatException e) {
                return null;
            }
        }
        if (freq == null || interval < 1 || interval > MAX_INTERVAL || count > MAX_COUNT) {
            return null;
        }
        // The board has months only for yearly dates.
        if (byMonth < 0 || byMonth > 12 || (byMonth != 0 && !freq.equals("YEARLY"))) {
            return null;
        }
        if (!bySetPos.isEmpty() && !freq.equals("MONTHLY")) {
            return null;
        }
        final TimeZone zone = allDay ? TimeZone.getTimeZone("UTC") : TimeZone.getDefault();
        final Calendar startCal = Calendar.getInstance(zone);
        startCal.setTimeInMillis(dtstart);
        final AlarmSeries s = new AlarmSeries();
        s.add(HOW, interval);
        final List<Integer> weekdays = new ArrayList<>();
        final List<Integer> ordinals = new ArrayList<>();
        int ordinalDay = 0;
        for (String day : byDay) {
            if (day.length() < 2) {
                return null;
            }
            final String code = day.substring(day.length() - 2);
            final int weekday = java.util.Arrays.asList(BYDAY).indexOf(code);
            if (weekday < 1) {
                return null;
            }
            final String number = day.substring(0, day.length() - 2).replace("+", "");
            if (number.isEmpty()) {
                weekdays.add(weekday);
            } else {
                if (ordinalDay != 0 && ordinalDay != weekday) {
                    return null;
                }
                ordinalDay = weekday;
                try {
                    ordinals.add(Integer.parseInt(number));
                } catch (NumberFormatException e) {
                    return null;
                }
            }
        }
        switch (freq) {
            case "DAILY" -> {
                if (!byDay.isEmpty() || !byMonthDay.isEmpty()) {
                    return null;
                }
                s.add(UNIT, DAY);
            }
            case "WEEKLY" -> {
                if (!ordinals.isEmpty() || !byMonthDay.isEmpty()) {
                    return null;
                }
                if (weekdays.isEmpty()) {
                    weekdays.add(startCal.get(Calendar.DAY_OF_WEEK));
                }
                final boolean workdays = weekdays.size() == 5 && !weekdays.contains(Calendar.SATURDAY)
                    && !weekdays.contains(Calendar.SUNDAY);
                if (workdays && interval == 1) {
                    s.add(UNIT, WORKDAY);
                } else {
                    if (interval > 1) {
                        s.add(UNIT, WEEK);
                    }
                    for (int day : weekdays) {
                        s.add(UNIT, day);
                    }
                }
            }
            case "MONTHLY" -> {
                s.add(UNIT, MONTH);
                if (!bySetPos.isEmpty()) {
                    // Only Monday to Friday is a workday.
                    if (new java.util.HashSet<>(weekdays).size() != 5 || weekdays.contains(Calendar.SATURDAY)
                        || weekdays.contains(Calendar.SUNDAY) || !ordinals.isEmpty()) {
                        return null;
                    }
                    for (int pos : bySetPos) {
                        if (pos < -2 || pos > 4 || pos == 0) {
                            return null;
                        }
                        s.add(ORDINAL, pos);
                    }
                    s.add(UNIT, WORKDAY);
                } else if (!ordinals.isEmpty()) {
                    if (!weekdays.isEmpty()) {
                        return null;
                    }
                    for (int ordinal : ordinals) {
                        if (ordinal < -2 || ordinal > 4 || ordinal == 0) {
                            return null;
                        }
                        s.add(ORDINAL, ordinal);
                    }
                    s.add(UNIT, ordinalDay);
                } else if (!weekdays.isEmpty()) {
                    return null;
                } else {
                    if (byMonthDay.isEmpty()) {
                        byMonthDay.add(startCal.get(Calendar.DAY_OF_MONTH));
                    }
                    for (int day : byMonthDay) {
                        if (day < -2 || day == 0 || day > 31) {
                            return null;
                        }
                        s.add(MONTH_DAY, day);
                    }
                }
            }
            case "YEARLY" -> {
                if (!byDay.isEmpty()) {
                    return null;
                }
                s.add(UNIT, YEAR);
                if (byMonthDay.isEmpty()) {
                    byMonthDay.add(startCal.get(Calendar.DAY_OF_MONTH));
                }
                for (int day : byMonthDay) {
                    if (day < 1 || day > 31) {
                        return null;
                    }
                    s.add(MONTH_DAY, day);
                }
                s.add(MONTH_NAME, byMonth > 0 ? byMonth - 1 : startCal.get(Calendar.MONTH));
            }
            default -> {
                return null;
            }
        }
        if (allDay) {
            s.add(TIME, ALL_DAY);
            s.add(ALARM_AT, 8 * 60);
        } else {
            final long minutes = parseDurationMinutes(durationText);
            s.add(TIME, startCal.get(Calendar.HOUR_OF_DAY) * 60 + startCal.get(Calendar.MINUTE));
            s.add(DURATION, (int) Math.max(1, Math.min(minutes > 0 ? minutes : 60, 24 * 60)));
        }
        if (count > 0) {
            s.add(END, Math.min(count, MAX_COUNT));
        } else if (until != null) {
            final long untilMillis = parseUntil(until);
            if (untilMillis == 0) {
                return null;
            }
            final Calendar c = Calendar.getInstance();
            c.setTimeInMillis(until.length() == 8 ? fromUtcDay(untilMillis) : untilMillis);
            c.set(Calendar.HOUR_OF_DAY, 0);
            c.set(Calendar.MINUTE, 0);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            s.addUntil(c.getTimeInMillis());
        } else {
            s.add(END, FOREVER);
        }
        if (exdate != null && !exdate.isEmpty()) {
            for (String date : exdate.split("[,\\n]")) {
                final String value = date.contains(":") ? date.substring(date.lastIndexOf(':') + 1) : date;
                final long millis = parseUntil(value);
                if (millis != 0) {
                    s.mSkipped.add(allDay ? fromUtcDay(millis) : millis);
                }
            }
        }
        return s;
    }

    /** Minutes of an RFC 5545 duration such as PT1H30M, P1D or P3600S; 0 if unknown. */
    static long parseDurationMinutes(@Nullable String text) {
        if (text == null) {
            return 0;
        }
        final java.util.regex.Matcher m = java.util.regex.Pattern
            .compile("P(?:(\\d+)W)?(?:(\\d+)D)?(?:T?(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?)?")
            .matcher(text.trim().toUpperCase(Locale.ROOT));
        if (!m.matches()) {
            return 0;
        }
        long seconds = 0;
        final long[] factors = {7 * 86400L, 86400L, 3600L, 60L, 1L};
        for (int i = 0; i < 5; i++) {
            if (m.group(i + 1) != null) {
                seconds += Long.parseLong(m.group(i + 1)) * factors[i];
            }
        }
        return seconds / 60;
    }

    /** An UNTIL or EXDATE value (yyyyMMdd, or yyyyMMddTHHmmss, Z for UTC) in millis; 0 if unreadable. */
    static long parseUntil(String value) {
        try {
            final String v = value.trim();
            if (v.length() == 8) {
                final SimpleDateFormat format = new SimpleDateFormat("yyyyMMdd", Locale.ROOT);
                format.setTimeZone(TimeZone.getTimeZone("UTC"));
                return format.parse(v).getTime();
            }
            final boolean utc = v.endsWith("Z");
            final SimpleDateFormat format = new SimpleDateFormat("yyyyMMdd'T'HHmmss", Locale.ROOT);
            format.setTimeZone(utc ? TimeZone.getTimeZone("UTC") : TimeZone.getDefault());
            return format.parse(utc ? v.substring(0, v.length() - 1) : v).getTime();
        } catch (java.text.ParseException | RuntimeException e) {
            return 0;
        }
    }
}
