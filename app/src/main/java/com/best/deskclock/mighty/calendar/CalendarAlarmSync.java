// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;

import androidx.annotation.Nullable;

import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.Weekdays;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.RingtoneUtils;
import com.best.deskclock.utils.WidgetUtils;

import java.util.Calendar;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Turns matching calendar events into alarms.
 *
 * <p>For every profile, the events of its calendar in the next {@link CalendarProfile#lookaheadDays} days are
 * matched against the profile's title regex. Each match gets a row in the calendar alarm events
 * table and, while the profile and the event are switched on, a one-time alarm at the event's
 * start time. The alarm goes through the app's normal alarm pipeline, so the fullscreen alarm,
 * snooze and auto silence all work as for any other alarm.</p>
 *
 * <p>Alarms that are ringing or snoozed are never changed or removed by a sync.</p>
 */
public final class CalendarAlarmSync {

    /**
     * An event that shows up in the calendar only after its start (it was added late, or its
     * account synced late) still rings if it started at most this long ago.
     */
    static final long LATE_ARRIVAL_GRACE_MS = TimeUnit.MINUTES.toMillis(10);

    /** Device state of the checks, not settings: when each profile was last checked while on. */
    private static final String STATE_PREFS = "calendar_alarm_sync_state";
    private static final String PROFILE_CHECK_PREFIX = "p";

    /** How long rows of past events are kept, so a missed alarm notification stays visible. */
    private static final long PAST_EVENT_RETENTION_MS = TimeUnit.HOURS.toMillis(12);

    private static final Object LOCK = new Object();

    /** Length of the escalation from quiet to full strength, in seconds. */
    public static final int ESCALATION_SECONDS = 60;
    /** Shortest escalation, used when the maximum ring time is very short. */
    public static final int MIN_ESCALATION_SECONDS = 10;

    /** When the calendar was last read successfully, in milliseconds since the epoch. */
    // Stored name from before the feature was called "Calendar Alarm"; kept so existing data still works.
    public static final String KEY_LAST_CHECK = "key_calendar_alarm_last_check";

    /**
     * Calendar checks run on their own thread, so a slow calendar or a bad regex never holds up
     * the rest of the app.
     */
    public static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();

    /**
     * The app's alarms and alarm instances as they were when the running calendar check started,
     * so an event whose alarm needs no change costs no database lookups. Only used while the
     * check holds {@link #LOCK}; {@code null} otherwise.
     */
    @Nullable
    private static Snapshot sSnapshot;

    /**
     * The running check stored another title, start or end of an event, which the widgets show
     * (#138). Guarded by {@link #LOCK}.
     */
    private static boolean sShownEventChanged;

    private CalendarAlarmSync() {
    }

    /**
     * Brings the calendar alarms of every profile up to date. Must not run on the main thread.
     * Never throws: a failure is logged so a background sync can never crash the app.
     *
     * @return {@code false} if the check or the check of a profile failed (#101)
     */
    public static boolean syncAll(Context context) {
        return syncAll(context, CalendarAlarmLog.TRIGGER_OTHER);
    }

    /**
     * Same, and says in the alarm log why the check ran.
     *
     * @param trigger one of the TRIGGER_ constants of {@link CalendarAlarmLog}
     * @return {@code false} if the check or the check of a profile failed; it is in the alarm log
     */
    public static boolean syncAll(Context context, String trigger) {
        synchronized (LOCK) {
            // The alarms this check sets or removes update the widgets once, at the end (#86).
            AlarmStateManager.beginBatch();
            try {
                return syncAllLocked(context.getApplicationContext(), trigger);
            } catch (Throwable e) {
                LogUtils.e("CalendarAlarmSync: sync failed", e);
                CalendarAlarmLog.recordCheckFailed(context.getApplicationContext(), null);
                return false;
            } finally {
                try {
                    AlarmStateManager.endBatch(context.getApplicationContext());
                } catch (Throwable e) {
                    LogUtils.e("CalendarAlarmSync: could not update the next alarm", e);
                }
            }
        }
    }

    private static void syncAllLocked(Context appContext) {
        syncAllLocked(appContext, CalendarAlarmLog.TRIGGER_OTHER);
    }

    /** @return {@code false} if the check of a profile failed */
    private static boolean syncAllLocked(Context appContext, String trigger) {
        final ContentResolver cr = appContext.getContentResolver();
        final long now = System.currentTimeMillis();
        final boolean canReadCalendar = DeviceCalendars.hasPermission(appContext);

        final List<CalendarProfile> profiles = CalendarProfile.getProfiles(cr);
        // Profiles switched off until now are on again, and this check sets their alarms.
        try {
            CalendarProfilePause.resumeDue(appContext, profiles, now);
        } catch (Throwable e) {
            LogUtils.e("CalendarAlarmSync: could not end a pause", e);
        }
        final Set<Long> profileIds = new HashSet<>();
        // An event matched by several profiles gets one alarm, from the first profile in the list.
        final Set<String> claimedKeys = new HashSet<>();
        // Several profiles can watch the same calendar: read it once, as far ahead as the
        // profile that looks furthest.
        final CalendarReader reader = new CalendarReader(appContext, now, profiles);
        sShownEventChanged = false;
        sSnapshot = Snapshot.load(cr);
        // The alarms before the check, to tell the alarm log what it changed.
        final Map<Long, Alarm> before = sSnapshot == null ? null : new HashMap<>(sSnapshot.mAlarms);
        boolean allChecked = true;
        try {
            for (CalendarProfile profile : profiles) {
                profileIds.add(profile.id);
                try {
                    syncProfile(appContext, profile, now, canReadCalendar, claimedKeys, reader);
                } catch (Throwable e) {
                    LogUtils.e("CalendarAlarmSync: failed to sync profile " + profile.id, e);
                    CalendarAlarmLog.recordCheckFailed(appContext, profile);
                    allChecked = false;
                }
            }
        } finally {
            sSnapshot = null;
        }

        if (sShownEventChanged) {
            // Changed alarms ask for the same refresh: together they get one.
            AlarmStateManager.updateNextAlarm(appContext);
        }

        CalendarAlarmStatus.update(appContext, canReadCalendar, !profiles.isEmpty(), now);
        // Empty widgets with statistics say when the calendar was checked (#113).
        WidgetStats.afterCheck(appContext);

        // Clean up alarms and rows left behind by deleted profiles, ringing ones included.
        for (CalendarAlarmEvent event : CalendarAlarmEvent.getAllEvents(cr)) {
            if (!profileIds.contains(event.profileId)) {
                deleteEventAndAlarm(appContext, event);
            }
        }
        CalendarProfileTester.removeFinished(appContext);
        pruneProfileChecks(appContext, profileIds);
        CalendarAlarmTimes.prune(appContext);
        CalendarAlarmFallback.prune(appContext);

        // A Wi-Fi condition switched on or changed doesn't touch the alarms themselves, so plan
        // the scan before the next such alarm here too.
        CalendarWifiPrescan.schedule(appContext);
        // Wake up when the next pause ends, also after a restart or a restore.
        CalendarProfilePause.schedule(appContext, profiles);
        // Focus follows the stored events: a moved, shortened or deleted event changes it now.
        CalendarFocus.update(appContext, profiles);

        if (before != null) {
            logChanges(appContext, trigger, before, canReadCalendar, !profiles.isEmpty());
        }
        return allChecked;
    }

    /**
     * Writes a calendar check to the alarm log if it added, changed or removed alarms, or if it
     * could not read the calendars; every check if the user asked for that.
     */
    private static void logChanges(Context context, String trigger, Map<Long, Alarm> before,
                                   boolean canReadCalendar, boolean hasProfiles) {
        try {
            int added = 0;
            int changed = 0;
            final Set<Long> left = new HashSet<>(before.keySet());
            for (Alarm alarm : Alarm.getAlarms(context.getContentResolver(), null)) {
                final Alarm old = before.get(alarm.id);
                left.remove(alarm.id);
                if (old == null) {
                    added++;
                } else if (old.enabled != alarm.enabled || old.year != alarm.year || old.month != alarm.month
                    || old.day != alarm.day || old.hour != alarm.hour || old.minutes != alarm.minutes) {
                    changed++;
                }
            }
            CalendarAlarmLog.recordCheck(context, trigger, added, changed, left.size(),
                hasProfiles && !canReadCalendar);
        } catch (Throwable e) {
            LogUtils.e("CalendarAlarmSync: could not log the check", e);
        }
    }

    /**
     * Deletes the event row and its alarm, stopping the alarm if it is ringing. A failure to stop
     * the alarm never keeps the row, so a deleted profile cannot come back.
     */
    static void deleteEventAndAlarm(Context context, CalendarAlarmEvent event) {
        final ContentResolver cr = context.getContentResolver();
        for (long alarmId : event.getAlarmIds()) {
            try {
                if (alarmExists(cr, alarmId)) {
                    deleteAlarm(context, alarmId);
                }
            } catch (Throwable e) {
                LogUtils.e("CalendarAlarmSync: could not stop alarm " + alarmId, e);
                try {
                    // At least remove the alarm itself so it can't ring any more.
                    for (AlarmInstance instance : AlarmInstance.getInstancesByAlarmId(cr, alarmId)) {
                        AlarmInstance.deleteInstance(cr, instance.mId);
                        CalendarAlarmTimes.forget(context, instance.mId);
                    }
                    Alarm.deleteAlarm(cr, alarmId);
                } catch (Throwable ignored) {
                    // Nothing more can be done here.
                }
            }
        }
        event.delete(cr);
    }

    /**
     * Brings the calendar alarms of one profile up to date. Must not run on the main thread.
     */
    public static void syncProfile(Context context, long profileId) {
        // Profiles can share events, so one profile's change can affect another. Check them all.
        syncAll(context);
    }

    /**
     * Deletes a profile together with its alarms. Must not run on the main thread.
     */
    public static void deleteProfile(Context context, long profileId) {
        deleteProfile(context, profileId, true);
    }

    /**
     * Runs the task while no calendar check can run, for changes made of several steps.
     */
    static void runExclusive(Runnable task) {
        synchronized (LOCK) {
            task.run();
        }
    }

    /**
     * @param resync {@code false} to skip the calendar check afterwards, when the caller runs one
     */
    static void deleteProfile(Context context, long profileId, boolean resync) {
        synchronized (LOCK) {
            try {
                final Context appContext = context.getApplicationContext();
                final ContentResolver cr = appContext.getContentResolver();
                // Its alarm log entries stay, under the profile's name.
                CalendarAlarmLog.detachProfile(appContext, profileId);
                // The profile goes first, so it is gone even if stopping an alarm fails.
                CalendarProfile.deleteProfile(cr, profileId);
                final List<CalendarAlarmEvent> events = CalendarAlarmEvent.getEventsForProfile(cr, profileId);
                for (CalendarAlarmEvent test : CalendarAlarmEvent.getTestEvents(cr)) {
                    if (test.profileId == profileId) {
                        events.add(test);
                    }
                }
                for (CalendarAlarmEvent event : events) {
                    // Also stops an alarm that is ringing or snoozed right now.
                    deleteEventAndAlarm(appContext, event);
                }
                // Another profile may match the same events and now gets their alarms.
                if (resync) {
                    syncAllLocked(appContext);
                }
            } catch (Throwable e) {
                LogUtils.e("CalendarAlarmSync: failed to delete profile " + profileId, e);
            }
        }
    }

    /**
     * Moves a profile to Settings > Deleted profiles: it is switched off, its alarms are removed
     * (also one ringing or snoozed right now), and another profile matching the same events gets
     * them. Its settings, history and place in backups stay until it is deleted permanently.
     * Must not run on the main thread.
     */
    public static void moveToDeleted(Context context, long profileId) {
        synchronized (LOCK) {
            try {
                final Context appContext = context.getApplicationContext();
                final ContentResolver cr = appContext.getContentResolver();
                final CalendarProfile profile = CalendarProfile.getProfileOrDeleted(cr, profileId);
                if (profile == null) {
                    return;
                }
                // Already marked when deleted from its settings, so it left the lists at once.
                CalendarProfile.markDeleted(cr, profileId, System.currentTimeMillis());
                removeEventsAndAlarms(appContext, profileId);
                // Over the number of deleted profiles to keep, the oldest are deleted permanently.
                DeletedProfiles.trim(appContext);
                syncAllLocked(appContext);
            } catch (Throwable e) {
                LogUtils.e("CalendarAlarmSync: failed to move profile " + profileId + " to deleted", e);
            }
        }
    }

    /**
     * Brings a deleted profile back to the end of the Calendar tab, switched off so it doesn't ring
     * by surprise. Must not run on the main thread.
     */
    public static void restoreDeleted(Context context, long profileId) {
        synchronized (LOCK) {
            try {
                final Context appContext = context.getApplicationContext();
                final ContentResolver cr = appContext.getContentResolver();
                final CalendarProfile profile = CalendarProfile.getProfileOrDeleted(cr, profileId);
                if (profile == null || !profile.isDeleted()) {
                    return;
                }
                final List<Long> order = new java.util.ArrayList<>();
                for (CalendarProfile other : CalendarProfile.getProfiles(cr)) {
                    order.add(other.id);
                }
                order.add(profileId);
                CalendarProfile.markRestored(cr, profileId);
                CalendarProfile.saveOrder(cr, order);
                // Events that started while it was deleted don't ring late once it is switched on.
                markProfileChecked(appContext, profileId, System.currentTimeMillis());
                syncAllLocked(appContext);
            } catch (Throwable e) {
                LogUtils.e("CalendarAlarmSync: failed to restore profile " + profileId, e);
            }
        }
    }

    /**
     * Deletes a profile in Settings > Deleted profiles for good, its alarm log entries included.
     * Must not run on the main thread.
     */
    public static void deletePermanently(Context context, long profileId) {
        synchronized (LOCK) {
            final Context appContext = context.getApplicationContext();
            final CalendarProfile profile = CalendarProfile.getProfileOrDeleted(appContext.getContentResolver(), profileId);
            if (profile == null || !profile.isDeleted()) {
                return;
            }
            CalendarAlarmLog.deleteProfileEntries(appContext, profileId);
            // It has no alarms left, so no calendar check is needed.
            deleteProfile(appContext, profileId, false);
        }
    }


    /** Removes the profile's events and their alarms, also one ringing or snoozed right now. */
    private static void removeEventsAndAlarms(Context appContext, long profileId) {
        final ContentResolver cr = appContext.getContentResolver();
        final List<CalendarAlarmEvent> events = CalendarAlarmEvent.getEventsForProfile(cr, profileId);
        for (CalendarAlarmEvent test : CalendarAlarmEvent.getTestEvents(cr)) {
            if (test.profileId == profileId) {
                events.add(test);
            }
        }
        for (CalendarAlarmEvent event : events) {
            deleteEventAndAlarm(appContext, event);
        }
    }

    /**
     * Forgets all profiles and their events, for the app reset. The alarms themselves are deleted
     * by the caller. Must not run on the main thread.
     */
    public static void deleteAllProfiles(Context context) {
        synchronized (LOCK) {
            final ContentResolver cr = context.getContentResolver();
            final Set<Long> profileIds = new HashSet<>();
            for (CalendarProfile profile : CalendarProfile.getProfilesAndDeleted(cr)) {
                profileIds.add(profile.id);
            }
            for (CalendarAlarmEvent event : CalendarAlarmEvent.getAllEvents(cr)) {
                profileIds.add(event.profileId);
            }
            for (Long profileId : profileIds) {
                // Events first, so deleting the alarms afterwards doesn't mark them as dismissed.
                CalendarAlarmEvent.deleteEventsForProfile(cr, profileId);
                CalendarProfile.deleteProfile(cr, profileId);
            }
        }
    }

    /**
     * A task list was deleted: alarms that had it as their own follow their profile again. Must
     * not run on the main thread.
     */
    public static void clearEventTaskList(Context context, long taskListId) {
        if (taskListId <= 0) {
            return;
        }
        synchronized (LOCK) {
            final ContentValues values = new ContentValues(2);
            values.put(CalendarAlarmEvent.TASK_LIST_ID, CalendarAlarmEvent.TASK_LIST_OF_PROFILE);
            values.put(CalendarAlarmEvent.TASK_LIST_WHEN, 0);
            context.getContentResolver().update(CalendarAlarmEvent.CONTENT_URI, values,
                CalendarAlarmEvent.TASK_LIST_ID + "=?", new String[]{String.valueOf(taskListId)});
        }
    }

    /**
     * Gives the alarm of a single event its own task list, none, or the profile's again
     * ({@link CalendarAlarmEvent#TASK_LIST_OF_PROFILE}). Must not run on the main thread.
     */
    public static void setEventTaskList(Context context, long eventRowId, long taskListId, int when) {
        synchronized (LOCK) {
            final ContentResolver cr = context.getContentResolver();
            final CalendarAlarmEvent event = CalendarAlarmEvent.getEvent(cr, eventRowId);
            if (event == null) {
                return;
            }
            event.taskListId = taskListId;
            event.taskListWhen = taskListId > 0 ? when : 0;
            event.save(cr);
        }
    }

    /**
     * Switches the alarm of a single event on or off. Must not run on the main thread.
     */
    public static void setEventEnabled(Context context, long eventRowId, boolean enabled) {
        synchronized (LOCK) {
            try {
                final Context appContext = context.getApplicationContext();
                final ContentResolver cr = appContext.getContentResolver();
                final CalendarAlarmEvent event = CalendarAlarmEvent.getEvent(cr, eventRowId);
                if (event == null) {
                    return;
                }
                final CalendarProfile profile = CalendarProfile.getProfile(cr, event.profileId);
                if (profile == null) {
                    return;
                }
                event.userEnabled = enabled;
                // Switching an alarm off also stops it if it is ringing or snoozed right now.
                reconcileAlarms(appContext, profile, event, profile.enabled && enabled, true, !enabled);
                event.save(cr);
                // The widgets and the morning agenda show the saved switch; switching an alarm
                // of the past on plans no new alarm, so nothing else would refresh them.
                refreshViews(appContext);
            } catch (Throwable e) {
                LogUtils.e("CalendarAlarmSync: failed to switch event " + eventRowId, e);
            }
        }
    }

    /** Shows the calendar alarms as saved now in the widgets and the morning agenda. */
    private static void refreshViews(Context context) {
        AppExecutors.getMainThread().post(() -> WidgetUtils.updateAllDigitalWidgets(context));
    }

    private static void syncProfile(Context context, CalendarProfile profile, long now, boolean canReadCalendar,
                                    Set<String> claimedKeys, CalendarReader reader) {
        final ContentResolver cr = context.getContentResolver();
        final List<CalendarAlarmEvent> existing = CalendarAlarmEvent.getEventsForProfile(cr, profile.id);

        if (!profile.enabled) {
            silenceProfile(context, existing, now);
        }

        if (!canReadCalendar) {
            // Without calendar access, nothing can be checked. Keep what is already scheduled.
            LogUtils.w("CalendarAlarmSync: no calendar permission, profile " + profile.id + " not synced");
            keepClaims(existing, profile, claimedKeys);
            return;
        }

        final Map<String, CalendarAlarmEvent> existingByKey = new HashMap<>();
        for (CalendarAlarmEvent event : existing) {
            existingByKey.put(event.eventKey, event);
        }
        // When this profile was last checked while on: an event that started after that and
        // shows up only now arrived late.
        final long previousCheck = getProfileCheck(context, profile.id);

        final CalendarProfile.EventFilter filter = profile.compileFilter();
        final long until = now + profile.getLookaheadMillis();
        // A removed calendar, or a new calendar that got the number of a removed one, has no
        // events for this profile.
        final DeviceCalendars.CalendarInfo calendar = DeviceCalendars.findProfileCalendar(reader.calendars(),
            profile.calendarId, profile.accountName, profile.calendarName);
        if (calendar != null && calendar.id >= 0
            && (calendar.id != profile.calendarId || !calendar.displayName.equals(profile.calendarName))) {
            // The calendar got another number (for example after a restore) or was renamed.
            LogUtils.i("CalendarAlarmSync: profile " + profile.id + " now watches calendar " + calendar.id);
            profile.calendarId = calendar.id;
            profile.calendarName = calendar.displayName;
            profile.updateCalendar(context.getContentResolver());
        }
        final List<DeviceCalendars.EventInstance> instances = calendar != null && calendar.id < 0
            ? new java.util.ArrayList<>()
            : reader.read(profile.calendarId, profile.allDayMinutes, until, profile.usesDescriptionFilter());
        if (calendar == null || instances == null) {
            // The calendar could not be read right now. Keep what is scheduled and try again later.
            LogUtils.w("CalendarAlarmSync: calendar of profile " + profile.id + " could not be read");
            keepClaims(existing, profile, claimedKeys);
            return;
        }

        adoptOldAllDayKeys(context, instances, existingByKey);

        final Set<String> matchedKeys = new HashSet<>();
        final List<DeviceCalendars.EventInstance> matched = new java.util.ArrayList<>();
        final Map<Long, Integer> matchesPerEvent = new HashMap<>();
        for (DeviceCalendars.EventInstance instance : instances) {
            final String key = instance.key;
            if (claimedKeys.contains(key)) {
                // An earlier profile already rings for this event; no need to read its rooms.
                continue;
            }
            if (CalendarEventStartMover.isOldStartOfMovedEvent(context, key, existingByKey, now)) {
                // The app moved this event's start on a snooze; the calendar still lists the old
                // start for now. Its alarm is the snoozed one: no second alarm at the old time.
                continue;
            }
            final Boolean titleMatch = DeviceCalendars.matches(context, filter, instance);
            if (titleMatch == null) {
                // A regex gave up on this event, so whether it matches is unknown: keep the
                // event's alarm as it is instead of removing it.
                if (existingByKey.containsKey(key) && !claimedKeys.contains(key)) {
                    matchedKeys.add(key);
                    if (profile.enabled) {
                        claimedKeys.add(key);
                    }
                }
                continue;
            }
            if (!titleMatch || isSkipped(profile, instance)) {
                continue;
            }
            if (claimedKeys.contains(key)) {
                // An earlier profile already rings for this event.
                continue;
            }
            matchedKeys.add(key);
            matched.add(instance);
            final Integer count = matchesPerEvent.get(instance.eventId);
            matchesPerEvent.put(instance.eventId, count == null ? 1 : count + 1);
        }

        // Remember alarms the user switched off, so they stay off if their event is moved.
        final Set<Long> switchedOffEvents = new HashSet<>();
        // Same for a task list the user gave a single alarm.
        final java.util.Map<Long, CalendarAlarmEvent> ownTaskLists = new java.util.HashMap<>();
        for (CalendarAlarmEvent event : existing) {
            if (matchedKeys.contains(event.eventKey)) {
                continue;
            }
            if (!event.userEnabled) {
                switchedOffEvents.add(event.eventId);
            }
            if (event.hasOwnTaskList()) {
                ownTaskLists.put(event.eventId, event);
            }
        }

        // Remove stale rows first, so one failing event can never leave an old alarm behind.
        final Set<Long> matchedEventIds = new HashSet<>();
        for (DeviceCalendars.EventInstance instance : matched) {
            matchedEventIds.add(instance.eventId);
        }
        for (CalendarAlarmEvent event : existing) {
            if (matchedKeys.contains(event.eventKey)) {
                continue;
            }
            try {
                if (CalendarEventStartMover.keepsMovedStart(context, event, now)) {
                    // Its snoozed alarm at the start moved it; the calendar doesn't list the new
                    // start yet. It stays until the calendar catches up or the alarm is done, and
                    // its other alarms follow the times the app gave it (an end moved with a
                    // start that passed it). The snoozed alarm itself is never touched.
                    final ContentValues before = event.createContentValues();
                    reconcileAlarms(context, profile, event, profile.enabled && event.userEnabled, false, false);
                    if (!before.equals(event.createContentValues())) {
                        keepConsumedFromDatabase(cr, event, before);
                        event.save(cr);
                    }
                    continue;
                }
                if (event.begin > now) {
                    // The event was deleted, moved, renamed so it no longer matches, or the profile
                    // now points to another calendar or regex.
                    removeChangedEvent(context, event);
                } else if (Math.max(event.begin, event.end) < now - PAST_EVENT_RETENTION_MS
                    || (!alarmExists(cr, event.alarmId) && !alarmExists(cr, event.startAlarmId)
                    && !alarmExists(cr, event.endAlarmId) && !alarmExists(cr, event.beforeEndAlarmId))) {
                    logSwitchedOff(context, profile, event);
                    removeEvent(context, event, false);
                } else if (!matchedEventIds.contains(event.eventId)
                    && CalendarEventExtender.keepsExtendedEnd(context, event, now)) {
                    // Its snoozed alarm at the end extended it, and the calendar doesn't list
                    // it with the new end yet: it stays, with its alarm, until the calendar
                    // catches up or the alarm is done.
                    continue;
                } else if (event.end > now) {
                    // A running event. The calendar still lists running events, so if this one is
                    // missing it was moved, deleted or no longer matches: its old row and alarm at
                    // the end go (a moved event gets a new row). Before, they stayed, so a moved
                    // event showed up several times and rang at each old end time.
                    removeChangedEvent(context, event);
                }
            } catch (Throwable e) {
                LogUtils.e("CalendarAlarmSync: failed to remove " + event, e);
            }
        }

        for (DeviceCalendars.EventInstance instance : matched) {
            try {
                final String key = instance.key;
                CalendarAlarmEvent event = existingByKey.get(key);
                final ContentValues before = event == null ? null : event.createContentValues();
                if (event == null) {
                    event = new CalendarAlarmEvent(profile.id, instance.eventId, instance.begin, instance.title);
                    event.eventKey = key;
                    // A moved event that is not repeating keeps its switched off alarm and the
                    // task list the user gave it.
                    if (Integer.valueOf(1).equals(matchesPerEvent.get(instance.eventId))) {
                        if (switchedOffEvents.contains(instance.eventId)) {
                            event.userEnabled = false;
                        }
                        final CalendarAlarmEvent moved = ownTaskLists.get(instance.eventId);
                        if (moved != null) {
                            event.taskListId = moved.taskListId;
                            event.taskListWhen = moved.taskListWhen;
                        }
                    }
                } else {
                    event.title = instance.title;
                    // Same key, other time: an all-day event after a change of the profile's
                    // all-day time or of the time zone. Its alarm moves; one that was dismissed
                    // stays dismissed (#75).
                    event.begin = instance.begin;
                }
                event.end = instance.end;
                if (CalendarEventExtender.keepsExtendedEnd(context, event, now)) {
                    // Extended by its snoozed alarm at the end; the calendar still says the old
                    // end. The list and the alarm keep the new one.
                    event.end = CalendarEventExtender.extendedEnd(context, event.eventKey);
                }

                final boolean armed = profile.enabled && event.userEnabled;
                final boolean arrivedLate = before == null && armed && previousCheck > 0
                    && instance.begin > previousCheck && instance.begin <= now
                    && !CalendarAlarmLog.hasEntryForEvent(cr, profile.id, key);
                final boolean ringsLate = arrivedLate && now - instance.begin <= LATE_ARRIVAL_GRACE_MS;
                reconcileAlarms(context, profile, event, armed, false, false, ringsLate);
                // Most checks change nothing: write only what changed, which also spares the
                // screens that follow the table a reload.
                if (before == null || !before.equals(event.createContentValues())) {
                    if (before != null) {
                        keepConsumedFromDatabase(cr, event, before);
                    }
                    event.save(cr);
                    sShownEventChanged |= before != null && isShownDifferently(before, event);
                }
                if (arrivedLate && !ringsLate) {
                    CalendarAlarmLog.recordSkippedIfNothingLogged(context, profile, event,
                        CalendarAlarmLog.SKIP_ARRIVED_LATE);
                }
                if (profile.enabled) {
                    // Also when the user switched this alarm off: it stays off, and no later
                    // profile that matches the same event takes it over.
                    claimedKeys.add(key);
                }
            } catch (Throwable e) {
                LogUtils.e("CalendarAlarmSync: failed to update event " + instance.eventId, e);
            }
        }
        if (profile.enabled) {
            setProfileCheck(context, profile.id, now);
        }
    }

    /** @return {@code true} if a widget or list shows the event another way than before */
    private static boolean isShownDifferently(ContentValues before, CalendarAlarmEvent event) {
        final ContentValues after = event.createContentValues();
        for (String column : new String[]{CalendarAlarmEvent.TITLE, CalendarAlarmEvent.BEGIN, CalendarAlarmEvent.END}) {
            if (!java.util.Objects.equals(before.get(column), after.get(column))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Rows of all-day events stored before #75 have the alarm time in their key. Gives each the
     * key of its day, with its log entries, so it keeps its state (dismissed, switched off) and
     * no second alarm comes for the same day.
     */
    private static void adoptOldAllDayKeys(Context context, List<DeviceCalendars.EventInstance> instances,
                                           Map<String, CalendarAlarmEvent> existingByKey) {
        Map<String, CalendarAlarmEvent> byDay = null;
        for (DeviceCalendars.EventInstance instance : instances) {
            if (instance.end > 0 || existingByKey.containsKey(instance.key)) {
                continue;
            }
            if (byDay == null) {
                byDay = new HashMap<>();
                for (CalendarAlarmEvent event : existingByKey.values()) {
                    if (CalendarAlarmInfo.isAllDay(event) && !event.isTest()
                        && event.eventKey.equals(CalendarAlarmEvent.buildKey(event.eventId, event.begin))) {
                        byDay.put(CalendarAlarmEvent.buildKey(event.eventId,
                            DeviceCalendars.allDayOf(event.begin)), event);
                    }
                }
            }
            final CalendarAlarmEvent event = byDay.remove(instance.key);
            if (event == null || existingByKey.containsKey(instance.key)) {
                continue;
            }
            try {
                final String oldKey = event.eventKey;
                event.eventKey = instance.key;
                event.save(context.getContentResolver());
                existingByKey.remove(oldKey);
                existingByKey.put(instance.key, event);
                CalendarAlarmLog.renameEventKey(context.getContentResolver(), event.profileId, oldKey, instance.key);
                CalendarAlarmFallback.renameEventKey(context, oldKey, instance.key);
            } catch (Throwable e) {
                LogUtils.e("CalendarAlarmSync: could not give " + event + " the key of its day", e);
            }
        }
    }

    private static long getProfileCheck(Context context, long profileId) {
        try {
            return com.best.deskclock.DeskClockApplication.getDeviceSharedPreferences(context, STATE_PREFS)
                .getLong(PROFILE_CHECK_PREFIX + profileId, 0);
        } catch (Exception e) {
            return 0;
        }
    }

    /**
     * A profile switched on after a pause: events that started during the pause did not arrive
     * late, they fell into the pause. Counting the profile as checked now keeps them quiet.
     */
    static void markProfileChecked(Context context, long profileId, long time) {
        setProfileCheck(context, profileId, time);
    }

    private static void setProfileCheck(Context context, long profileId, long time) {
        try {
            com.best.deskclock.DeskClockApplication.getDeviceSharedPreferences(context, STATE_PREFS).edit()
                .putLong(PROFILE_CHECK_PREFIX + profileId, time).apply();
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmSync: could not store the check of profile " + profileId, e);
        }
    }

    /** Forgets the check times of profiles that no longer exist (their ids can come back). */
    private static void pruneProfileChecks(Context context, Set<Long> profileIds) {
        try {
            final android.content.SharedPreferences prefs =
                com.best.deskclock.DeskClockApplication.getDeviceSharedPreferences(context, STATE_PREFS);
            final android.content.SharedPreferences.Editor editor = prefs.edit();
            boolean changed = false;
            for (String key : prefs.getAll().keySet()) {
                long id;
                try {
                    id = Long.parseLong(key.substring(PROFILE_CHECK_PREFIX.length()));
                } catch (RuntimeException e) {
                    id = Long.MIN_VALUE;
                }
                if (!profileIds.contains(id)) {
                    editor.remove(key);
                    changed = true;
                }
            }
            if (changed) {
                editor.apply();
            }
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmSync: could not clean up the check times", e);
        }
    }

    /**
     * An alarm of the event can be dismissed while the check runs, which marks it used up in the
     * table. The check's copy of the row is older: it must not bring back the old alarm id, which
     * a new alarm can get.
     */
    @androidx.annotation.VisibleForTesting
    static void keepConsumedFromDatabase(ContentResolver cr, CalendarAlarmEvent event, ContentValues before) {
        if (event.id < 0) {
            return;
        }
        final CalendarAlarmEvent stored = CalendarAlarmEvent.getEvent(cr, event.id);
        if (stored == null) {
            return;
        }
        if (stored.alarmId == CalendarAlarmEvent.ALARM_CONSUMED
            && Long.valueOf(event.alarmId).equals(before.getAsLong(CalendarAlarmEvent.ALARM_ID))) {
            event.alarmId = CalendarAlarmEvent.ALARM_CONSUMED;
        }
        if (stored.startAlarmId == CalendarAlarmEvent.ALARM_CONSUMED
            && Long.valueOf(event.startAlarmId).equals(before.getAsLong(CalendarAlarmEvent.START_ALARM_ID))) {
            event.startAlarmId = CalendarAlarmEvent.ALARM_CONSUMED;
        }
        if (stored.endAlarmId == CalendarAlarmEvent.ALARM_CONSUMED
            && Long.valueOf(event.endAlarmId).equals(before.getAsLong(CalendarAlarmEvent.END_ALARM_ID))) {
            event.endAlarmId = CalendarAlarmEvent.ALARM_CONSUMED;
        }
        if (stored.beforeEndAlarmId == CalendarAlarmEvent.ALARM_CONSUMED
            && Long.valueOf(event.beforeEndAlarmId).equals(before.getAsLong(CalendarAlarmEvent.BEFORE_END_ALARM_ID))) {
            event.beforeEndAlarmId = CalendarAlarmEvent.ALARM_CONSUMED;
        }
    }

    /**
     * The event has started and is forgotten now. If its alarm stayed quiet because it or the
     * profile was switched off, the alarm log says so, once.
     */
    private static void logSwitchedOff(Context context, CalendarProfile profile, CalendarAlarmEvent event) {
        if (event.isDismissed()) {
            // It rang.
            return;
        }
        final String reason = !event.userEnabled ? CalendarAlarmLog.SKIP_ALARM_OFF
            : !profile.enabled ? CalendarAlarmLog.SKIP_PROFILE_OFF : null;
        if (reason != null) {
            CalendarAlarmLog.recordSkippedIfNothingLogged(context, profile, event, reason);
        }
    }

    private static void keepClaims(List<CalendarAlarmEvent> existing, CalendarProfile profile, Set<String> claimedKeys) {
        if (profile.enabled) {
            for (CalendarAlarmEvent event : existing) {
                if (!event.userEnabled || event.alarmId >= 0 || event.startAlarmId >= 0 || event.endAlarmId >= 0
                    || event.beforeEndAlarmId >= 0) {
                    claimedKeys.add(event.eventKey);
                }
            }
        }
    }

    /**
     * @return {@code true} if the profile leaves out this event because of the user's answer to it.
     */
    static boolean isSkipped(CalendarProfile profile, DeviceCalendars.EventInstance instance) {
        return (profile.skipDeclined
            && instance.selfAttendeeStatus == android.provider.CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED)
            || (profile.skipTentative
            && instance.selfAttendeeStatus == android.provider.CalendarContract.Attendees.ATTENDEE_STATUS_TENTATIVE);
    }

    /**
     * A switched off profile has no alarms at all: this also stops one that is ringing or snoozed
     * right now (sound, vibration and flashlight). Future events keep their row, so their alarms
     * come back when the profile is switched on again.
     */
    private static void silenceProfile(Context context, List<CalendarAlarmEvent> existing, long now) {
        final ContentResolver cr = context.getContentResolver();
        for (CalendarAlarmEvent event : existing) {
            try {
                final boolean early = alarmExists(cr, event.alarmId);
                final boolean start = alarmExists(cr, event.startAlarmId);
                final boolean end = alarmExists(cr, event.endAlarmId);
                final boolean beforeEnd = alarmExists(cr, event.beforeEndAlarmId);
                if (!early && !start && !end && !beforeEnd) {
                    // Nothing scheduled. A dismissed event stays dismissed.
                    continue;
                }
                if (early) {
                    deleteAlarm(context, event.alarmId);
                    LogUtils.i("CalendarAlarmSync: profile off, removed alarm " + event.alarmId);
                    event.alarmId = Alarm.INVALID_ID;
                }
                if (start) {
                    deleteAlarm(context, event.startAlarmId);
                    LogUtils.i("CalendarAlarmSync: profile off, removed alarm " + event.startAlarmId);
                    event.startAlarmId = Alarm.INVALID_ID;
                }
                if (end) {
                    deleteAlarm(context, event.endAlarmId);
                    LogUtils.i("CalendarAlarmSync: profile off, removed alarm " + event.endAlarmId);
                    event.endAlarmId = Alarm.INVALID_ID;
                }
                if (beforeEnd) {
                    deleteAlarm(context, event.beforeEndAlarmId);
                    LogUtils.i("CalendarAlarmSync: profile off, removed alarm " + event.beforeEndAlarmId);
                    event.beforeEndAlarmId = Alarm.INVALID_ID;
                }
                if (event.begin <= now) {
                    event.delete(cr);
                } else {
                    event.save(cr);
                }
            } catch (Throwable e) {
                LogUtils.e("CalendarAlarmSync: failed to silence " + event, e);
            }
        }
    }

    /**
     * Brings both alarms of an event up to date: the alarm at the ring time (the event start, or
     * the offset before it), and with an offset that also rings at the start, a second alarm then.
     *
     * @param rearmConsumed {@code true} to create new alarms even if the event's alarms were already
     *                      used up (dismissed early from the notification, or rang and were dismissed)
     * @param stopRinging   {@code true} to also remove alarms that are ringing or snoozed, when they
     *                      should no longer be armed
     */
    private static void reconcileAlarms(Context context, CalendarProfile profile, CalendarAlarmEvent event,
                                        boolean shouldBeArmed, boolean rearmConsumed, boolean stopRinging) {
        reconcileAlarms(context, profile, event, shouldBeArmed, rearmConsumed, stopRinging, false);
    }

    /**
     * @param arrivedLate {@code true} for a new event that started a moment ago and was not in the
     *                    calendar at the last check: its alarm rings at the next minute
     */
    private static void reconcileAlarms(Context context, CalendarProfile profile, CalendarAlarmEvent event,
                                        boolean shouldBeArmed, boolean rearmConsumed, boolean stopRinging,
                                        boolean arrivedLate) {
        final long now = System.currentTimeMillis();
        final long startTime = alarmTimeFor(event.begin, now);
        if (arrivedLate && shouldBeArmed && ringsAtOrBeforeStart(profile, event)) {
            // Its start has passed, so it rings once, now, as its alarm at the ring time.
            final long nextMinute = alarmTimeFor(now, now);
            event.alarmId = reconcileAlarm(context, profile, event, event.alarmId, nextMinute, nextMinute,
                true, rearmConsumed, stopRinging);
            event.startAlarmId = reconcileAlarm(context, profile, event, event.startAlarmId, startTime, event.begin,
                false, rearmConsumed, stopRinging);
            final boolean ringsAtEnd = ringsAtEnd(profile, event);
            event.endAlarmId = reconcileAlarm(context, profile, event, event.endAlarmId,
                alarmTimeFor(event.end, now), event.end, ringsAtEnd, rearmConsumed, stopRinging);
            final long beforeEnd = beforeEndTime(profile, event);
            event.beforeEndAlarmId = reconcileAlarm(context, profile, event, event.beforeEndAlarmId,
                alarmTimeFor(beforeEnd, now), beforeEnd, ringsBeforeEnd(profile, event), rearmConsumed,
                stopRinging);
            return;
        }
        final long ringTime = ringTimeFor(profile, event, now);
        final boolean[] armed = planAlarms(profile, event, now, rearmConsumed);
        event.alarmId = reconcileAlarm(context, profile, event, event.alarmId, ringTime, event.begin,
            shouldBeArmed && armed[0] && ringsAtOrBeforeStart(profile, event), rearmConsumed, stopRinging);
        final long startAlarmId = reconcileAlarm(context, profile, event, event.startAlarmId, startTime, event.begin,
            shouldBeArmed && armed[1], rearmConsumed, stopRinging);
        // Without a second alarm wanted, forget that one was dismissed, so it can come back
        // when the setting is switched on again.
        event.startAlarmId = !armed[1] && startAlarmId == CalendarAlarmEvent.ALARM_CONSUMED
            ? Alarm.INVALID_ID : startAlarmId;
        final boolean ringsAtEnd = ringsAtEnd(profile, event);
        final long endAlarmId = reconcileAlarm(context, profile, event, event.endAlarmId,
            alarmTimeFor(event.end, now), event.end, shouldBeArmed && ringsAtEnd, rearmConsumed, stopRinging);
        event.endAlarmId = !ringsAtEnd && endAlarmId == CalendarAlarmEvent.ALARM_CONSUMED
            ? Alarm.INVALID_ID : endAlarmId;
        final boolean ringsBeforeEnd = ringsBeforeEnd(profile, event);
        final long beforeEnd = beforeEndTime(profile, event);
        final long beforeEndAlarmId = reconcileAlarm(context, profile, event, event.beforeEndAlarmId,
            alarmTimeFor(beforeEnd, now), beforeEnd, shouldBeArmed && ringsBeforeEnd, rearmConsumed, stopRinging);
        event.beforeEndAlarmId = !ringsBeforeEnd && beforeEndAlarmId == CalendarAlarmEvent.ALARM_CONSUMED
            ? Alarm.INVALID_ID : beforeEndAlarmId;
    }

    /**
     * @return when the alarm before the end is due: the profile's time before the end, but not
     * before the start of a short event
     */
    static long beforeEndTime(CalendarProfile profile, CalendarAlarmEvent event) {
        return Math.max(event.begin, event.end - profile.getEndOffsetMillis());
    }

    /**
     * @return {@code true} if the event gets an alarm a few minutes before it ends: the profile
     * asks for it and the event has an end time (all-day events have none). For an event shorter
     * than that time it rings at the start, which the alarm at the start already does when the
     * profile rings at the start.
     */
    static boolean ringsBeforeEnd(CalendarProfile profile, CalendarAlarmEvent event) {
        if (profile.getEndOffsetMillis() <= 0 || event.end <= event.begin) {
            return false;
        }
        // Whole minutes, not alarmTimeFor(…, now): that moves a minute that has begun to the next
        // one, so a check during the first minute of the event would drop this alarm (#70).
        final long ringTime = minuteOf(beforeEndTime(profile, event));
        if (ringTime >= minuteOf(event.end)) {
            return false;
        }
        final boolean ringsAtStart = profile.ringAtStart;
        return !(ringsAtStart && ringTime <= minuteOf(event.begin));
    }

    /**
     * @return {@code true} if the event gets an alarm when it ends: the profile asks for it, and
     * the event has an end time in a later minute than its start. All-day events have none. The
     * answer does not depend on when the check runs (#70).
     */
    static boolean ringsAtEnd(CalendarProfile profile, CalendarAlarmEvent event) {
        return profile.ringAtEnd && event.end > event.begin && minuteOf(event.end) > minuteOf(event.begin);
    }

    /** @return the start of the minute {@code time} falls in */
    static long minuteOf(long time) {
        return time - Math.floorMod(time, TimeUnit.MINUTES.toMillis(1));
    }

    /**
     * @return {@code true} if the event rings before or at its start: with the offset, with "Ring
     * when the event starts", or as an all-day event at its chosen time. A profile can also ring
     * only before the end or at the end.
     */
    static boolean ringsAtOrBeforeStart(CalendarProfile profile, CalendarAlarmEvent event) {
        return profile.offsetEnabled || profile.ringAtStart || event.end <= 0;
    }

    /**
     * @return which alarms an event should have: {@code [early, start]}. The early alarm is the
     * one at the ring time, which is the start itself without an offset.
     * <ul>
     *     <li>With a second alarm at the start, that one is always wanted, also in the last minute
     *     before the event when the early ring time and the start fall together. Then the early
     *     alarm is not needed.</li>
     *     <li>Switching an event on again, after its early ring time has passed, only arms the
     *     alarm at the start instead of ringing early right away.</li>
     * </ul>
     */
    static boolean[] planAlarms(CalendarProfile profile, CalendarAlarmEvent event, long now, boolean rearm) {
        // An all-day event rings once, at the profile's all-day time (#71).
        return CalendarAlarmInfo.isAllDay(event) ? new boolean[]{true, false}
            : planAlarms(profile, event.begin, now, rearm);
    }

    static boolean[] planAlarms(CalendarProfile profile, long begin, long now, boolean rearm) {
        if (!profile.ringsEarlyAndAtStart()) {
            return new boolean[]{true, false};
        }
        final boolean earlyPassed = begin - profile.getOffsetMillis() <= now;
        final boolean early = ringTimeFor(profile, begin, now) < alarmTimeFor(begin, now)
            && !(rearm && earlyPassed);
        return new boolean[]{early, true};
    }

    /**
     * Brings one alarm of an event up to date.
     *
     * @param alarmId  the alarm's current id, {@link Alarm#INVALID_ID} or
     *                 {@link CalendarAlarmEvent#ALARM_CONSUMED}
     * @param ringTime when the alarm rings
     * @param moment   the event time the alarm is for: its start, or its end
     * @return the alarm's new id, {@link Alarm#INVALID_ID} or {@link CalendarAlarmEvent#ALARM_CONSUMED}
     */
    private static long reconcileAlarm(Context context, CalendarProfile profile, CalendarAlarmEvent event,
                                       long alarmId, long ringTime, long moment, boolean shouldBeArmed,
                                       boolean rearmConsumed, boolean stopRinging) {
        final ContentResolver cr = context.getContentResolver();
        if (isUnchanged(context, profile, event, alarmId, ringTime, moment, shouldBeArmed)) {
            return alarmId;
        }
        Alarm alarm = alarmId >= 0 ? Alarm.getAlarm(cr, alarmId) : null;

        if (alarm == null && alarmId != Alarm.INVALID_ID && !rearmConsumed) {
            // The alarm existed and is gone: the user already dismissed it. Do not bring it back,
            // also not after the profile or the event was switched off and on again.
            return CalendarAlarmEvent.ALARM_CONSUMED;
        }

        if (alarm != null && !(stopRinging && !shouldBeArmed) && isRingingOrSnoozed(cr, alarm.id)) {
            // Never interrupt an alarm the user is dealing with right now.
            return alarm.id;
        }

        if (!shouldBeArmed) {
            if (alarm != null) {
                deleteAlarm(context, alarm.id);
            }
            return Alarm.INVALID_ID;
        }
        if (moment <= System.currentTimeMillis()) {
            // Its moment (the event start, or its end for the alarm at the end) has passed. A new
            // alarm is not needed any more, but one that is due right now must still ring: the
            // calendar check can run in the seconds before Android delivers it.
            return alarm != null ? alarm.id : Alarm.INVALID_ID;
        }

        final Calendar start = Calendar.getInstance();
        start.setTimeInMillis(ringTime);

        if (alarm == null) {
            alarm = new Alarm(start.get(Calendar.YEAR), start.get(Calendar.MONTH),
                start.get(Calendar.DAY_OF_MONTH), start.get(Calendar.HOUR_OF_DAY), start.get(Calendar.MINUTE));
            applyProfile(context, profile, event, alarm);
            alarm.enabled = true;
            alarm.addAlarm(cr);
            touch(alarm.id);
            scheduleInstance(context, alarm, ringTime);
            LogUtils.i("CalendarAlarmSync: created alarm " + alarm.id + " for " + event);
            return alarm.id;
        }

        final Alarm before = new Alarm(alarm);
        alarm.year = start.get(Calendar.YEAR);
        alarm.month = start.get(Calendar.MONTH);
        alarm.day = start.get(Calendar.DAY_OF_MONTH);
        alarm.hour = start.get(Calendar.HOUR_OF_DAY);
        alarm.minutes = start.get(Calendar.MINUTE);
        applyProfile(context, profile, event, alarm);

        final List<AlarmInstance> instances = AlarmInstance.getInstancesByAlarmId(cr, alarm.id);
        final boolean hasInstance = !instances.isEmpty();
        if (!alarm.enabled || !hasInstance || hasChanged(before, alarm)
            || !ringsAtRealTime(context, instances.get(0), ringTime)) {
            alarm.enabled = true;
            touch(alarm.id);
            alarm.updateAlarm(cr);
            AlarmStateManager.deleteAllInstances(context, alarm.id);
            scheduleInstance(context, alarm, ringTime);
            LogUtils.i("CalendarAlarmSync: updated alarm " + alarm.id + " for " + event);
        }
        return alarm.id;
    }

    /**
     * @return {@code true} if, by the snapshot taken at the start of this check, the alarm is
     * already exactly as it should be: it exists, is on, has its instance, and its time and
     * settings match. {@link #reconcileAlarm} then has nothing to do and returns the same id
     * whether or not the alarm is ringing, so the lookups can be skipped. Anything else goes
     * the normal way, with fresh lookups.
     */
    private static boolean isUnchanged(Context context, CalendarProfile profile, CalendarAlarmEvent event,
                                       long alarmId, long ringTime, long moment, boolean shouldBeArmed) {
        final Snapshot snapshot = sSnapshot;
        if (snapshot == null || alarmId < 0 || !shouldBeArmed || moment <= System.currentTimeMillis()) {
            return false;
        }
        final Alarm stored = snapshot.getAlarm(alarmId);
        final AlarmInstance instance = snapshot.getInstance(alarmId);
        if (stored == null || !stored.enabled || instance == null
            || !ringsAtRealTime(context, instance, ringTime)) {
            return false;
        }
        final Calendar start = Calendar.getInstance();
        start.setTimeInMillis(ringTime);
        final Alarm wanted = new Alarm(stored);
        wanted.year = start.get(Calendar.YEAR);
        wanted.month = start.get(Calendar.MONTH);
        wanted.day = start.get(Calendar.DAY_OF_MONTH);
        wanted.hour = start.get(Calendar.HOUR_OF_DAY);
        wanted.minutes = start.get(Calendar.MINUTE);
        applyProfile(context, profile, event, wanted);
        return !hasChanged(stored, wanted);
    }

    /**
     * @return {@code true} if the instance rings at the real moment {@code ringTime}. The clock
     * time alone can't tell: when the clock goes back, 02:30 comes twice, and an alarm moved from
     * the first to the second must be set again (#72).
     */
    private static boolean ringsAtRealTime(Context context, AlarmInstance instance, long ringTime) {
        return CalendarAlarmTimes.alarmTimeOf(context, instance).getTimeInMillis() == minuteOf(ringTime);
    }

    /**
     * The app's alarms and their instances, read once at the start of a calendar check. Alarms
     * this check creates, changes or deletes are marked, so they are looked up fresh again.
     */
    private static final class Snapshot {
        private final Map<Long, Alarm> mAlarms = new HashMap<>();
        private final Map<Long, AlarmInstance> mInstances = new HashMap<>();
        private final Set<Long> mTouched = new HashSet<>();

        static Snapshot load(ContentResolver cr) {
            final Snapshot snapshot = new Snapshot();
            try {
                for (Alarm alarm : Alarm.getAlarms(cr, null)) {
                    snapshot.mAlarms.put(alarm.id, alarm);
                }
                for (AlarmInstance instance : AlarmInstance.getInstances(cr, null)) {
                    if (instance.mAlarmId != null) {
                        snapshot.mInstances.putIfAbsent(instance.mAlarmId, instance);
                    }
                }
            } catch (Throwable e) {
                // Without a snapshot every alarm is simply looked up on its own, as before.
                LogUtils.w("CalendarAlarmSync: could not read the alarms at once: " + e);
                return null;
            }
            return snapshot;
        }

        @Nullable
        Alarm getAlarm(long alarmId) {
            return mTouched.contains(alarmId) ? null : mAlarms.get(alarmId);
        }

        /** @return the alarm's instance, or {@code null} if it has none or was changed in this check */
        @Nullable
        AlarmInstance getInstance(long alarmId) {
            return mTouched.contains(alarmId) ? null : mInstances.get(alarmId);
        }

        void touch(long alarmId) {
            mTouched.add(alarmId);
        }
    }

    /**
     * Reads the events of each calendar once per check. Profiles that watch the same calendar
     * (with the same all-day setting) share one read, as far ahead as the one looking furthest,
     * and each gets the events within its own lookahead.
     */
    private static final class CalendarReader {
        private final Context mContext;
        private final long mNow;
        private final Map<String, Long> mUntil = new HashMap<>();
        private final Map<String, List<DeviceCalendars.EventInstance>> mRead = new HashMap<>();
        /** Calendars whose events are read with their descriptions: a profile filters by them. */
        private final Set<String> mWithDescription = new HashSet<>();
        private List<DeviceCalendars.CalendarInfo> mCalendars;
        private boolean mCalendarsRead;

        CalendarReader(Context context, long now, List<CalendarProfile> profiles) {
            mContext = context;
            mNow = now;
            for (CalendarProfile profile : profiles) {
                final long until = untilFor(profile, now);
                final String key = key(profile.calendarId, profile.allDayMinutes);
                final Long known = mUntil.get(key);
                mUntil.put(key, known == null ? until : Math.max(known, until));
                if (profile.usesDescriptionFilter()) {
                    mWithDescription.add(key);
                }
            }
        }

        /**
         * @return the phone's calendars, read once per check (#90), {@code null} if they could not
         * be read
         */
        @Nullable
        List<DeviceCalendars.CalendarInfo> calendars() {
            if (!mCalendarsRead) {
                mCalendars = DeviceCalendars.readCalendars(mContext);
                mCalendarsRead = true;
            }
            return mCalendars;
        }

        static long untilFor(CalendarProfile profile, long now) {
            return now + profile.getLookaheadMillis();
        }

        private static String key(long calendarId, int allDayMinutes) {
            return calendarId + "/" + allDayMinutes;
        }

        /**
         * @return the calendar's events up to {@code until}, or {@code null} if it could not be read
         */
        @Nullable
        List<DeviceCalendars.EventInstance> read(long calendarId, int allDayMinutes, long until,
                                                 boolean withDescription) {
            final String key = key(calendarId, allDayMinutes);
            final Long sharedUntil = mUntil.get(key);
            if (sharedUntil == null || sharedUntil < until || (withDescription && !mWithDescription.contains(key))) {
                // The profile's calendar changed during this check: read it on its own.
                return DeviceCalendars.getEventInstances(mContext, calendarId, mNow, until, allDayMinutes,
                    withDescription);
            }
            if (!mRead.containsKey(key)) {
                mRead.put(key, DeviceCalendars.getEventInstances(mContext, calendarId, mNow, sharedUntil,
                    allDayMinutes, mWithDescription.contains(key)));
            }
            final List<DeviceCalendars.EventInstance> all = mRead.get(key);
            if (all == null) {
                return null;
            }
            final List<DeviceCalendars.EventInstance> result = new ArrayList<>();
            for (DeviceCalendars.EventInstance instance : all) {
                if (instance.begin <= until) {
                    result.add(instance);
                }
            }
            return result;
        }
    }

    /**
     * Alarms ring on the minute. An event that starts at, say, 10:00:45 rings at 10:00, unless
     * that minute has already begun, then it rings at 10:01 instead of never.
     */
    static long alarmTimeFor(long begin, long now) {
        final long minute = TimeUnit.MINUTES.toMillis(1);
        final long floor = begin - Math.floorMod(begin, minute);
        return floor > now ? floor : floor + minute;
    }

    /**
     * @return when the alarm for an event starting at {@code begin} rings: at the start, or the
     * profile's offset before it. If that time has already passed while the event is still to
     * come, for example after turning on the offset, the alarm rings at the next minute.
     */
    public static long ringTimeFor(CalendarProfile profile, long begin, long now) {
        return alarmTimeFor(Math.max(begin - profile.getOffsetMillis(), now), now);
    }

    /**
     * @return when the event's first alarm rings, as {@link #ringTimeFor(CalendarProfile, long, long)}.
     * An all-day event rings at the profile's all-day time (its {@code begin}), without the
     * offset (#71).
     */
    public static long ringTimeFor(CalendarProfile profile, CalendarAlarmEvent event, long now) {
        return CalendarAlarmInfo.isAllDay(event) ? alarmTimeFor(Math.max(event.begin, now), now)
            : ringTimeFor(profile, event.begin, now);
    }

    /**
     * @return the volume ramp in seconds for an escalating alarm, 0 without escalation. The ramp
     * is {@link #ESCALATION_SECONDS} long, shorter if the maximum ring time would cut it off, so
     * the alarm still reaches full strength before it stops.
     */
    static int escalationSecondsFor(CalendarProfile profile) {
        if (!profile.escalation) {
            return 0;
        }
        if (profile.autoSilenceDuration > 0) {
            return Math.max(MIN_ESCALATION_SECONDS,
                Math.min(ESCALATION_SECONDS, profile.autoSilenceDuration / 2));
        }
        return ESCALATION_SECONDS;
    }

    public static void applyProfile(Context context, CalendarProfile profile, CalendarAlarmEvent event, Alarm alarm) {
        alarm.label = event.title;
        alarm.daysOfWeek = Weekdays.NONE;
        if (profile.flashOnly) {
            alarm.alert = RingtoneUtils.RINGTONE_SILENT;
            alarm.vibrate = false;
            alarm.flash = true;
        } else {
            alarm.alert = profile.vibrateOnly
                ? RingtoneUtils.RINGTONE_SILENT
                : resolveRingtone(context, profile.ringtone);
            alarm.vibrate = profile.vibrate || profile.vibrateOnly;
            alarm.flash = profile.flash;
        }
        alarm.autoSilenceDuration = profile.autoSilenceDuration;
        alarm.snoozeDuration = profile.snoozeDuration;
        alarm.alarmVolume = profile.volumePercent;
        alarm.crescendoDuration = escalationSecondsFor(profile);
        alarm.deleteAfterUse = true;
        alarm.syncByLabel = false;
        alarm.snoozeExtendEnabled = false;
        alarm.repeatIntervalMinutes = 0;
        alarm.repeatMaxCount = 0;
        // When the max alarm duration runs out, the alarm stops and counts as missed instead of
        // snoozing and ringing again forever.
        alarm.missedAlarmRepeatLimit = 0;
    }

    private static Uri resolveRingtone(Context context, @Nullable Uri ringtone) {
        return ringtone != null ? ringtone : DataModel.readAlarmRingtoneUriFromSettings(context);
    }

    private static boolean hasChanged(Alarm a, Alarm b) {
        return a.year != b.year || a.month != b.month || a.day != b.day
            || a.hour != b.hour || a.minutes != b.minutes
            || !Objects.equals(a.label, b.label)
            || !Objects.equals(a.alert, b.alert)
            || a.vibrate != b.vibrate
            || a.flash != b.flash
            || a.autoSilenceDuration != b.autoSilenceDuration
            || a.snoozeDuration != b.snoozeDuration
            || a.alarmVolume != b.alarmVolume
            || a.crescendoDuration != b.crescendoDuration
            || a.missedAlarmRepeatLimit != b.missedAlarmRepeatLimit
            || a.deleteAfterUse != b.deleteAfterUse;
    }

    private static void scheduleInstance(Context context, Alarm alarm, long ringTime) {
        final AlarmInstance instance = alarm.createInstanceAfter(Calendar.getInstance());
        instance.addInstance(context.getContentResolver());
        // SQLite can give a new instance the number of a deleted one: start without its moved end.
        CalendarAlarmTimes.forget(context, instance.mId);
        // The real moment, which the clock time can't tell in the repeated hour of autumn or
        // after a change of time zone.
        final long minute = TimeUnit.MINUTES.toMillis(1);
        CalendarAlarmTimes.setRealTime(context, instance.mId, ringTime - Math.floorMod(ringTime, minute));
        AlarmStateManager.registerInstance(context, instance, true);
    }

    /**
     * Removes the row and alarms of an event that was moved, deleted or no longer matches. A
     * snoozed alarm of it goes too: it belongs to the old time (for example the old end of an
     * event whose start was then changed), and the changed event gets its own alarms. Only an
     * alarm that is ringing right now is left alone; it deletes itself once dismissed, and the
     * row follows at a later check.
     */
    private static void removeChangedEvent(Context context, CalendarAlarmEvent event) {
        final ContentResolver cr = context.getContentResolver();
        final long[] alarmIds = event.getAlarmIds();
        for (long alarmId : alarmIds) {
            if (alarmExists(cr, alarmId) && isRinging(cr, alarmId)) {
                return;
            }
        }
        for (long alarmId : alarmIds) {
            if (alarmExists(cr, alarmId)) {
                deleteAlarm(context, alarmId);
            }
        }
        event.delete(cr);
    }

    private static boolean isRinging(ContentResolver cr, long alarmId) {
        for (AlarmInstance instance : AlarmInstance.getInstancesByAlarmId(cr, alarmId)) {
            if (instance.mAlarmState == AlarmInstance.FIRED_STATE) {
                return true;
            }
        }
        return false;
    }

    private static void removeEvent(Context context, CalendarAlarmEvent event, boolean force) {
        final ContentResolver cr = context.getContentResolver();
        final long[] alarmIds = event.getAlarmIds();
        for (long alarmId : alarmIds) {
            if (alarmExists(cr, alarmId) && isRingingOrSnoozed(cr, alarmId)) {
                // Leave a ringing or snoozed alarm alone. It deletes itself once dismissed.
                if (force) {
                    event.delete(cr);
                }
                return;
            }
        }
        for (long alarmId : alarmIds) {
            if (alarmExists(cr, alarmId)) {
                deleteAlarm(context, alarmId);
            }
        }
        event.delete(cr);
    }

    static void deleteAlarm(Context context, long alarmId) {
        touch(alarmId);
        AlarmStateManager.deleteAllInstances(context, alarmId);
        Alarm.deleteAlarm(context.getContentResolver(), alarmId);
    }

    /**
     * Marks the alarm as changed by this check, so the snapshot no longer speaks for it.
     */
    private static void touch(long alarmId) {
        final Snapshot snapshot = sSnapshot;
        if (snapshot != null) {
            snapshot.touch(alarmId);
        }
    }

    private static boolean alarmExists(ContentResolver cr, long alarmId) {
        return alarmId >= 0 && Alarm.getAlarm(cr, alarmId) != null;
    }

    private static boolean isRingingOrSnoozed(ContentResolver cr, long alarmId) {
        for (AlarmInstance instance : AlarmInstance.getInstancesByAlarmId(cr, alarmId)) {
            if (instance.mAlarmState == AlarmInstance.FIRED_STATE
                || instance.mAlarmState == AlarmInstance.SNOOZE_STATE) {
                return true;
            }
        }
        return false;
    }
}
