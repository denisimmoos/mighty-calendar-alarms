// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.Context;
import android.text.format.DateFormat;
import android.text.format.DateUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.best.deskclock.R;
import com.best.deskclock.mighty.tasker.CalendarTasker;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

/**
 * The texts that describe a calendar alarm. The next alarm widget, the alarm screen and the
 * upcoming alarms of a profile all use them, so they show the same information in the same order:
 * <ol>
 *     <li>the event title,</li>
 *     <li>the place or meeting rooms, never shortened,</li>
 *     <li>when it rings, relative to the event: "Rings 10 min before", "Rings at start",
 *     "Rings at end",</li>
 *     <li>the day and the event time with its length: "Today · 09:00–10:00 (1 h)",</li>
 *     <li>the profile, small and gray.</li>
 * </ol>
 * Event descriptions are never shown.
 */
public final class CalendarAlarmInfo {

    private static final long MINUTE = 60_000L;

    private CalendarAlarmInfo() {
    }

    /**
     * @return "Today", "Tomorrow", "Yesterday", otherwise the weekday and the date with the year,
     * for example "Thu, 3 Dec 2026".
     */
    @NonNull
    public static String dayLabel(Context context, long time, long now) {
        final int days = daysBetween(now, time);
        if (days == 0) {
            return context.getString(R.string.calendar_info_today);
        }
        if (days == 1) {
            return context.getString(R.string.calendar_info_tomorrow);
        }
        if (days == -1) {
            return context.getString(R.string.calendar_info_yesterday);
        }
        return DateUtils.formatDateTime(context, time, DateUtils.FORMAT_SHOW_WEEKDAY
            | DateUtils.FORMAT_ABBREV_WEEKDAY | DateUtils.FORMAT_SHOW_DATE
            | DateUtils.FORMAT_ABBREV_MONTH | DateUtils.FORMAT_SHOW_YEAR);
    }

    /** @return the number of calendar days from the day of {@code from} to the day of {@code to}. */
    static int daysBetween(long from, long to) {
        final Calendar a = Calendar.getInstance();
        a.setTimeInMillis(from);
        final Calendar b = Calendar.getInstance();
        b.setTimeInMillis(to);
        // Count whole days by date, so the change to or from summer time does not matter.
        final long dayA = java.time.LocalDate.of(a.get(Calendar.YEAR), a.get(Calendar.MONTH) + 1,
            a.get(Calendar.DAY_OF_MONTH)).toEpochDay();
        final long dayB = java.time.LocalDate.of(b.get(Calendar.YEAR), b.get(Calendar.MONTH) + 1,
            b.get(Calendar.DAY_OF_MONTH)).toEpochDay();
        return (int) (dayB - dayA);
    }

    /** @return a length such as "45 min", "1 h", "1 h 30 min" or "2 d 3 h". */
    @NonNull
    public static String duration(Context context, long millis) {
        final long minutes = Math.max(0, (millis + MINUTE / 2) / MINUTE);
        final long days = minutes / (24 * 60);
        final long hours = minutes / 60 % 24;
        final long rest = minutes % 60;
        if (days > 0) {
            return hours == 0
                ? context.getString(R.string.calendar_info_days, days)
                : context.getString(R.string.calendar_info_days_hours, days, hours);
        }
        if (hours == 0) {
            return context.getString(R.string.calendar_alarm_duration_minutes, rest);
        }
        if (rest == 0) {
            return context.getString(R.string.calendar_alarm_duration_hours, hours);
        }
        return context.getString(R.string.calendar_alarm_duration_hours_minutes, hours, rest);
    }

    /** @return {@code true} for an all-day event: it rings at a time of day and has no end. */
    public static boolean isAllDay(CalendarAlarmEvent event) {
        return event.end <= 0;
    }

    /**
     * @return the day and time of the event with its length, for example
     * "Today · 09:00–10:00 (1 h)", "Thu, 3 Dec 2026 · 22:00 – Fri, 4 Dec 2026 06:00 (8 h)" or
     * "Tomorrow · All day".
     */
    @NonNull
    public static String eventTime(Context context, CalendarAlarmEvent event, long now) {
        final java.text.DateFormat time = DateFormat.getTimeFormat(context);
        final String day = dayLabel(context, event.begin, now);
        if (isAllDay(event)) {
            return context.getString(R.string.calendar_info_day_time, day,
                context.getString(R.string.calendar_info_all_day));
        }
        final String start = time.format(new Date(event.begin));
        if (event.end <= event.begin) {
            return context.getString(R.string.calendar_info_day_time, day, start);
        }
        final String length = duration(context, event.end - event.begin);
        final String end = time.format(new Date(event.end));
        if (daysBetween(event.begin, event.end) == 0) {
            return context.getString(R.string.calendar_info_day_time, day,
                context.getString(R.string.calendar_info_span, start, end, length));
        }
        return context.getString(R.string.calendar_info_span_days, day, start,
            dayLabel(context, event.end, now), end, length);
    }

    /** @return for example "10 min before", "1 h 30 min before". */
    @NonNull
    private static String before(Context context, CalendarProfile profile) {
        return context.getString(R.string.calendar_info_before,
            duration(context, profile.getOffsetMillis()));
    }

    /** @return for example "3 min before end". */
    @NonNull
    private static String beforeEnd(Context context, CalendarProfile profile) {
        return context.getString(R.string.calendar_info_before_end,
            duration(context, profile.getEndOffsetMillis()));
    }

    /** @return "Rings" followed by the parts joined as a list: "a", "a and b", "a, b and c". */
    @NonNull
    private static String rings(Context context, List<String> parts) {
        final String list;
        if (parts.size() == 1) {
            list = parts.get(0);
        } else if (parts.size() == 2) {
            list = context.getString(R.string.calendar_info_list_two, parts.get(0), parts.get(1));
        } else if (parts.size() == 3) {
            list = context.getString(R.string.calendar_info_list_three, parts.get(0), parts.get(1), parts.get(2));
        } else {
            list = context.getString(R.string.calendar_info_list_two,
                String.join(", ", parts.subList(0, parts.size() - 1)), parts.get(parts.size() - 1));
        }
        return context.getString(R.string.calendar_info_rings, list);
    }

    /**
     * @return when the event's alarms ring, relative to the event, for example
     * "Rings 10 min before and at start", "Rings at start" or "Rings at end"; for an all-day event
     * the time of day, "Rings at 07:00"; "Already dismissed" when nothing is left to ring.
     */
    @NonNull
    public static String ringText(Context context, CalendarProfile profile, CalendarAlarmEvent event, long now) {
        final boolean firstLeft = event.alarmId != CalendarAlarmEvent.ALARM_CONSUMED;
        if (isAllDay(event)) {
            if (!firstLeft && event.startAlarmId < 0) {
                return context.getString(R.string.calendar_alarm_event_dismissed);
            }
            return context.getString(R.string.calendar_alarm_rings_at, DateFormat.getTimeFormat(context)
                .format(new Date(CalendarAlarmSync.ringTimeFor(profile, event, now))));
        }
        final List<String> parts = new ArrayList<>(4);
        final boolean started = event.begin <= now;
        if (!started) {
            if (profile.offsetEnabled) {
                if (firstLeft) {
                    parts.add(before(context, profile));
                }
                if (profile.ringAtStart && (firstLeft || event.startAlarmId >= 0)) {
                    parts.add(context.getString(R.string.calendar_info_at_start));
                }
            } else if (firstLeft && profile.ringAtStart) {
                parts.add(context.getString(R.string.calendar_info_at_start));
            }
        }
        final boolean beforeEndLeft = event.beforeEndAlarmId != CalendarAlarmEvent.ALARM_CONSUMED
            && (event.beforeEndAlarmId >= 0 || !started);
        if (beforeEndLeft && CalendarAlarmSync.ringsBeforeEnd(profile, event)) {
            parts.add(beforeEnd(context, profile));
        }
        final boolean endLeft = event.endAlarmId != CalendarAlarmEvent.ALARM_CONSUMED
            && (event.endAlarmId >= 0 || !started);
        if (endLeft && CalendarAlarmSync.ringsAtEnd(profile, event)) {
            parts.add(context.getString(R.string.calendar_info_at_end));
        }
        if (parts.isEmpty()) {
            return context.getString(R.string.calendar_alarm_event_dismissed);
        }
        final String text = rings(context, parts);
        return started ? context.getString(R.string.calendar_info_running, text) : text;
    }

    /**
     * @return the "When" bits ({@link com.best.deskclock.mighty.tasker.CalendarTasker#WHEN_START}
     * and so on) of the event's alarms that are still to ring, the same ones {@link #ringText}
     * names; 0 when nothing is left. An all-day event rings once, which counts as its start.
     */
    public static int ringsLeft(CalendarProfile profile, CalendarAlarmEvent event, long now) {
        final boolean firstLeft = event.alarmId != CalendarAlarmEvent.ALARM_CONSUMED;
        if (isAllDay(event)) {
            return firstLeft || event.startAlarmId >= 0 ? CalendarTasker.WHEN_START : 0;
        }
        int bits = 0;
        final boolean started = event.begin <= now;
        if (!started) {
            if (profile.offsetEnabled) {
                if (firstLeft) {
                    bits |= CalendarTasker.WHEN_BEFORE_START;
                }
                if (profile.ringAtStart && (firstLeft || event.startAlarmId >= 0)) {
                    bits |= CalendarTasker.WHEN_START;
                }
            } else if (firstLeft && profile.ringAtStart) {
                bits |= CalendarTasker.WHEN_START;
            }
        }
        if (event.beforeEndAlarmId != CalendarAlarmEvent.ALARM_CONSUMED
            && (event.beforeEndAlarmId >= 0 || !started) && CalendarAlarmSync.ringsBeforeEnd(profile, event)) {
            bits |= CalendarTasker.WHEN_BEFORE_END;
        }
        if (event.endAlarmId != CalendarAlarmEvent.ALARM_CONSUMED
            && (event.endAlarmId >= 0 || !started) && CalendarAlarmSync.ringsAtEnd(profile, event)) {
            bits |= CalendarTasker.WHEN_END;
        }
        return bits;
    }

    /**
     * @return when one alarm of the event rings: "Rings 10 min before", "Rings at start" or
     * "Rings at end"; for an all-day event "Rings at 07:00".
     */
    @NonNull
    public static String ringTextForAlarm(Context context, @Nullable CalendarProfile profile,
                                          CalendarAlarmEvent event, long alarmId, long alarmTime) {
        if (isAllDay(event) || profile == null) {
            return context.getString(R.string.calendar_alarm_rings_at,
                DateFormat.getTimeFormat(context).format(new Date(alarmTime)));
        }
        final List<String> parts = new ArrayList<>(1);
        if (alarmId == event.endAlarmId) {
            parts.add(context.getString(R.string.calendar_info_at_end));
        } else if (alarmId == event.beforeEndAlarmId) {
            parts.add(beforeEnd(context, profile));
        } else if (alarmId == event.startAlarmId || !profile.offsetEnabled) {
            parts.add(context.getString(R.string.calendar_info_at_start));
        } else {
            parts.add(before(context, profile));
        }
        return rings(context, parts);
    }

    /** @return for example "Profile: Work". */
    @NonNull
    public static String profileText(Context context, String name) {
        return context.getString(R.string.calendar_info_profile, name);
    }

    /** Everything shown about one alarm, read off the main thread. */
    public record Info(String title, String location, String ring, String time, String profile) {
    }

    /**
     * @return what the widget shows for the given alarm, or {@code null} if it is no calendar
     * alarm or a test. Reads the calendar, so call it off the main thread where possible.
     */
    @Nullable
    public static Info forAlarm(Context context, com.best.deskclock.provider.AlarmInstance instance, long now) {
        final CalendarAlarmEvent event = CalendarAlarmEvent.getEventForAlarm(context.getContentResolver(), instance.mAlarmId);
        if (event == null || event.isTest()) {
            return null;
        }
        final CalendarProfile profile = CalendarAlarmRules.getProfileForAlarm(context.getContentResolver(), instance.mAlarmId);
        final long alarmTime = instance.getAlarmTime().getTimeInMillis();
        final String ring = instance.mAlarmState == com.best.deskclock.provider.AlarmInstance.SNOOZE_STATE
            ? context.getString(R.string.calendar_info_snoozed_until, dayAndTime(context, alarmTime, now))
            : ringTextForAlarm(context, profile, event, instance.mAlarmId, alarmTime);
        final String location = DeviceCalendars.getEventLocation(context, event.eventId);
        return new Info(event.title == null ? "" : event.title, location == null ? "" : location, ring,
            eventTime(context, event, now), profile == null ? "" : profileText(context, profile.name));
    }

    /** @return "09:05" today, otherwise for example "Tomorrow 09:05". */
    @NonNull
    static String dayAndTime(Context context, long time, long now) {
        final String clock = DateFormat.getTimeFormat(context).format(new Date(time));
        return daysBetween(now, time) == 0 ? clock : dayLabel(context, time, now) + " " + clock;
    }
}
