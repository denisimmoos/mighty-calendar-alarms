// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.utils.LogUtils;

import java.util.List;
import java.util.Map;

/**
 * When several profiles match an event, the one highest in the list rings for it. If that
 * profile's Wi-Fi condition keeps its alarm quiet, the next matching profile below it rings
 * instead, with its own sound, vibration, volume, ring time and snooze lengths. A single profile still never rings away from its Wi-Fi.
 *
 * <p>The alarm stays linked to its event row of the first profile; which profile it rings with
 * is remembered per alarm, so the snooze buttons and vibration follow that profile.</p>
 */
public final class CalendarAlarmFallback {

    private static final String PREFS = "calendar_alarm_fallback";
    private static final String KEY_PREFIX = "a";
    private static final String SEPARATOR = "|";

    private CalendarAlarmFallback() {
    }

    private static SharedPreferences prefs(Context context) {
        return DeskClockApplication.getDeviceSharedPreferences(context, PREFS);
    }

    /**
     * @return the next profile below the event's own profile that matches the event and whose
     * own Wi-Fi condition (if any) is met, or {@code null}
     */
    @Nullable
    static CalendarProfile find(Context context, CalendarAlarmEvent event) {
        return find(context, event, true);
    }

    /**
     * @param readCalendar {@code false} to judge by the title only, without reading the calendar,
     *                     for example on the main thread
     */
    @Nullable
    static CalendarProfile find(Context context, CalendarAlarmEvent event, boolean readCalendar) {
        return find(context, event, readCalendar, CalendarProfile.getProfiles(context.getContentResolver()));
    }

    /** @param profiles all profiles in their order, already read by the caller (#87) */
    @Nullable
    static CalendarProfile find(Context context, CalendarAlarmEvent event, boolean readCalendar,
                                List<CalendarProfile> profiles) {
        CalendarProfile own = null;
        for (CalendarProfile profile : profiles) {
            if (own == null) {
                if (profile.id == event.profileId) {
                    own = profile;
                }
                continue;
            }
            if (!profile.enabled || profile.calendarId != own.calendarId) {
                continue;
            }
            final CalendarProfile.EventFilter filter = profile.compileFilter();
            if (filter.usesOnlyTitle() && !filter.matches(event.title, "", "")) {
                // Quick answer without reading the calendar.
                continue;
            }
            if (!readCalendar) {
                if (Boolean.FALSE.equals(filter.match(event.title, null, null))) {
                    continue;
                }
            } else if (!ringsForOccurrence(context, profile, event)) {
                continue;
            }
            if (CalendarWifiGate.isSkipping(CalendarWifiGate.status(context, profile, false))) {
                continue;
            }
            return profile;
        }
        return null;
    }

    /**
     * @return {@code false} if the profile's filters don't match this occurrence (its title,
     * place or description), or its own options leave it out: it skips
     * declined or tentative events and the user answered so, or it ignores all-day events. The
     * profile must not ring for an event it would
     * never have picked itself. {@code true} if the calendar can't be read right now: then it
     * rings rather than nothing.
     */
    @VisibleForTesting
    static boolean ringsForOccurrence(Context context, CalendarProfile profile, CalendarAlarmEvent event) {
        final CalendarProfile.EventFilter filter = profile.compileFilter();
        // Without calendar permission the list is empty, not null: that is unknown too.
        // The other profile rings for an all-day event at its own all-day time of that day (#75).
        final boolean allDay = CalendarAlarmInfo.isAllDay(event);
        final long from = allDay ? TodayAlarms.startOfDay(event.begin) - 1 : event.begin - 1;
        final long to = allDay ? TodayAlarms.endOfDay(event.begin) : event.begin;
        final List<DeviceCalendars.EventInstance> instances = DeviceCalendars.hasPermission(context)
            ? DeviceCalendars.getEventInstances(context, profile.calendarId, from, to, profile.allDayMinutes)
            : null;
        if (instances == null) {
            // Only the title is known; rings unless that alone rules the event out.
            return !Boolean.FALSE.equals(filter.match(event.title, null, null));
        }
        for (DeviceCalendars.EventInstance instance : instances) {
            if (instance.key.equals(event.eventKey)) {
                // A filter that can't decide (a regex that gave up, rooms that can't be read)
                // rings rather than nothing.
                return !Boolean.FALSE.equals(DeviceCalendars.matches(context, filter, instance))
                    && !CalendarAlarmSync.isSkipped(profile, instance);
            }
        }
        return false;
    }

    /**
     * Extending a repeating event gives its occurrence a new event id: the profile the alarm rings
     * with instead of its own stays with it.
     */
    static void renameEventKey(Context context, String oldKey, String newKey) {
        try {
            final SharedPreferences prefs = prefs(context);
            final SharedPreferences.Editor editor = prefs.edit();
            boolean changed = false;
            for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
                if (!(entry.getValue() instanceof String value)) {
                    continue;
                }
                final int split = value.indexOf(SEPARATOR);
                if (split >= 0 && value.substring(split + 1).equals(oldKey)) {
                    editor.putString(entry.getKey(), value.substring(0, split + 1) + newKey);
                    changed = true;
                }
            }
            if (changed) {
                editor.apply();
            }
        } catch (RuntimeException e) {
            LogUtils.e("CalendarAlarmFallback: could not follow the new key " + newKey, e);
        }
    }

    /**
     * The instance's own profile keeps it quiet because of Wi-Fi: lets it ring with the next
     * matching profile instead.
     *
     * @return the profile it rings with now, or {@code null} if none matches (it stays quiet)
     */
    @Nullable
    public static CalendarProfile takeOver(Context context, AlarmInstance instance) {
        if (instance.mAlarmId == null) {
            return null;
        }
        try {
            final ContentResolver cr = context.getContentResolver();
            final CalendarAlarmEvent event = CalendarAlarmEvent.getEventForAlarm(cr, instance.mAlarmId);
            if (event == null || event.isTest()) {
                return null;
            }
            final CalendarProfile next = find(context, event);
            if (next == null) {
                return null;
            }
            final Alarm alarm = Alarm.getAlarm(cr, instance.mAlarmId);
            if (alarm == null) {
                return null;
            }
            CalendarAlarmSync.applyProfile(context, next, event, alarm);
            alarm.updateAlarm(cr);
            instance.mRingtone = alarm.alert;
            instance.mVibrate = alarm.vibrate;
            instance.mFlash = alarm.flash;
            instance.mAutoSilenceDuration = alarm.autoSilenceDuration;
            instance.mSnoozeDuration = alarm.snoozeDuration;
            instance.mCrescendoDuration = alarm.crescendoDuration;
            instance.mAlarmVolume = alarm.alarmVolume;
            instance.updateInstance(cr);
            prefs(context).edit()
                .putString(KEY_PREFIX + instance.mAlarmId, next.id + SEPARATOR + event.eventKey).apply();
            LogUtils.i("CalendarAlarmFallback: alarm " + instance.mAlarmId + " rings with profile " + next.id
                + " instead of " + event.profileId);
            return next;
        } catch (RuntimeException e) {
            LogUtils.e("CalendarAlarmFallback: could not hand over alarm " + instance.mAlarmId, e);
            return null;
        }
    }

    /**
     * @return the profile the alarm rings with instead of its own, or {@code null}
     */
    @Nullable
    public static CalendarProfile profileFor(Context context, long alarmId, CalendarAlarmEvent event) {
        try {
            final String value = prefs(context).getString(KEY_PREFIX + alarmId, null);
            if (value == null) {
                return null;
            }
            final int split = value.indexOf(SEPARATOR);
            // The alarm id can be given to a new alarm later: only for the same event.
            if (split < 0 || !value.substring(split + 1).equals(event.eventKey)) {
                return null;
            }
            return CalendarProfile.getProfile(context.getContentResolver(), Long.parseLong(value.substring(0, split)));
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Forgets hand-overs of alarms that no longer exist. */
    static void prune(Context context) {
        try {
            final SharedPreferences prefs = prefs(context);
            final Map<String, ?> all = prefs.getAll();
            if (all.isEmpty()) {
                return;
            }
            final SharedPreferences.Editor editor = prefs.edit();
            for (String key : all.keySet()) {
                try {
                    if (Alarm.getAlarm(context.getContentResolver(), Long.parseLong(key.substring(KEY_PREFIX.length()))) == null) {
                        editor.remove(key);
                    }
                } catch (RuntimeException e) {
                    editor.remove(key);
                }
            }
            editor.apply();
        } catch (RuntimeException e) {
            LogUtils.e("CalendarAlarmFallback: could not clean up", e);
        }
    }
}
