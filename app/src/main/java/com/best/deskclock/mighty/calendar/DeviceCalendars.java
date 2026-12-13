// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.Manifest;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.text.TextUtils;
import android.provider.CalendarContract;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.utils.LogUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads calendars and events from the system calendar provider. Every Google account that syncs
 * its calendars on the device shows up here, so no Google sign-in is needed in the app.
 */
public final class DeviceCalendars {

    private DeviceCalendars() {
    }

    /**
     * A calendar from the system calendar provider.
     */
    public static final class CalendarInfo {
        public final long id;
        public final String accountName;
        public final String accountType;
        public final String displayName;
        public final int color;
        /** {@code false} for a read-only calendar, such as holidays or a subscribed calendar. */
        public final boolean canWrite;

        CalendarInfo(long id, String accountName, String accountType, String displayName, int color) {
            this(id, accountName, accountType, displayName, color, true);
        }

        public CalendarInfo(long id, String accountName, String accountType, String displayName, int color,
                            boolean canWrite) {
            this.canWrite = canWrite;
            this.id = id;
            this.accountName = accountName == null ? "" : accountName;
            this.accountType = accountType == null ? "" : accountType;
            this.displayName = displayName == null ? "" : displayName;
            this.color = color;
        }

        @NonNull
        @Override
        public String toString() {
            return displayName;
        }
    }

    /**
     * One occurrence of a calendar event.
     */
    public static final class EventInstance {
        public final long eventId;
        /** When the alarm should ring: the start, or the chosen time of day for all-day events. */
        public final long begin;
        public final String title;
        /** One of the {@link CalendarContract.Attendees} ATTENDEE_STATUS values. */
        public final int selfAttendeeStatus;
        /** When the event ends, 0 if unknown or for all-day events. */
        public final long end;
        /** The event's location field, empty if not set. See {@link #placeOf} for booked rooms. */
        public final String location;
        /** The event's description, empty if not set. */
        public final String description;
        /**
         * The occurrence's key, see {@link CalendarAlarmEvent#buildKey}. An all-day event's key
         * has its day (the calendar's start, midnight UTC), not the alarm time: it stays the same
         * when the profile's all-day time or the time zone changes, and is the same for every
         * profile (#75).
         */
        public final String key;

        EventInstance(long eventId, long begin, String title) {
            this(eventId, begin, title, CalendarContract.Attendees.ATTENDEE_STATUS_NONE, 0);
        }

        EventInstance(long eventId, long begin, String title, int selfAttendeeStatus) {
            this(eventId, begin, title, selfAttendeeStatus, 0);
        }

        EventInstance(long eventId, long begin, String title, int selfAttendeeStatus, long end) {
            this(eventId, begin, title, selfAttendeeStatus, end, "", "");
        }

        EventInstance(long eventId, long begin, String title, int selfAttendeeStatus, long end,
                      String location, String description) {
            this(eventId, begin, title, selfAttendeeStatus, end, location, description, begin);
        }

        /** @param keyBegin the start the key is built from, see {@link #key} */
        EventInstance(long eventId, long begin, String title, int selfAttendeeStatus, long end,
                      String location, String description, long keyBegin) {
            this.key = CalendarAlarmEvent.buildKey(eventId, keyBegin);
            this.eventId = eventId;
            this.begin = begin;
            this.title = title == null ? "" : title;
            this.selfAttendeeStatus = selfAttendeeStatus;
            this.end = end;
            this.location = location == null ? "" : location.trim();
            this.description = description == null ? "" : description.trim();
        }
    }

    public static boolean hasPermission(Context context) {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR)
            == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * @return every calendar on the device, sorted by account and name. Empty without permission.
     */
    public static List<CalendarInfo> getCalendars(Context context) {
        final List<CalendarInfo> calendars = readCalendars(context);
        return calendars == null ? new ArrayList<>() : calendars;
    }

    /**
     * @return every calendar on the device, or {@code null} if they could not be read.
     */
    @androidx.annotation.Nullable
    static List<CalendarInfo> readCalendars(Context context) {
        final List<CalendarInfo> result = new ArrayList<>();
        if (!hasPermission(context)) {
            return null;
        }

        final String[] projection = {
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.CALENDAR_COLOR,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL
        };
        final String sort = CalendarContract.Calendars.ACCOUNT_NAME + " ASC, "
            + CalendarContract.Calendars.CALENDAR_DISPLAY_NAME + " ASC";

        try (Cursor c = context.getContentResolver().query(CalendarContract.Calendars.CONTENT_URI,
            projection, null, null, sort)) {
            if (c == null) {
                return null;
            }
            {
                while (c.moveToNext()) {
                    // Unknown access counts as writable.
                    final boolean canWrite = c.isNull(5)
                        || c.getInt(5) >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR;
                    result.add(new CalendarInfo(c.getLong(0), c.getString(1), c.getString(2),
                        c.getString(3), c.getInt(4), canWrite));
                }
            }
        } catch (Exception e) {
            LogUtils.e("DeviceCalendars: could not read calendars", e);
            return null;
        }
        return result;
    }

    /**
     * @return the calendar with the given id, or {@code null} if it no longer exists.
     */
    public static CalendarInfo getCalendar(Context context, long calendarId) {
        for (CalendarInfo info : getCalendars(context)) {
            if (info.id == calendarId) {
                return info;
            }
        }
        return null;
    }

    /**
     * @return {@code true} for a calendar of an Outlook, Microsoft 365 or Exchange account. The
     * app never changes events in these calendars: snoozing doesn't extend
     * them.
     */
    public static boolean isOutlookAccountType(String accountType) {
        if (accountType == null) {
            return false;
        }
        final String type = accountType.toLowerCase(java.util.Locale.ROOT);
        return type.contains("outlook") || type.contains("exchange") || type.contains("microsoft")
            || type.contains("office365");
    }

    /**
     * @return {@code true} if the calendar belongs to an Outlook, Microsoft 365 or Exchange
     * account, see {@link #isOutlookAccountType}. Reads the calendars, so call it off the main thread.
     */
    public static boolean isOutlookCalendar(Context context, long calendarId) {
        final CalendarInfo info = getCalendar(context, calendarId);
        return info != null && isOutlookAccountType(info.accountType);
    }

    /**
     * @return the not cancelled event occurrences of the calendar whose alarm time is strictly
     * after {@code fromMillis} and no later than {@code toMillis}, earliest first. All-day events
     * are included only if {@code allDayMinutes} is a time of day, and then ring at that time.
     */
    public static List<EventInstance> getEventInstances(Context context, long calendarId,
                                                        long fromMillis, long toMillis) {
        return getEventInstances(context, calendarId, fromMillis, toMillis, -1);
    }

    @androidx.annotation.Nullable
    public static List<EventInstance> getEventInstances(Context context, long calendarId,
                                                        long fromMillis, long toMillis, int allDayMinutes) {
        return getEventInstances(context, calendarId, fromMillis, toMillis, allDayMinutes, true);
    }

    /**
     * @param withDescription {@code false} to leave the descriptions empty: invitations can carry
     *                        long ones, and only a description filter needs them (#90)
     */
    @androidx.annotation.Nullable
    public static List<EventInstance> getEventInstances(Context context, long calendarId, long fromMillis,
                                                        long toMillis, int allDayMinutes, boolean withDescription) {
        final List<EventInstance> result = new ArrayList<>();
        if (!hasPermission(context) || calendarId < 0) {
            return result;
        }

        final boolean includeAllDay = allDayMinutes >= 0;
        // All-day events start at midnight UTC, which can be before now even if their alarm isn't.
        final long queryFrom = includeAllDay ? fromMillis - DAY_MS - DAY_MS : fromMillis;
        final Uri.Builder builder = CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(builder, queryFrom);
        ContentUris.appendId(builder, toMillis + (includeAllDay ? DAY_MS : 0));

        final String[] allColumns = {
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.SELF_ATTENDEE_STATUS,
            CalendarContract.Instances.END,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.DESCRIPTION
        };
        // Descriptions of invitations can be long: read only when a filter needs them (#90).
        final String[] projection = withDescription ? allColumns
            : java.util.Arrays.copyOf(allColumns, allColumns.length - 1);
        final String selection = CalendarContract.Instances.CALENDAR_ID + "=? AND "
            + (includeAllDay ? "" : CalendarContract.Instances.ALL_DAY + "=0 AND ")
            + "(" + CalendarContract.Instances.STATUS + " IS NULL OR "
            + CalendarContract.Instances.STATUS + "!=" + CalendarContract.Instances.STATUS_CANCELED + ")";
        final String[] args = {String.valueOf(calendarId)};

        final ContentResolver cr = context.getContentResolver();
        try (Cursor c = cr.query(builder.build(), projection, selection, args,
            CalendarContract.Instances.BEGIN + " ASC")) {
            if (c == null) {
                // The calendar could not be read (for example right after a restart). Unknown is
                // not the same as "no events", so the caller keeps what is scheduled.
                return null;
            }
            {
                final int allDayIndex = c.getColumnIndex(CalendarContract.Instances.ALL_DAY);
                final int statusIndex = c.getColumnIndex(CalendarContract.Instances.SELF_ATTENDEE_STATUS);
                final int endIndex = c.getColumnIndex(CalendarContract.Instances.END);
                final int locationIndex = c.getColumnIndex(CalendarContract.Instances.EVENT_LOCATION);
                final int descriptionIndex = withDescription
                    ? c.getColumnIndex(CalendarContract.Instances.DESCRIPTION) : -1;
                while (c.moveToNext()) {
                    final boolean allDay = allDayIndex >= 0 && c.getInt(allDayIndex) == 1;
                    if (allDay && !includeAllDay) {
                        continue;
                    }
                    final long begin = allDay ? allDayAlarmTime(c.getLong(1), allDayMinutes) : c.getLong(1);
                    // All-day events have no end time to ring at.
                    final long end = allDay || endIndex < 0 || c.isNull(endIndex) ? 0 : c.getLong(endIndex);
                    // Upcoming events, and events already running, which can still ring at their end.
                    if ((begin > fromMillis || end > fromMillis) && begin <= toMillis) {
                        final int status = statusIndex >= 0 && !c.isNull(statusIndex)
                            ? c.getInt(statusIndex) : CalendarContract.Attendees.ATTENDEE_STATUS_NONE;
                        final String location = locationIndex < 0 || c.isNull(locationIndex)
                            ? "" : c.getString(locationIndex);
                        final String description = descriptionIndex < 0 || c.isNull(descriptionIndex)
                            ? "" : c.getString(descriptionIndex);
                        result.add(new EventInstance(c.getLong(0), begin, c.getString(2), status, end,
                            location, description, c.getLong(1)));
                    }
                }
            }
        } catch (Exception e) {
            LogUtils.e("DeviceCalendars: could not read events", e);
            return null;
        }
        java.util.Collections.sort(result, (x, y) -> Long.compare(x.begin, y.begin));
        return dropDeletedEvents(cr, result);
    }

    /**
     * Asks Android to sync the calendar's account (for example Google) with the phone right away,
     * in both directions: changes made here reach Google, and changes made by others, for example
     * in a shared calendar, reach the phone without waiting for the next regular sync.
     *
     * @return {@code true} if a sync was requested.
     */
    public static boolean requestSync(Context context, long calendarId) {
        final ContentResolver cr = context.getContentResolver();
        if (!hasPermission(context)) {
            return false;
        }
        String name = null;
        String type = null;
        try (Cursor c = cr.query(CalendarContract.Calendars.CONTENT_URI, new String[]{
            CalendarContract.Calendars._ID, CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE}, null, null, null)) {
            while (c != null && c.moveToNext()) {
                if (c.getLong(0) == calendarId) {
                    name = c.getString(1);
                    type = c.getString(2);
                    break;
                }
            }
        } catch (RuntimeException e) {
            LogUtils.w("DeviceCalendars: could not read the calendar's account: " + e);
            return false;
        }
        if (TextUtils.isEmpty(name) || TextUtils.isEmpty(type)
            || CalendarContract.ACCOUNT_TYPE_LOCAL.equals(type)) {
            // A calendar only on this phone has nothing to sync.
            return false;
        }
        final android.os.Bundle extras = new android.os.Bundle();
        extras.putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true);
        extras.putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true);
        try {
            ContentResolver.requestSync(new android.accounts.Account(name, type), CalendarContract.AUTHORITY, extras);
        } catch (RuntimeException e) {
            LogUtils.w("DeviceCalendars: could not request a calendar sync: " + e);
            return false;
        }
        return true;
    }

    /**
     * Asks Android to sync the calendars of all switched-on profiles right away, so events that
     * others added or changed in a shared calendar show up soon. Each account is synced once.
     */
    public static void requestSyncForProfiles(Context context) {
        final java.util.Set<Long> done = new java.util.HashSet<>();
        for (com.best.deskclock.provider.CalendarProfile profile
                : com.best.deskclock.provider.CalendarProfile.getProfiles(context.getContentResolver())) {
            if (profile.enabled && profile.calendarId >= 0 && done.add(profile.calendarId)) {
                requestSync(context, profile.calendarId);
            }
        }
    }

    private static final long DAY_MS = 24L * 60 * 60 * 1000;

    /**
     * All-day events start at midnight UTC of their day. The alarm rings on that day at the given
     * local time of day.
     */
    static long allDayAlarmTime(long utcMidnight, int minutesOfDay) {
        // Some calendars keep an all-day event at local midnight instead: its day is the local
        // date then, not the UTC one, which can be the day before (#75).
        final java.util.Calendar utc = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone(
            Math.floorMod(utcMidnight, 86_400_000L) == 0 ? "UTC" : java.util.TimeZone.getDefault().getID()));
        utc.setTimeInMillis(utcMidnight);
        final java.util.Calendar local = java.util.Calendar.getInstance();
        local.clear();
        local.set(utc.get(java.util.Calendar.YEAR), utc.get(java.util.Calendar.MONTH),
            utc.get(java.util.Calendar.DAY_OF_MONTH), minutesOfDay / 60, minutesOfDay % 60, 0);
        return local.getTimeInMillis();
    }

    /**
     * @return the day of an all-day alarm at {@code alarmTime}: midnight UTC of its local date,
     * the reverse of {@link #allDayAlarmTime}. Keys of all-day events stored before #75 have
     * the alarm time; this finds their day.
     */
    static long allDayOf(long alarmTime) {
        final java.util.Calendar local = java.util.Calendar.getInstance();
        local.setTimeInMillis(alarmTime);
        final java.util.Calendar utc = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));
        utc.clear();
        utc.set(local.get(java.util.Calendar.YEAR), local.get(java.util.Calendar.MONTH),
            local.get(java.util.Calendar.DAY_OF_MONTH));
        return utc.getTimeInMillis();
    }

    /**
     * Finds the calendar a profile watches. Android may give the number of a removed calendar to a
     * new one, and a restored backup may carry the number of another calendar of the same account,
     * so the number alone is not enough.
     *
     * @return the calendar, or {@code null} if no calendar can be read right now; a calendar with
     * id {@code -1} if the profile's calendar is not on this phone.
     */
    @androidx.annotation.Nullable
    public static CalendarInfo findProfileCalendar(Context context, long calendarId, String accountName,
                                                   String calendarName) {
        return findProfileCalendar(readCalendars(context), calendarId, accountName, calendarName);
    }

    /**
     * Same, in a list of calendars already read, for example once per calendar check (#90).
     *
     * @param calendars the phone's calendars, {@code null} if they could not be read
     */
    public static CalendarInfo findProfileCalendar(@androidx.annotation.Nullable List<CalendarInfo> calendars,
                                                   long calendarId, String accountName, String calendarName) {
        if (calendars == null) {
            return null;
        }
        CalendarInfo byId = null;
        for (CalendarInfo info : calendars) {
            if (info.id == calendarId
                && (TextUtils.isEmpty(accountName) || accountName.equals(info.accountName))) {
                byId = info;
            }
        }
        if (byId != null && (TextUtils.isEmpty(calendarName) || calendarName.equals(byId.displayName))) {
            return byId;
        }
        if (!TextUtils.isEmpty(calendarName)) {
            for (CalendarInfo info : calendars) {
                if (calendarName.equals(info.displayName)
                    && (TextUtils.isEmpty(accountName) || accountName.equals(info.accountName))) {
                    return info;
                }
            }
        }
        // Same account and number, but the calendar was renamed.
        return byId != null ? byId : MISSING_CALENDAR;
    }

    private static final CalendarInfo MISSING_CALENDAR = new CalendarInfo(-1, "", "", "", 0);

    /**
     * Some calendar apps move an event by deleting it and adding a new one. Until the calendar
     * syncs, the old event is only marked deleted and may still show up as an instance.
     */
    private static List<EventInstance> dropDeletedEvents(ContentResolver cr, List<EventInstance> instances) {
        if (instances.isEmpty()) {
            return instances;
        }
        final java.util.Set<Long> ids = new java.util.HashSet<>();
        for (EventInstance instance : instances) {
            ids.add(instance.eventId);
        }
        final StringBuilder in = new StringBuilder();
        for (Long id : ids) {
            in.append(in.length() == 0 ? "" : ",").append(id);
        }
        final java.util.Set<Long> deleted = new java.util.HashSet<>();
        try (Cursor c = cr.query(CalendarContract.Events.CONTENT_URI,
            new String[] {CalendarContract.Events._ID},
            CalendarContract.Events._ID + " IN (" + in + ") AND " + CalendarContract.Events.DELETED + "=1",
            null, null)) {
            if (c != null) {
                while (c.moveToNext()) {
                    deleted.add(c.getLong(0));
                }
            }
        } catch (Exception e) {
            LogUtils.w("DeviceCalendars: could not check for deleted events: " + e);
            return instances;
        }
        if (deleted.isEmpty()) {
            return instances;
        }
        final List<EventInstance> kept = new ArrayList<>();
        for (EventInstance instance : instances) {
            if (!deleted.contains(instance.eventId)) {
                kept.add(instance);
            }
        }
        return kept;
    }

    /**
     * Description and place of a calendar event, as currently stored in the calendar.
     */
    public record EventDetails(String description, String location) {
    }

    /**
     * @return the end of the event's occurrence that starts at {@code begin}, recurring events
     *     included, or 0 if the calendar no longer has it. Does a provider query, so call it off
     *     the main thread.
     */
    public static long getInstanceEnd(Context context, long eventId, long begin) {
        if (eventId <= 0 || !hasPermission(context)) {
            return 0;
        }
        final android.net.Uri.Builder uri = CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(uri, begin);
        ContentUris.appendId(uri, begin + 1);
        try (Cursor c = context.getContentResolver().query(uri.build(),
            new String[]{CalendarContract.Instances.END},
            CalendarContract.Instances.EVENT_ID + "=? AND " + CalendarContract.Instances.BEGIN + "=?",
            new String[]{String.valueOf(eventId), String.valueOf(begin)}, null)) {
            return c != null && c.moveToFirst() ? c.getLong(0) : 0;
        } catch (Exception e) {
            LogUtils.e("DeviceCalendars: could not read the end of an event", e);
            return 0;
        }
    }

    /**
     * @return the event's description and location (empty strings when not set), or {@code null}
     * if the event can't be read. Does a provider query, so call it off the main thread.
     */
    @androidx.annotation.Nullable
    public static EventDetails getEventDetails(Context context, long eventId) {
        if (eventId < 0 || !hasPermission(context)) {
            return null;
        }
        final String[] projection = {CalendarContract.Events.DESCRIPTION, CalendarContract.Events.EVENT_LOCATION};
        try (Cursor c = context.getContentResolver().query(
            ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId), projection, null, null, null)) {
            if (c == null || !c.moveToFirst()) {
                return null;
            }
            final String description = c.isNull(0) ? "" : c.getString(0).trim();
            String location = c.isNull(1) ? "" : c.getString(1).trim();
            if (location.isEmpty()) {
                location = getRoomAttendees(context, eventId);
            }
            return new EventDetails(description, location);
        } catch (Exception e) {
            LogUtils.e("DeviceCalendars: could not read event details", e);
            return null;
        }
    }

    /**
     * @return where the event takes place: its location, for example the meeting room an Outlook
     * or Exchange calendar puts there, or else the names of the rooms booked for it (attendees of
     * the resource type). Empty when the event has none or can't be read. Does provider queries,
     * so call it off the main thread.
     */
    @NonNull
    public static String getEventLocation(Context context, long eventId) {
        final EventDetails details = getEventDetails(context, eventId);
        return details == null ? "" : details.location();
    }

    /**
     * @return the locations of the given events, by event id. Events without a location are left
     * out. Reads each event once, so call it off the main thread.
     */
    @NonNull
    /**
     * @return the color each event shows in the calendar app: its own color, or its calendar's.
     * Events without a color are left out.
     */
    public static java.util.Map<Long, Integer> getEventColors(Context context, java.util.Collection<Long> eventIds) {
        final java.util.Map<Long, Integer> result = new java.util.HashMap<>();
        if (!hasPermission(context)) {
            return result;
        }
        final String[] projection = {CalendarContract.Events.DISPLAY_COLOR};
        for (Long eventId : new java.util.LinkedHashSet<>(eventIds)) {
            if (eventId == null || eventId < 0) {
                continue;
            }
            try (Cursor c = context.getContentResolver().query(ContentUris.withAppendedId(
                CalendarContract.Events.CONTENT_URI, eventId), projection, null, null, null)) {
                if (c != null && c.moveToFirst() && !c.isNull(0)) {
                    result.put(eventId, c.getInt(0) | 0xFF000000);
                }
            } catch (Exception e) {
                LogUtils.e("DeviceCalendars: could not read the event color", e);
            }
        }
        return result;
    }

    public static java.util.Map<Long, String> getEventLocations(Context context, java.util.Collection<Long> eventIds) {
        final java.util.Map<Long, String> result = new java.util.HashMap<>();
        if (!hasPermission(context)) {
            return result;
        }
        for (Long eventId : new java.util.LinkedHashSet<>(eventIds)) {
            if (eventId == null || eventId < 0) {
                continue;
            }
            final String location = getEventLocation(context, eventId);
            if (!location.isEmpty()) {
                result.put(eventId, location);
            }
        }
        return result;
    }

    /**
     * @return where the event takes place, as the app shows it: its location, or else the rooms
     * booked for it. Reads the rooms only when the location is empty, so call it off the main
     * thread.
     */
    @NonNull
    public static String placeOf(Context context, EventInstance instance) {
        if (!instance.location.isEmpty()) {
            return instance.location;
        }
        return instance.eventId < 0 ? "" : getRoomAttendees(context, instance.eventId);
    }

    /**
     * @return whether the profile's filters match the event occurrence, or {@code null} if that
     * is unknown. The place is read only when the profile has a location filter.
     */
    @androidx.annotation.Nullable
    public static Boolean matches(Context context, CalendarProfile.EventFilter filter, EventInstance instance) {
        // Rooms that can't be read are passed as null: unknown, so an existing alarm is kept.
        if (!filter.usesLocation()) {
            return filter.match(instance.title, "", instance.description);
        }
        if (instance.location.isEmpty() && instance.eventId >= 0) {
            // Reading the booked rooms costs a query per event. The other filters may already
            // decide: a title that fails with "All filters must match", or one that matches
            // without it. Only an open answer needs the rooms (#90).
            final Boolean withoutPlace = filter.match(instance.title, null, instance.description);
            if (withoutPlace != null) {
                return withoutPlace;
            }
            return filter.match(instance.title, readRoomAttendees(context, instance.eventId), instance.description);
        }
        return filter.match(instance.title, instance.location, instance.description);
    }

    /**
     * @return the names of the rooms booked for the event, separated by "; ", or an empty string.
     * Exchange and Outlook list a booked room as an attendee of the resource type.
     */
    @NonNull
    static String getRoomAttendees(Context context, long eventId) {
        final String rooms = readRoomAttendees(context, eventId);
        return rooms == null ? "" : rooms;
    }

    /**
     * @return the names of the rooms booked for the event, separated by "; ", an empty string if
     * none are booked, or {@code null} if they could not be read.
     */
    @androidx.annotation.Nullable
    static String readRoomAttendees(Context context, long eventId) {
        final String[] projection = {CalendarContract.Attendees.ATTENDEE_NAME, CalendarContract.Attendees.ATTENDEE_EMAIL};
        final String selection = CalendarContract.Attendees.EVENT_ID + "=? AND "
            + CalendarContract.Attendees.ATTENDEE_TYPE + "=?";
        final String[] args = {String.valueOf(eventId), String.valueOf(CalendarContract.Attendees.TYPE_RESOURCE)};
        final List<String> rooms = new ArrayList<>();
        try (Cursor c = context.getContentResolver().query(CalendarContract.Attendees.CONTENT_URI,
            projection, selection, args, null)) {
            if (c == null) {
                return null;
            }
            while (c.moveToNext()) {
                String name = c.isNull(0) ? "" : c.getString(0).trim();
                if (name.isEmpty()) {
                    name = c.isNull(1) ? "" : c.getString(1).trim();
                }
                if (!name.isEmpty() && !rooms.contains(name)) {
                    rooms.add(name);
                }
            }
        } catch (Exception e) {
            LogUtils.e("DeviceCalendars: could not read the rooms of an event", e);
            return null;
        }
        return TextUtils.join("; ", rooms);
    }
}
