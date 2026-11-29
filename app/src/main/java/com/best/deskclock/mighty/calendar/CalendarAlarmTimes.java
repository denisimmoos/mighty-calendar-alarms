// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;

import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.utils.LogUtils;

import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The real moments of the app's alarm instances, kept on this phone next to the instances.
 *
 * <p>An alarm instance stores its time as local clock time (year, month, day, hour, minute).
 * That can't tell the two 02:30 apart when the clock goes back in autumn, and it means a
 * different moment after a time zone change. Here each instance's real moment is kept as
 * milliseconds since the epoch, so it can ring at the right moment in both cases.</p>
 *
 * <p>Also holds the moment a ringing alarm stops on its own when that is not its normal end:
 * after a snooze press that may not snooze, or for an alarm that waited for another one.</p>
 *
 * <p>Device state only, not a setting: never part of a backup.</p>
 */
public final class CalendarAlarmTimes {

    private static final String PREFS_NAME = "calendar_alarm_times";
    private static final String TIME_PREFIX = "t";
    private static final String RING_END_PREFIX = "e";

    private CalendarAlarmTimes() {
    }

    private static SharedPreferences prefs(Context context) {
        return com.best.deskclock.DeskClockApplication.getDeviceSharedPreferences(context, PREFS_NAME);
    }

    /** Remembers the real moment the instance rings. */
    public static void setRealTime(Context context, long instanceId, long millis) {
        if (instanceId < 0) {
            return;
        }
        try {
            prefs(context).edit().putLong(TIME_PREFIX + instanceId, millis).apply();
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmTimes: could not store the time of instance " + instanceId, e);
        }
    }

    /** Remembers the instance's time as it is set now, to the minute. */
    public static void setRealTime(Context context, AlarmInstance instance) {
        setRealTime(context, instance.mId, instance.getAlarmTime().getTimeInMillis());
    }

    /**
     * @return the real moment the instance rings, or {@code null} if none is known or it no longer
     * fits the instance's clock time (the instance was changed without this class)
     */
    @Nullable
    public static Calendar getRealTime(Context context, AlarmInstance instance) {
        final long millis;
        try {
            millis = prefs(context).getLong(TIME_PREFIX + instance.mId, -1);
        } catch (Exception e) {
            return null;
        }
        if (millis <= 0) {
            return null;
        }
        final Calendar real = Calendar.getInstance();
        real.setTimeInMillis(millis);
        return sameClockTime(real, instance) ? real : null;
    }

    /**
     * @return the moment the instance really rings: its stored moment if that matches its clock
     * time, otherwise the clock time read in the current time zone
     */
    public static Calendar alarmTimeOf(Context context, AlarmInstance instance) {
        final Calendar real = getRealTime(context, instance);
        return real != null ? real : instance.getAlarmTime();
    }

    private static boolean sameClockTime(Calendar real, AlarmInstance instance) {
        return real.get(Calendar.YEAR) == instance.mYear
            && real.get(Calendar.MONTH) == instance.mMonth
            && real.get(Calendar.DAY_OF_MONTH) == instance.mDay
            && real.get(Calendar.HOUR_OF_DAY) == instance.mHour
            && real.get(Calendar.MINUTE) == instance.mMinute;
    }

    /** Remembers when a ringing instance stops on its own, instead of its normal end. */
    public static void setRingEnd(Context context, long instanceId, long millis) {
        try {
            prefs(context).edit().putLong(RING_END_PREFIX + instanceId, millis).apply();
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmTimes: could not store the ring end of instance " + instanceId, e);
        }
    }

    /** @return when the ringing instance stops on its own if that was moved, else {@code null} */
    @Nullable
    public static Calendar getRingEnd(Context context, long instanceId) {
        final long millis;
        try {
            millis = prefs(context).getLong(RING_END_PREFIX + instanceId, -1);
        } catch (Exception e) {
            return null;
        }
        if (millis <= 0) {
            return null;
        }
        final Calendar end = Calendar.getInstance();
        end.setTimeInMillis(millis);
        return end;
    }

    /** The instance stopped ringing: forget a moved end. */
    public static void clearRingEnd(Context context, long instanceId) {
        try {
            final SharedPreferences prefs = prefs(context);
            if (prefs.contains(RING_END_PREFIX + instanceId)) {
                prefs.edit().remove(RING_END_PREFIX + instanceId).apply();
            }
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmTimes: could not clear the ring end of instance " + instanceId, e);
        }
    }

    /** The instance is gone: forget everything about it. */
    public static void forget(Context context, long instanceId) {
        try {
            final SharedPreferences prefs = prefs(context);
            if (prefs.contains(TIME_PREFIX + instanceId) || prefs.contains(RING_END_PREFIX + instanceId)) {
                prefs.edit().remove(TIME_PREFIX + instanceId).remove(RING_END_PREFIX + instanceId).apply();
            }
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmTimes: could not forget instance " + instanceId, e);
        }
    }

    /** Forgets the instances that no longer exist. */
    public static void prune(Context context) {
        try {
            final SharedPreferences prefs = prefs(context);
            final Map<String, ?> all = prefs.getAll();
            if (all.isEmpty()) {
                return;
            }
            final Set<Long> existing = new HashSet<>();
            for (AlarmInstance instance : AlarmInstance.getInstances(context.getContentResolver(), null)) {
                existing.add(instance.mId);
            }
            final SharedPreferences.Editor editor = prefs.edit();
            boolean changed = false;
            for (String key : all.keySet()) {
                try {
                    if (!existing.contains(Long.parseLong(key.substring(1)))) {
                        editor.remove(key);
                        changed = true;
                    }
                } catch (RuntimeException e) {
                    editor.remove(key);
                    changed = true;
                }
            }
            if (changed) {
                editor.apply();
            }
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmTimes: could not clean up", e);
        }
    }

    /**
     * After a change of time zone, moves every instance with a known real moment back to that
     * moment, so it neither counts as missed (east) nor rings hours late (west). Runs before the
     * instances are registered again.
     *
     * @return how many instances were moved
     */
    public static int restoreAfterZoneChange(Context context) {
        int moved = 0;
        try {
            final ContentResolver cr = context.getContentResolver();
            final SharedPreferences prefs = prefs(context);
            final List<AlarmInstance> instances = AlarmInstance.getInstances(cr, null);
            for (AlarmInstance instance : instances) {
                final long millis = prefs.getLong(TIME_PREFIX + instance.mId, -1);
                if (millis <= 0) {
                    continue;
                }
                final Calendar real = Calendar.getInstance();
                real.setTimeInMillis(millis);
                if (sameClockTime(real, instance)) {
                    continue;
                }
                LogUtils.i("CalendarAlarmTimes: time zone changed, instance " + instance.mId + " back to " + real.getTime());
                instance.setAlarmTime(real);
                instance.updateInstance(cr);
                moved++;
            }
        } catch (Exception e) {
            LogUtils.e("CalendarAlarmTimes: could not move the alarms after a time zone change", e);
        }
        return moved;
    }
}
