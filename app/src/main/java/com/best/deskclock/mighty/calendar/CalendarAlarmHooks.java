// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.Context;

import androidx.annotation.Nullable;

import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.mighty.mute.GlobalMuteController;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.utils.LogUtils;

import java.util.Calendar;
import java.util.Collections;
import java.util.List;

/**
 * The calendar decisions taken when an alarm is about to ring, in one place:
 * the real time in the repeated hour of autumn, the Wi-Fi condition, another profile taking
 * over, and earlier snoozed alarms of the same event that this one replaces.
 * {@link AlarmStateManager#setFiredState} acts on the {@link Decision}.
 */
public final class CalendarAlarmHooks {

    private CalendarAlarmHooks() {
    }

    /** What to do with an alarm that is about to ring. */
    public static final class Decision {

        public enum Action {
            /** Ring now. */
            RING,
            /** Ring with another profile, because this profile's Wi-Fi is not near. */
            HAND_OVER,
            /** Stay quiet: the Wi-Fi condition is not met. The alarm is used up. */
            SKIP,
            /** Stay quiet: Settings > Quiet time > Global off is on. The alarm is used up. */
            GLOBAL_OFF,
            /** Too early (repeated hour of autumn): ring at {@link #waitUntil}. */
            WAIT
        }

        public final Action action;
        /** For {@link Action#WAIT}: the real moment to ring. */
        @Nullable
        public final Calendar waitUntil;
        /** For {@link Action#SKIP}: why it stays quiet. */
        @Nullable
        public final CalendarWifi.Result skipReason;
        /** For ring and hand-over: the details of the alarm log's "rang" entry, or null. */
        @Nullable
        public final String logDetails;
        /** Earlier snoozed alarms of the same event that this one replaces; the caller deletes them. */
        public final List<AlarmInstance> replaced;

        private Decision(Action action, @Nullable Calendar waitUntil, @Nullable CalendarWifi.Result skipReason,
                         @Nullable String logDetails, List<AlarmInstance> replaced) {
            this.action = action;
            this.waitUntil = waitUntil;
            this.skipReason = skipReason;
            this.logDetails = logDetails;
            this.replaced = replaced;
        }

        public boolean rings() {
            return action == Action.RING || action == Action.HAND_OVER;
        }
    }

    /**
     * Decides what happens with an alarm that is about to ring. An alarm that already rings is
     * not checked again (only the snoozes it replaces are looked up). A snoozed early or start
     * alarm still rings once after its event has ended: it was snoozed on purpose.
     */
    public static Decision beforeFire(Context context, AlarmInstance instance) {
        final boolean wasFiring = instance.mAlarmState == AlarmInstance.FIRED_STATE;
        String details = null;
        Decision.Action action = Decision.Action.RING;
        if (!wasFiring) {
            // The clock time can be an hour early in the repeated hour of autumn: wait for the
            // real moment.
            final Calendar real = CalendarAlarmTimes.getRealTime(context, instance);
            if (AlarmStateManager.firesBeforeRealTime(instance.getAlarmTime(), real, System.currentTimeMillis())) {
                LogUtils.i("Alarm instance " + instance.mId + " fired before its real time, waits until " + real.getTime());
                return new Decision(Decision.Action.WAIT, real, null, null, Collections.emptyList());
            }

            // Global off: no alarm rings, snoozed ones neither. A test of a profile still rings.
            if (GlobalMuteController.isOffActive(context) && !isTest(context, instance)) {
                LogUtils.i("Calendar alarm instance " + instance.mId + " stays quiet: global off");
                return new Decision(Decision.Action.GLOBAL_OFF, null, null, null, Collections.emptyList());
            }

            // A calendar profile may only ring near certain Wi-Fi networks. A snoozed alarm
            // already rang near them: it rings again wherever the phone is now (Denis 2026-12-05).
            CalendarWifi.Result skip = instance.mAlarmState == AlarmInstance.SNOOZE_STATE
                ? null : CalendarWifiGate.shouldSkip(context, instance);
            if (skip == CalendarWifi.Result.NO_SCAN) {
                // No Wi-Fi scan possible (deep sleep): it rings, and the log says so.
                details = CalendarAlarmLog.RANG_WIFI_UNCHECKED;
                skip = null;
            }
            if (skip != null) {
                // Another profile further down that matches the event may ring instead.
                final CalendarProfile instead = CalendarAlarmFallback.takeOver(context, instance);
                if (instead == null) {
                    LogUtils.i("Calendar alarm instance " + instance.mId + " stays quiet: " + skip);
                    return new Decision(Decision.Action.SKIP, null, skip, null, Collections.emptyList());
                }
                action = Decision.Action.HAND_OVER;
                details = CalendarAlarmLog.RANG_FALLBACK_PREFIX
                    + (instead.name.isEmpty() ? instead.calendarName : instead.name);
            }
        }

        // This calendar alarm takes over from earlier alarms of its event that are still snoozed,
        // so they don't ring again later.
        final List<AlarmInstance> replaced = CalendarAlarmSlots.getReplacedSnoozes(context, instance);
        for (AlarmInstance old : replaced) {
            LogUtils.i("Calendar alarm instance " + old.mId + " replaced by " + instance.mId);
            CalendarAlarmLog.record(context, old, CalendarAlarmLog.REPLACED, 0, null);
        }
        return new Decision(action, null, null, details, replaced);
    }

    private static boolean isTest(Context context, AlarmInstance instance) {
        final com.best.deskclock.provider.CalendarAlarmEvent event = com.best.deskclock.provider.CalendarAlarmEvent
            .getEventForAlarm(context.getContentResolver(), instance.mAlarmId);
        return event != null && event.isTest();
    }
}
