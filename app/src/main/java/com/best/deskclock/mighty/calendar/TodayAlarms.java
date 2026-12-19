// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.ContentResolver;
import android.content.Context;
import android.text.format.DateFormat;
import android.text.format.DateUtils;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.best.deskclock.R;
import com.best.deskclock.mighty.mute.GlobalMuteController;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The calendar alarms of one day. The morning agenda gets one entry per event, at its next ring
 * time of that day ({@link #forToday}); the Today widget and the Today's alarms window get every
 * alarm of the day, the past ones from the history with their status ({@link #forWidget}, #73).
 */
public final class TodayAlarms {

    public static final int STATE_RINGS = 0;
    public static final int STATE_SILENT = 1;
    public static final int STATE_OFF = 2;
    public static final int STATE_RANG = 3;
    /** Ringing or snoozed right now ({@link #forWidget} only). */
    public static final int STATE_ACTIVE = 4;

    /**
     * History entries about a profile, not an alarm: left out of the Today widget. Everything
     * else in History is an alarm of the day (#73).
     */
    private static final Set<String> NOT_ALARMS = Set.of(CalendarAlarmLog.CHECK, CalendarAlarmLog.PAUSED,
        CalendarAlarmLog.RESUMED, CalendarAlarmLog.SILENCED, CalendarAlarmLog.SOUND_BACK,
        // A Tasker task belongs to an alarm that has its own entries; it is no alarm row of its own.
        CalendarAlarmLog.TASKER, CalendarAlarmLog.TASK_LIST, CalendarAlarmLog.CHECK_FAILED,
        CalendarAlarmLog.FOCUS);

    /**
     * One alarm of the day. {@code location} and {@code profile} may be empty; {@code color} is
     * the event's color in the calendar, 0 if it has none. {@code begin}/{@code end} are the
     * event's occurrence (end 0 if unknown), {@code profileId} the profile it rings with.
     * {@code status} is what became of it, from the alarm log, "" if nothing (Today widget, #73).
     */
    public record Item(long time, String title, String location, String profile, int state, long eventId, int color,
                       long profileId, long begin, long end, String status, String eventKey, boolean allDay) {

        public Item(long time, String title, String location, String profile, int state, long eventId, int color,
                    long profileId, long begin, long end) {
            this(time, title, location, profile, state, eventId, color, profileId, begin, end, "");
        }

        public Item(long time, String title, String location, String profile, int state, long eventId, int color,
                    long profileId, long begin, long end, String status) {
            this(time, title, location, profile, state, eventId, color, profileId, begin, end, status,
                CalendarAlarmEvent.buildKey(eventId, begin), false);
        }

        /** @return this alarm with what the calendar app shows about its event. */
        Item withEvent(String location, int color) {
            return new Item(time, title, location == null ? "" : location, profile, state, eventId, color,
                profileId, begin, end, status, eventKey, allDay);
        }

        Item withEnd(long end) {
            return new Item(time, title, location, profile, state, eventId, color, profileId, begin, end, status,
                eventKey, allDay);
        }

        public Item withStatus(int state, String status) {
            return new Item(time, title, location, profile, state, eventId, color, profileId, begin, end, status,
                eventKey, allDay);
        }

        /**
         * @return the event's key with its profile, see {@link #eventKey(long, String)}. An
         * all-day event's own key has its day, not {@link #begin} (#75).
         */
        String key() {
            return TodayAlarms.eventKey(profileId, eventKey);
        }
    }

    /** @return the key of an event of a profile, as the alarm log stores it */
    private static String eventKey(long profileId, String eventKey) {
        return profileId + "|" + eventKey;
    }

    /** @return the key of one alarm of an event: {@link #eventKey} and its slot */
    private static String alarmKey(String eventKey, int slot) {
        return eventKey + "#" + slot;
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

    /** Reads the database and the calendar: call it off the main thread. */
    public static List<Item> forToday(Context context, long now) {
        return withEvents(context, planned(context, now, false));
    }

    /**
     * The Today widget and the Today's alarms window: every alarm of today, the past ones from the
     * history with their status (#73). Reads the database and the calendar: call it off the main
     * thread.
     */
    public static List<Item> forWidget(Context context, long now) {
        final ContentResolver cr = context.getContentResolver();
        final Map<String, AlarmInstance> live = new HashMap<>();
        for (int state : new int[]{AlarmInstance.SNOOZE_STATE, AlarmInstance.FIRED_STATE}) {
            for (AlarmInstance instance : AlarmInstance.getInstancesByState(cr, state)) {
                final CalendarAlarmEvent event = instance.mAlarmId == null
                    ? null : CalendarAlarmEvent.getEventForAlarm(cr, instance.mAlarmId);
                if (event != null && !event.isTest()) {
                    // Fired last: it wins over a snooze of the same alarm.
                    live.put(alarmKey(eventKey(event.profileId, event.eventKey),
                        CalendarAlarmLog.slotOf(event, instance.mAlarmId)), instance);
                }
            }
        }
        return withEvents(context, mergeLog(context, planned(context, now, true),
            // Today's entries only: the whole log can be a year long.
            CalendarAlarmLog.getEntriesSince(context, CalendarProfile.INVALID_ID, startOfDay(now)), live,
            CalendarAlarmLog.currentProfileNames(cr), now));
    }

    /**
     * The past of the day comes from the history (the alarm log, as in History), the rest from
     * the planned alarms (#73).
     *
     * @param planned every planned ring of the day, see {@link #collect}
     * @param log     alarm log entries, any day and order
     * @param live    alarms ringing or snoozed now, by {@link #alarmKey}
     * @return one row per alarm of the day of {@code now} in the log, with what became of it,
     *     plus the planned rings still to come and past ones the log has nothing about, by time
     */
    @VisibleForTesting
    static List<Item> mergeLog(Context context, List<Item> planned, List<CalendarAlarmLog.Entry> log,
                               Map<String, AlarmInstance> live, Map<Long, String> names, long now) {
        final long dayStart = startOfDay(now);
        final long dayEnd = endOfDay(now);
        // Per alarm (event and slot): its first and its newest entry of the day.
        final Map<String, CalendarAlarmLog.Entry> first = new LinkedHashMap<>();
        final Map<String, CalendarAlarmLog.Entry> newest = new HashMap<>();
        final Set<String> eventsInLog = new HashSet<>();
        for (CalendarAlarmLog.Entry entry : log) {
            if (entry.time < dayStart || entry.time >= dayEnd || entry.type == null
                || NOT_ALARMS.contains(entry.type)) {
                continue;
            }
            // Without an event key (its event was gone when it was written), by title.
            final String event = eventKey(entry.profileId,
                entry.eventKey != null ? entry.eventKey : "title:" + entry.title);
            eventsInLog.add(event);
            final String key = alarmKey(event, entry.slot);
            final CalendarAlarmLog.Entry f = first.get(key);
            if (f == null || entry.time < f.time || (entry.time == f.time && entry.id < f.id)) {
                first.put(key, entry);
            }
            final CalendarAlarmLog.Entry n = newest.get(key);
            if (n == null || entry.time > n.time || (entry.time == n.time && entry.id > n.id)) {
                newest.put(key, entry);
            }
        }
        final Set<String> eventsLive = new HashSet<>();
        for (String key : live.keySet()) {
            eventsLive.add(key.substring(0, key.lastIndexOf('#')));
        }
        final List<Item> items = new ArrayList<>();
        final Map<String, Item> plannedByEvent = new HashMap<>();
        for (Item item : planned) {
            plannedByEvent.putIfAbsent(item.key(), item);
            if (item.time() <= now && eventsLive.contains(item.key())) {
                // Ringing or snoozed: its row from the log says so.
                continue;
            }
            if (item.time() > now && !(item.state() == STATE_RANG && eventsInLog.contains(item.key()))) {
                // Still to come, unless already dismissed early (the log row has it).
                items.add(item);
            } else if (!eventsInLog.contains(item.key())) {
                // Past, but nothing in the log (an alarm that was off, or the log was cleared).
                items.add(item.state() == STATE_RANG
                    ? item.withStatus(STATE_RANG, "✓ " + context.getString(R.string.alarm_log_rang)) : item);
            }
        }
        for (Map.Entry<String, CalendarAlarmLog.Entry> e : first.entrySet()) {
            final CalendarAlarmLog.Entry entry = e.getValue();
            final Item known = entry.eventKey == null ? null
                : plannedByEvent.get(eventKey(entry.profileId, entry.eventKey));
            final long[] event = entry.eventKey == null ? new long[]{0, 0} : parseKey(entry.eventKey);
            final Item item = new Item(entry.time, CalendarAlarmLog.title(context, entry), "",
                known != null ? known.profile() : CalendarAlarmLog.profileLabel(context, entry, names),
                STATE_RANG, event[0], 0, entry.profileId, known != null ? known.begin() : event[1],
                known != null ? known.end() : 0, "",
                entry.eventKey != null ? entry.eventKey : CalendarAlarmEvent.buildKey(event[0], event[1]),
                known != null ? known.allDay() : isAllDayKey(event[1]));
            items.add(withStatus(context, item, newest.get(e.getKey()), live.get(e.getKey())));
        }
        for (Map.Entry<String, AlarmInstance> e : live.entrySet()) {
            if (first.containsKey(e.getKey())) {
                continue;
            }
            // Ringing or snoozed, but nothing in today's history: it first rang yesterday and
            // was snoozed past midnight.
            final String key = e.getKey();
            final String event = key.substring(0, key.lastIndexOf('#'));
            final Item known = plannedByEvent.get(event);
            final AlarmInstance instance = e.getValue();
            final long profileId = parseLong(event.substring(0, event.indexOf('|')));
            final long[] ids = parseKey(event.substring(event.indexOf('|') + 1));
            final Item item = new Item(instance.getAlarmTime().getTimeInMillis(),
                known != null ? known.title() : instance.mLabel == null ? "" : instance.mLabel, "",
                known != null ? known.profile() : names.getOrDefault(profileId, ""), STATE_ACTIVE,
                ids[0], 0, profileId, known != null ? known.begin() : ids[1], known != null ? known.end() : 0, "",
                event.substring(event.indexOf('|') + 1), known != null ? known.allDay() : isAllDayKey(ids[1]));
            items.add(withStatus(context, item, null, instance));
        }
        items.sort((x, y) -> Long.compare(x.time(), y.time()));
        return items;
    }

    private static long parseLong(String text) {
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** @return the alarm from the log with its status: ringing, snoozed, or its newest entry */
    private static Item withStatus(Context context, Item item, @Nullable CalendarAlarmLog.Entry newest,
                                   @Nullable AlarmInstance live) {
        if (live != null && live.mAlarmState == AlarmInstance.FIRED_STATE) {
            return item.withStatus(STATE_ACTIVE, context.getString(R.string.today_widget_ringing));
        }
        if (live != null) {
            return item.withStatus(STATE_ACTIVE, context.getString(R.string.calendar_info_snoozed_until,
                time(context, live.getAlarmTime().getTimeInMillis())));
        }
        return item.withStatus(STATE_RANG, CalendarAlarmLog.describeOutcome(context, newest)
            + " · " + time(context, newest.time));
    }

    /** @return event id and begin of an event key such as "42@1700000000000", 0 if unreadable */
    @VisibleForTesting
    static long[] parseKey(String key) {
        final int at = key.indexOf('@');
        try {
            return new long[]{Long.parseLong(key.substring(0, at)), Long.parseLong(key.substring(at + 1))};
        } catch (RuntimeException e) {
            return new long[]{0, 0};
        }
    }

    /** @return the alarms with where each event takes place and its color. */
    private static List<Item> withEvents(Context context, List<Item> items) {
        // Where each event takes place, for example the meeting room, and its color.
        final List<Long> ids = new ArrayList<>();
        for (Item item : items) {
            ids.add(item.eventId());
        }
        final Map<Long, String> locations = ids.isEmpty() ? Map.of() : DeviceCalendars.getEventLocations(context, ids);
        final Map<Long, Integer> colors = ids.isEmpty() ? Map.of() : DeviceCalendars.getEventColors(context, ids);
        final List<Item> result = new ArrayList<>(items.size());
        final Map<String, Long> ends = new HashMap<>();
        for (Item item : items) {
            Item full = item.withEvent(locations.get(item.eventId()), colors.getOrDefault(item.eventId(), 0));
            if (full.end() == 0 && full.eventId() > 0 && !full.allDay()) {
                // A row from the history: its "10:00–11:30" comes from the calendar.
                final long end = ends.computeIfAbsent(full.key(),
                    k -> DeviceCalendars.getInstanceEnd(context, item.eventId(), item.begin()));
                full = full.withEnd(end);
            }
            result.add(full);
        }
        return result;
    }

    /** @return the alarms of the day from the app's own database, without place and color. */
    private static List<Item> planned(Context context, long now, boolean everyRing) {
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
        return collect(profiles, events, now, offEnd, muteEnd, everyRing);
    }

    /**
     * @param offEnd  end of Global off, 0 if it is not on
     * @param muteEnd end of Global mute, 0 if it is not on
     * @return the alarms of the day of {@code now}, sorted by time
     */
    @VisibleForTesting
    static List<Item> collect(List<CalendarProfile> profiles, Map<Long, List<CalendarAlarmEvent>> events,
                                           long now, long offEnd, long muteEnd) {
        return collect(profiles, events, now, offEnd, muteEnd, false);
    }

    /**
     * @param everyRing one entry per ring time of the day (Today widget, #73) instead of one
     *     per event at {@link #shownRingOfDay}
     */
    @VisibleForTesting
    static List<Item> collect(List<CalendarProfile> profiles, Map<Long, List<CalendarAlarmEvent>> events,
                              long now, long offEnd, long muteEnd, boolean everyRing) {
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
                final List<Long> rings = ringTimesOfDay(profile, event, dayStart, dayEnd);
                final long shown = shownRingOfDay(rings, now);
                if (shown < 0) {
                    continue;
                }
                final String name = profile.name == null || profile.name.isEmpty() ? profile.calendarName : profile.name;
                for (long time : everyRing ? rings : List.of(shown)) {
                    items.add(new Item(time, event.title == null ? "" : event.title, "", name,
                        state(profile, event, time, now, offEnd, muteEnd), event.eventId, 0,
                        profile.id, event.begin, event.end, "", event.eventKey, CalendarAlarmInfo.isAllDay(event)));
                }
            }
        }
        keepOneProfilePerEvent(items);
        items.sort((x, y) -> Long.compare(x.time(), y.time()));
        return items;
    }


    /**
     * A profile that is off keeps the rows of its events, and the next profile that matches them
     * rings them meanwhile. Keeps only the rows of the profile that rings: the first one, in the
     * order of the profiles, whose rows are not all off; if all are off, the first one (#75).
     *
     * @param items in the order of the profiles
     */
    private static void keepOneProfilePerEvent(List<Item> items) {
        final Map<String, Long> first = new HashMap<>();
        final Map<String, Long> ringing = new HashMap<>();
        for (Item item : items) {
            first.putIfAbsent(item.eventKey(), item.profileId());
            if (item.state() != STATE_OFF) {
                ringing.putIfAbsent(item.eventKey(), item.profileId());
            }
        }
        items.removeIf(item -> item.profileId()
            != ringing.getOrDefault(item.eventKey(), first.get(item.eventKey())));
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
            times.add(CalendarAlarmSync.ringTimeFor(profile, event, Long.MIN_VALUE));
            if (profile.offsetEnabled && profile.ringAtStart && !CalendarAlarmInfo.isAllDay(event)) {
                times.add(CalendarAlarmSync.alarmTimeFor(event.begin, Long.MIN_VALUE));
            }
        }
        if (CalendarAlarmSync.ringsBeforeEnd(profile, event)) {
            times.add(CalendarAlarmSync.alarmTimeFor(CalendarAlarmSync.beforeEndTime(profile, event), Long.MIN_VALUE));
        }
        if (CalendarAlarmSync.ringsAtEnd(profile, event)) {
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
     * @return when the event runs, such as "10:00–11:30", "All day" for an all-day event, or ""
     *     for one without an end
     */
    public static String span(Context context, Item item) {
        if (item.allDay()) {
            return context.getString(R.string.calendar_info_all_day);
        }
        final long day = DateUtils.DAY_IN_MILLIS;
        // Whole days without the mark: an all-day event read from the calendar.
        final boolean wholeDays = item.begin() % day == 0 && (item.end() - item.begin()) % day == 0;
        if (item.end() <= item.begin() || wholeDays) {
            return "";
        }
        return time(context, item.begin()) + "–" + time(context, item.end());
    }

    /**
     * @return whether an event key's start is midnight UTC, as all-day events have it (#75): for
     *     History rows whose alarm is no longer planned
     */
    static boolean isAllDayKey(long keyBegin) {
        return keyBegin != 0 && Math.floorMod(keyBegin, DateUtils.DAY_IN_MILLIS) == 0;
    }

    /** @return "Room · Profile · silent", leaving out what is empty. */
    public static String details(Context context, Item item) {
        final StringBuilder text = new StringBuilder();
        append(text, item.location());
        append(text, item.profile());
        switch (item.state()) {
            case STATE_SILENT -> append(text, context.getString(R.string.morning_agenda_silent));
            case STATE_OFF -> append(text, context.getString(R.string.morning_agenda_off));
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
