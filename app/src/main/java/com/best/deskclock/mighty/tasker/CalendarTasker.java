// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasker;

import android.content.Context;
import android.text.format.DateFormat;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.mighty.calendar.CalendarAlarmInfo;
import com.best.deskclock.mighty.calendar.CalendarAlarmLog;
import com.best.deskclock.mighty.calendar.CalendarAlarmRules;
import com.best.deskclock.mighty.calendar.DeviceCalendars;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.utils.LogUtils;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Starts a profile's Tasker task when one of its alarms rings (#77): at the alarms chosen under
 * "When", and if switched on also when one of them is snoozed or rings again after a snooze.
 * Only an alarm that really rings starts the task: it is called from the places where the alarm
 * screen comes up and where the user snoozes, never for an alarm that stays quiet.
 */
public final class CalendarTasker {

    /** Bits of {@link CalendarProfile#taskerWhen}: the four alarms of a profile. */
    public static final int WHEN_BEFORE_START = 1;
    public static final int WHEN_START = 2;
    public static final int WHEN_BEFORE_END = 4;
    public static final int WHEN_END = 8;

    /** What happened to the alarm. */
    public enum Kind {
        /** The alarm rings at its time. */
        RING,
        /** The user snoozed it. */
        SNOOZE,
        /** It rings again after a snooze. */
        SNOOZE_RING
    }

    /** Values of %mca_trigger and %mca_alarm. */
    public static final String TRIGGER_BEFORE_START = "before_start";
    public static final String TRIGGER_START = "start";
    public static final String TRIGGER_BEFORE_END = "before_end";
    public static final String TRIGGER_END = "end";
    public static final String TRIGGER_SNOOZE = "snooze";
    public static final String TRIGGER_SNOOZE_RING = "snooze_ring";
    public static final String TRIGGER_TEST = "test";

    private CalendarTasker() {
    }

    /** The alarm rings now; {@code wasSnoozed} if it rings again after a snooze. */
    public static void onRang(Context context, AlarmInstance instance, boolean wasSnoozed) {
        start(context, instance, wasSnoozed ? Kind.SNOOZE_RING : Kind.RING, 0);
    }

    /** The user snoozed the alarm for {@code minutes}. */
    public static void onSnoozed(Context context, AlarmInstance instance, int minutes) {
        start(context, instance, Kind.SNOOZE, minutes);
    }

    private static void start(Context context, AlarmInstance instance, Kind kind, int snoozeMinutes) {
        if (instance.mAlarmId == null) {
            return;
        }
        // Off the alarm's thread: the calendar and Tasker's settings are read. The instance is
        // changed by the caller afterwards, so only its values of now go along.
        final Context appContext = context.getApplicationContext();
        final long alarmId = instance.mAlarmId;
        final int snoozeCount = Math.max(0, instance.mSnoozeCount);
        final long now = System.currentTimeMillis();
        AppExecutors.getDiskIO().execute(() -> {
            try {
                startNow(appContext, alarmId, kind, snoozeMinutes, snoozeCount, now);
            } catch (RuntimeException e) {
                LogUtils.e("CalendarTasker: could not start the task", e);
            }
        });
    }

    private static void startNow(Context context, long alarmId, Kind kind, int snoozeMinutes, int snoozeCount,
                                 long now) {
        final CalendarAlarmEvent event = CalendarAlarmEvent.getEventForAlarm(context.getContentResolver(), alarmId);
        if (event == null) {
            return;
        }
        // The profile it rings with: its own, or the one that took over (Wi-Fi hand-over).
        final CalendarProfile profile = CalendarAlarmRules.getProfileForAlarm(context.getContentResolver(), alarmId);
        final int alarmBit = whenBit(CalendarAlarmLog.slotOf(event, alarmId), profile, CalendarAlarmInfo.isAllDay(event));
        if (!shouldRun(profile, alarmBit, kind, event.isTest(), now)) {
            return;
        }
        final String trigger = trigger(kind, alarmBit, event.isTest());
        final DeviceCalendars.EventDetails details = event.isTest()
            ? null : DeviceCalendars.getEventDetails(context, event.eventId);
        final Map<String, String> variables = variables(context, trigger, alarmBit, event, profile,
            details == null ? "" : details.location(), details == null ? "" : details.description(),
            snoozeCount, kind == Kind.SNOOZE ? snoozeMinutes : 0);
        final TaskerBridge.Status status = TaskerBridge.run(context, profile.taskerTask, variables);
        CalendarAlarmLog.recordTasker(context, event, profile, trigger, status);
    }

    /**
     * @param slot one of the alarm log's SLOT_ values
     * @return the {@link #WHEN_START} bit and so on for that alarm, 0 if unknown. The alarm at the
     * ring time is the one before the start when the profile has an offset; an all-day event
     * rings once, at its all-day time, which counts as its start.
     */
    @VisibleForTesting
    public static int whenBit(int slot, @Nullable CalendarProfile profile, boolean allDay) {
        return switch (slot) {
            case CalendarAlarmLog.SLOT_EARLY ->
                profile != null && profile.getOffsetMillis() > 0 && !allDay ? WHEN_BEFORE_START : WHEN_START;
            case CalendarAlarmLog.SLOT_START -> WHEN_START;
            case CalendarAlarmLog.SLOT_BEFORE_END -> WHEN_BEFORE_END;
            case CalendarAlarmLog.SLOT_END -> WHEN_END;
            default -> 0;
        };
    }

    /**
     * @return {@code true} if the profile's task starts: Tasker on in the profile (or its "Off
     * until" is over), a task picked, the alarm chosen under "When" and, for a snooze or the ring
     * after it, that switch on. A profile test starts it at every alarm.
     */
    @VisibleForTesting
    static boolean shouldRun(@Nullable CalendarProfile profile, int alarmBit, Kind kind, boolean test, long now) {
        if (profile == null || !profile.isTaskerOn(now) || profile.taskerTask == null
            || profile.taskerTask.trim().isEmpty()) {
            return false;
        }
        if (!test && (profile.taskerWhen & alarmBit) == 0) {
            return false;
        }
        return switch (kind) {
            case RING -> true;
            case SNOOZE -> profile.taskerOnSnooze;
            case SNOOZE_RING -> profile.taskerOnSnoozeRing;
        };
    }

    /** @return %mca_trigger: which alarm rang, or "snooze", "snooze_ring", "test" */
    @VisibleForTesting
    static String trigger(Kind kind, int alarmBit, boolean test) {
        return switch (kind) {
            case SNOOZE -> TRIGGER_SNOOZE;
            case SNOOZE_RING -> TRIGGER_SNOOZE_RING;
            case RING -> test ? TRIGGER_TEST : alarmName(alarmBit);
        };
    }

    /** @return %mca_alarm: the name of the alarm, for example "start" */
    @NonNull
    static String alarmName(int alarmBit) {
        return switch (alarmBit) {
            case WHEN_BEFORE_START -> TRIGGER_BEFORE_START;
            case WHEN_BEFORE_END -> TRIGGER_BEFORE_END;
            case WHEN_END -> TRIGGER_END;
            default -> TRIGGER_START;
        };
    }

    /**
     * @return the variables handed to the task, names without "%", in the order of the README
     */
    @VisibleForTesting
    static Map<String, String> variables(Context context, String trigger, int alarmBit, CalendarAlarmEvent event,
                                         CalendarProfile profile, String location, String description,
                                         int snoozeCount, int snoozeMinutes) {
        final boolean allDay = CalendarAlarmInfo.isAllDay(event);
        final Map<String, String> v = new LinkedHashMap<>();
        v.put("mca_trigger", trigger);
        v.put("mca_alarm", alarmName(alarmBit));
        v.put("mca_title", event.title == null ? "" : event.title);
        v.put("mca_location", location == null ? "" : location);
        v.put("mca_description", description == null ? "" : description);
        v.put("mca_start", String.valueOf(event.begin / 1000L));
        v.put("mca_end", event.end > 0 ? String.valueOf(event.end / 1000L) : "");
        v.put("mca_start_text", allDay ? "" : time(context, event.begin));
        v.put("mca_end_text", allDay || event.end <= 0 ? "" : time(context, event.end));
        v.put("mca_all_day", String.valueOf(allDay));
        v.put("mca_calendar", profile.calendarName == null ? "" : profile.calendarName);
        final String profileName = CalendarAlarmLog.displayName(profile);
        v.put("mca_profile", profileName == null ? "" : profileName);
        v.put("mca_snooze_count", String.valueOf(snoozeCount));
        v.put("mca_snooze_minutes", snoozeMinutes > 0 ? String.valueOf(snoozeMinutes) : "");
        v.put("mca_test", String.valueOf(event.isTest()));
        return v;
    }

    private static String time(Context context, long millis) {
        return DateFormat.getTimeFormat(context).format(new Date(millis));
    }
}
