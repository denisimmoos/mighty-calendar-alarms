// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.Context;
import android.text.format.DateFormat;
import android.text.format.DateUtils;

import androidx.annotation.VisibleForTesting;

import com.best.deskclock.R;
import com.best.deskclock.mighty.mute.GlobalMuteController;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The calendar alarms of one day, for the morning agenda and the Today widget: one entry per
 * event, at its first ring time of that day, with whether it rings, rings silently, is off or
 * has already rung.
 */
public final class TodayAlarms {

    public static final int STATE_RINGS = 0;
    public static final int STATE_SILENT = 1;
    public static final int STATE_OFF = 2;
    public static final int STATE_RANG = 3;

    /**
     * One alarm of the day. {@code location} and {@code profile} may be empty; {@code color} is
     * the event's color in the calendar, 0 if it has none. {@code begin}/{@code end} are the
     * event's occurrence (end 0 if unknown), {@code profileId} the profile it rings with.
     */
    public record Item(long time, String title, String location, String profile, int state, long eventId, int color,
                       long profileId, long begin, long end) {

        /** @return this alarm with what the calendar app shows about its event. */
        Item withEvent(String location, int color) {
            return new Item(time, title, location == null ? "" : location, profile, state, eventId, color,
                profileId, begin, end);
        }
    }

    private TodayAlarms() {
    }

    /** @return midnight at the start of the day of {@code time}. */
    public static long startOfDay(long time) {
        final Calendar c = Calendar.getInstance();
        c.setTimeInMillis(time);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    /** @return midnight at the start of the next day. */
    public static long endOfDay(long time) {
        final Calendar c = Calendar.getInstance();
        c.setTimeInMillis(startOfDay(time));
        c.add(Calendar.DAY_OF_YEAR, 1);
        return c.getTimeInMillis();
    }

    /** @return how many alarms the day of {@code now} has. Reads the database only. */
    public static int count(Context context, long now) {
        return planned(context, now).size();
    }

    /** Reads the database and the calendar: call it off the main thread. */
    public static List<Item> forToday(Context context, long now) {
        final List<Item> items = planned(context, now);
        // Where each event takes place, for example the meeting room, and its color.
        final List<Long> ids = new ArrayList<>();
        for (Item item : items) {
            ids.add(item.eventId());
        }
        final Map<Long, String> locations = ids.isEmpty() ? Map.of() : DeviceCalendars.getEventLocations(context, ids);
        final Map<Long, Integer> colors = ids.isEmpty() ? Map.of() : DeviceCalendars.getEventColors(context, ids);
        final List<Item> result = new ArrayList<>(items.size());
        for (Item item : items) {
            result.add(item.withEvent(locations.get(item.eventId()), colors.getOrDefault(item.eventId(), 0)));
        }
        return result;
    }

    /** @return the alarms of the day from the app's own database, without place and color. */
    private static List<Item> planned(Context context, long now) {
        final List<CalendarProfile> profiles = new ArrayList<>();
        for (CalendarProfile profile : CalendarProfile.getProfiles(context.getContentResolver())) {
            if (!profile.isDeleted()) {
                profiles.add(profile);
            }
        }
        final Map<Long, List<CalendarAlarmEvent>> events = new HashMap<>();
        for (CalendarProfile profile : profiles) {
            events.put(profile.id, CalendarAlarmEvent.getEventsForProfile(context.getContentResolver(), profile.id));
        }
        final long offEnd = GlobalMuteController.isOffActive(context) ? GlobalMuteController.getOffEndTime(context) : 0;
        final long muteEnd = GlobalMuteController.isActive(context) ? GlobalMuteController.getEndTime(context) : 0;
        return collect(profiles, events, now, offEnd, muteEnd);
    }

    /**
     * @param offEnd  end of Global off, 0 if it is not on
     * @param muteEnd end of Global mute, 0 if it is not on
     * @return the alarms of the day of {@code now}, sorted by time
     */
    @VisibleForTesting
    static List<Item> collect(List<CalendarProfile> profiles, Map<Long, List<CalendarAlarmEvent>> events,
                                           long now, long offEnd, long muteEnd) {
        final long dayStart = startOfDay(now);
        final long dayEnd = endOfDay(now);
        final List<Item> items = new ArrayList<>();
        for (CalendarProfile profile : profiles) {
            final List<CalendarAlarmEvent> list = events.get(profile.id);
            if (list == null) {
                continue;
            }
            for (CalendarAlarmEvent event : list) {
                if (event.isTest()) {
                    continue;
                }
                final long time = shownRingOfDay(ringTimesOfDay(profile, event, dayStart, dayEnd), now);
                if (time < 0) {
                    continue;
                }
                final String name = profile.name == null || profile.name.isEmpty() ? profile.calendarName : profile.name;
                items.add(new Item(time, event.title == null ? "" : event.title, "", name,
                    state(profile, event, time, now, offEnd, muteEnd), event.eventId, 0,
                    profile.id, event.begin, event.end));
            }
        }
        items.sort((x, y) -> Long.compare(x.time(), y.time()));
        return items;
    }

    /** @return the event's first planned ring time in [dayStart, dayEnd), or -1 if none. */
    @VisibleForTesting
    static long firstRingOfDay(CalendarProfile profile, CalendarAlarmEvent event, long dayStart, long dayEnd) {
        final List<Long> times = ringTimesOfDay(profile, event, dayStart, dayEnd);
        return times.isEmpty() ? -1 : times.get(0);
    }

    /**
     * @return the ring time to show: the next one still to come, or the last one once all have
     *     passed. Showing the first one made an event "rang" while a later alarm of it (before
     *     or at its end) still came that day (issue #53). -1 if there is none.
     */
    @VisibleForTesting
    static long shownRingOfDay(List<Long> times, long now) {
        for (long time : times) {
            if (time > now) {
                return time;
            }
        }
        return times.isEmpty() ? -1 : times.get(times.size() - 1);
    }

    /** @return all planned ring times of the event in [dayStart, dayEnd), earliest first. */
    @VisibleForTesting
    static List<Long> ringTimesOfDay(CalendarProfile profile, CalendarAlarmEvent event, long dayStart, long dayEnd) {
        final List<Long> times = new ArrayList<>(4);
        if (CalendarAlarmSync.ringsAtOrBeforeStart(profile, event)) {
            // Long.MIN_VALUE: the planned time, not moved to the next minute when it has passed.
            times.add(CalendarAlarmSync.ringTimeFor(profile, event.begin, Long.MIN_VALUE));
            if (profile.offsetEnabled && profile.ringAtStart && !CalendarAlarmInfo.isAllDay(event)) {
                times.add(CalendarAlarmSync.alarmTimeFor(event.begin, Long.MIN_VALUE));
            }
        }
        if (CalendarAlarmSync.ringsBeforeEnd(profile, event, Long.MIN_VALUE)) {
            times.add(CalendarAlarmSync.alarmTimeFor(CalendarAlarmSync.beforeEndTime(profile, event), Long.MIN_VALUE));
        }
        if (CalendarAlarmSync.ringsAtEnd(profile, event, Long.MIN_VALUE)) {
            times.add(CalendarAlarmSync.alarmTimeFor(event.end, Long.MIN_VALUE));
        }
        final List<Long> ofDay = new ArrayList<>(times.size());
        for (long time : times) {
            if (time >= dayStart && time < dayEnd && !ofDay.contains(time)) {
                ofDay.add(time);
            }
        }
        java.util.Collections.sort(ofDay);
        return ofDay;
    }

    @VisibleForTesting
    static int state(CalendarProfile profile, CalendarAlarmEvent event, long time, long now, long offEnd, long muteEnd) {
        final boolean inPause = profile.isPaused() && time < profile.offUntil;
        final boolean profileOn = profile.enabled || (profile.isPaused() && !inPause);
        if (!profileOn || !event.userEnabled || (offEnd > 0 && time < offEnd)) {
            return STATE_OFF;
        }
        if (time <= now || event.isDismissed()) {
            return STATE_RANG;
        }
        if (profile.silentUntil == CalendarProfile.SILENT_FOREVER || profile.silentUntil > time
            || (muteEnd > 0 && time < muteEnd)) {
            return STATE_SILENT;
        }
        return STATE_RINGS;
    }

    /** @return for example "07:30" in the phone's time format. */
    public static String time(Context context, long time) {
        return DateFormat.getTimeFormat(context).format(new Date(time));
    }

    /**
     * @return when the event runs, such as "10:00–11:30", or "" for an all-day event or one
     *     without an end
     */
    public static String span(Context context, Item item) {
        final long day = DateUtils.DAY_IN_MILLIS;
        final boolean allDay = item.begin() % day == 0 && (item.end() - item.begin()) % day == 0;
        if (item.end() <= item.begin() || allDay) {
            return "";
        }
        return time(context, item.begin()) + "–" + time(context, item.end());
    }

    /** @return "Room · Profile · silent", leaving out what is empty. */
    public static String details(Context context, Item item, boolean withRang) {
        final StringBuilder text = new StringBuilder();
        append(text, item.location());
        append(text, item.profile());
        switch (item.state()) {
            case STATE_SILENT -> append(text, context.getString(R.string.morning_agenda_silent));
            case STATE_OFF -> append(text, context.getString(R.string.morning_agenda_off));
            case STATE_RANG -> {
                if (withRang) {
                    append(text, "✓ " + context.getString(R.string.morning_agenda_rang));
                }
            }
            default -> {
            }
        }
        return text.toString();
    }

    private static void append(StringBuilder text, String part) {
        if (part == null || part.isEmpty()) {
            return;
        }
        if (text.length() > 0) {
            text.append(" · ");
        }
        text.append(part);
    }
}
