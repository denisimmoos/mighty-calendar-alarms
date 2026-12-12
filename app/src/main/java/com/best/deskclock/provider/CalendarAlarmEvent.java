// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.provider;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * One upcoming calendar event occurrence matched by a {@link CalendarProfile}, linked to the
 * alarm that was created for it.
 */
public final class CalendarAlarmEvent implements ClockContract.CalendarAlarmEventsColumns {

    public static final long INVALID_ID = -1;

    /**
     * Value of {@link #alarmId} once the event's alarm was used up: it rang and was dismissed, or
     * was dismissed early. The sync then does not create the alarm again.
     */
    public static final long ALARM_CONSUMED = -2;

    /**
     * Event id of the row of a test alarm ("Test profile"): it links the alarm to its profile,
     * so it rings like the profile's alarms, but there is no calendar event behind it. Calendar
     * checks and the lists of a profile's events leave these rows out.
     */
    public static final long TEST_EVENT_ID = -100;

    private static final String[] QUERY_COLUMNS = {
        _ID,
        PROFILE_ID,
        EVENT_KEY,
        EVENT_ID,
        TITLE,
        BEGIN,
        USER_ENABLED,
        ALARM_ID,
        START_ALARM_ID,
        END,
        END_ALARM_ID,
        BEFORE_END_ALARM_ID,
        TASK_LIST_ID,
        TASK_LIST_WHEN
    };

    private static final int ID_INDEX = 0;
    private static final int PROFILE_ID_INDEX = 1;
    private static final int EVENT_KEY_INDEX = 2;
    private static final int EVENT_ID_INDEX = 3;
    private static final int TITLE_INDEX = 4;
    private static final int BEGIN_INDEX = 5;
    private static final int USER_ENABLED_INDEX = 6;
    private static final int ALARM_ID_INDEX = 7;
    private static final int START_ALARM_ID_INDEX = 8;
    private static final int END_INDEX = 9;
    private static final int END_ALARM_ID_INDEX = 10;
    private static final int BEFORE_END_ALARM_ID_INDEX = 11;
    private static final int TASK_LIST_ID_INDEX = 12;
    private static final int TASK_LIST_WHEN_INDEX = 13;

    /** {@link #taskListId}: the alarm shows the profile's task list, if the profile has one. */
    public static final long TASK_LIST_OF_PROFILE = 0;
    /** {@link #taskListId}: no task list for this alarm, not even the profile's. */
    public static final long TASK_LIST_NONE = -1;

    public long id;
    public long profileId;
    public String eventKey;
    public long eventId;
    public String title;
    public long begin;
    public boolean userEnabled;
    /** The alarm at the ring time: the event start, or the offset before it. */
    public long alarmId;
    /**
     * The second alarm at the event start, if the profile rings early and again at the start.
     * Uses the same values as {@link #alarmId}.
     */
    public long startAlarmId;
    /** When the event ends, 0 if unknown or for all-day events. */
    public long end;
    /** The alarm at the end of the event. Uses the same values as {@link #alarmId}. */
    public long endAlarmId;
    /**
     * The alarm a few minutes before the end of the event. Uses the same values as
     * {@link #alarmId}.
     */
    public long beforeEndAlarmId;
    /**
     * The task list of this alarm alone: {@link #TASK_LIST_OF_PROFILE}, {@link #TASK_LIST_NONE}
     * or the id of a list, which then replaces the profile's list for this alarm.
     */
    public long taskListId;
    /** The "When" bits of {@link #taskListId}, like the profile's. */
    public int taskListWhen;

    public CalendarAlarmEvent(long profileId, long eventId, long begin, String title) {
        this.id = INVALID_ID;
        this.profileId = profileId;
        this.eventId = eventId;
        this.begin = begin;
        this.title = title;
        this.eventKey = buildKey(eventId, begin);
        this.userEnabled = true;
        this.alarmId = Alarm.INVALID_ID;
        this.startAlarmId = Alarm.INVALID_ID;
        this.endAlarmId = Alarm.INVALID_ID;
        this.beforeEndAlarmId = Alarm.INVALID_ID;
    }

    public CalendarAlarmEvent(Cursor c) {
        id = c.getLong(ID_INDEX);
        profileId = c.getLong(PROFILE_ID_INDEX);
        eventKey = c.getString(EVENT_KEY_INDEX);
        eventId = c.getLong(EVENT_ID_INDEX);
        title = c.getString(TITLE_INDEX);
        begin = c.getLong(BEGIN_INDEX);
        userEnabled = c.getInt(USER_ENABLED_INDEX) == 1;
        alarmId = c.getLong(ALARM_ID_INDEX);
        startAlarmId = c.getLong(START_ALARM_ID_INDEX);
        end = c.getLong(END_INDEX);
        endAlarmId = c.getLong(END_ALARM_ID_INDEX);
        beforeEndAlarmId = c.getLong(BEFORE_END_ALARM_ID_INDEX);
        taskListId = c.getLong(TASK_LIST_ID_INDEX);
        taskListWhen = c.getInt(TASK_LIST_WHEN_INDEX);
    }

    /** @return {@code true} if the user gave this alarm its own task list, or none */
    public boolean hasOwnTaskList() {
        return taskListId != TASK_LIST_OF_PROFILE;
    }

    /** @return the ids of the event's alarms: early, at the start, at the end and before the end */
    public long[] getAlarmIds() {
        return new long[]{alarmId, startAlarmId, endAlarmId, beforeEndAlarmId};
    }

    /** @return {@code true} for the row of a test alarm, see {@link #TEST_EVENT_ID} */
    public boolean isTest() {
        return eventId == TEST_EVENT_ID;
    }

    /**
     * @return {@code true} if the user dismissed the event's alarm and no alarm is left to ring
     * for it.
     */
    public boolean isDismissed() {
        // A profile may ring only before the end or at the end, then the first alarm never existed.
        return alarmId < 0 && startAlarmId < 0 && endAlarmId < 0 && beforeEndAlarmId < 0
            && (alarmId == ALARM_CONSUMED || startAlarmId == ALARM_CONSUMED
            || endAlarmId == ALARM_CONSUMED || beforeEndAlarmId == ALARM_CONSUMED);
    }

    /**
     * @return {@code true} if the event has started and only its alarm at the end, or the one
     * before the end, is still to come.
     */
    public boolean isRunningWithEndAlarm(long now) {
        return begin <= now && end > now && (endAlarmId >= 0 || beforeEndAlarmId >= 0);
    }

    /**
     * @return {@code true} if the event still has something to show: it is upcoming, or it is
     * running and rings at its end.
     */
    public boolean isUpcoming(long now) {
        return begin > now || isRunningWithEndAlarm(now);
    }

    /**
     * Builds the key of an event occurrence. Recurring events share one event id, so the start
     * time is part of the key. When an event is moved, it gets a new key and a new alarm.
     */
    public static String buildKey(long eventId, long begin) {
        return eventId + "@" + begin;
    }

    public ContentValues createContentValues() {
        final ContentValues values = new ContentValues(QUERY_COLUMNS.length);
        if (id != INVALID_ID) {
            values.put(_ID, id);
        }
        values.put(PROFILE_ID, profileId);
        values.put(EVENT_KEY, eventKey);
        values.put(EVENT_ID, eventId);
        values.put(TITLE, title == null ? "" : title);
        values.put(BEGIN, begin);
        values.put(USER_ENABLED, userEnabled ? 1 : 0);
        values.put(ALARM_ID, alarmId);
        values.put(START_ALARM_ID, startAlarmId);
        values.put(END, end);
        values.put(END_ALARM_ID, endAlarmId);
        values.put(BEFORE_END_ALARM_ID, beforeEndAlarmId);
        values.put(TASK_LIST_ID, taskListId);
        values.put(TASK_LIST_WHEN, taskListWhen);
        return values;
    }

    public static Uri getContentUri(long id) {
        return ContentUris.withAppendedId(CONTENT_URI, id);
    }

    @Nullable
    public static CalendarAlarmEvent getEvent(ContentResolver cr, long id) {
        try (Cursor cursor = cr.query(getContentUri(id), QUERY_COLUMNS, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                return new CalendarAlarmEvent(cursor);
            }
        }
        return null;
    }

    /**
     * @return the calendar events of the given profile, earliest first, without test alarms.
     */
    public static List<CalendarAlarmEvent> getEventsForProfile(ContentResolver cr, long profileId) {
        return query(cr, PROFILE_ID + "=? AND " + EVENT_ID + "!=?",
            new String[]{String.valueOf(profileId), String.valueOf(TEST_EVENT_ID)});
    }

    /** @return the rows of test alarms of all profiles, see {@link #TEST_EVENT_ID} */
    public static List<CalendarAlarmEvent> getTestEvents(ContentResolver cr) {
        return query(cr, EVENT_ID + "=?", new String[]{String.valueOf(TEST_EVENT_ID)});
    }

    public static List<CalendarAlarmEvent> getAllEvents(ContentResolver cr) {
        return query(cr, null, null);
    }

    /**
     * @return the event linked to the given alarm, or {@code null} if the alarm was not created
     * by a calendar profile.
     */
    @Nullable
    public static CalendarAlarmEvent getEventForAlarm(ContentResolver cr, long alarmId) {
        if (alarmId == Alarm.INVALID_ID) {
            return null;
        }
        final String id = String.valueOf(alarmId);
        final List<CalendarAlarmEvent> events = query(cr,
            ALARM_ID + "=? OR " + START_ALARM_ID + "=? OR " + END_ALARM_ID + "=? OR " + BEFORE_END_ALARM_ID + "=?",
            new String[]{id, id, id, id});
        return events.isEmpty() ? null : events.get(0);
    }

    private static List<CalendarAlarmEvent> query(ContentResolver cr, String selection, String[] args) {
        final List<CalendarAlarmEvent> result = new ArrayList<>();
        try (Cursor cursor = cr.query(CONTENT_URI, QUERY_COLUMNS, selection, args, BEGIN + " ASC")) {
            if (cursor != null) {
                while (cursor.moveToNext()) {
                    result.add(new CalendarAlarmEvent(cursor));
                }
            }
        }
        return result;
    }

    /**
     * Inserts the row, or replaces the existing row with the same profile and event key.
     */
    public void save(ContentResolver cr) {
        if (id == INVALID_ID) {
            final Uri uri = cr.insert(CONTENT_URI, createContentValues());
            id = ContentUris.parseId(uri);
        } else {
            cr.update(getContentUri(id), createContentValues(), null, null);
        }
    }

    public void delete(ContentResolver cr) {
        if (id != INVALID_ID) {
            cr.delete(getContentUri(id), null, null);
        }
    }

    public static void deleteEventsForProfile(ContentResolver cr, long profileId) {
        cr.delete(CONTENT_URI, PROFILE_ID + "=?", new String[]{String.valueOf(profileId)});
    }

    /**
     * SQL selection that leaves out alarms created by calendar profiles. Use it on queries of the
     * alarms table, or of the alarms joined with instances, where calendar alarms must not show.
     */
    public static String buildExcludeCalendarAlarmsSelection(String alarmIdColumn) {
        return "(" + alarmIdColumn + " NOT IN (SELECT " + ALARM_ID + " FROM "
            + ClockDatabaseHelper.CALENDAR_ALARM_EVENTS_TABLE_NAME + ") AND "
            + alarmIdColumn + " NOT IN (SELECT " + START_ALARM_ID + " FROM "
            + ClockDatabaseHelper.CALENDAR_ALARM_EVENTS_TABLE_NAME + ") AND "
            + alarmIdColumn + " NOT IN (SELECT " + END_ALARM_ID + " FROM "
            + ClockDatabaseHelper.CALENDAR_ALARM_EVENTS_TABLE_NAME + ") AND "
            + alarmIdColumn + " NOT IN (SELECT " + BEFORE_END_ALARM_ID + " FROM "
            + ClockDatabaseHelper.CALENDAR_ALARM_EVENTS_TABLE_NAME + "))";
    }

    @NonNull
    @Override
    public String toString() {
        return "CalendarAlarmEvent{id=" + id + ", profileId=" + profileId + ", key='" + eventKey
            + "', begin=" + begin + ", userEnabled=" + userEnabled + ", alarmId=" + alarmId + ", startAlarmId=" + startAlarmId
            + ", end=" + end + ", endAlarmId=" + endAlarmId + ", beforeEndAlarmId=" + beforeEndAlarmId + "}";
    }
}
