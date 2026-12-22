// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.best.deskclock.R;
import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.uicomponents.toast.CustomToast;
import com.best.deskclock.utils.LogUtils;

import java.util.Calendar;

/**
 * "Test profile": rings the profile's alarm right away, with its sound, volume, vibration,
 * maximum duration and snooze lengths, on the full-screen alarm screen.
 *
 * <p>The test alarm is a normal one-time alarm, linked to the profile by an event row without a
 * calendar event ({@link CalendarAlarmEvent#TEST_EVENT_ID}). It also rings when the profile is
 * switched off or away from its Wi-Fi, never extends a calendar event, and is written to the
 * alarm log under its title "Test: profile". Calendar checks leave it alone and remove its row
 * once the alarm is gone.
 */
public final class CalendarProfileTester {

    private static final String TAG = "calendar_profile_test";

    private CalendarProfileTester() {
    }

    /** Starts the test alarm of the profile in the background. */
    public static void start(Context context, long profileId) {
        final Context appContext = context.getApplicationContext();
        CalendarAlarmSync.EXECUTOR.execute(() -> {
            final AlarmInstance instance = create(appContext, profileId, System.currentTimeMillis());
            if (instance != null) {
                ring(appContext, instance);
            } else {
                showFailed(appContext);
            }
        });
    }

    private static void showFailed(Context context) {
        AppExecutors.getMainThread().post(() -> CustomToast.show(context, R.string.calendar_alarm_test_failed));
    }

    /**
     * Creates the alarm, its instance due now and the row that links it to the profile. A test
     * of the same profile that is still ringing or snoozed is replaced.
     *
     * @return the instance to ring, or {@code null} if the profile no longer exists
     */
    @VisibleForTesting
    @Nullable
    static AlarmInstance create(Context context, long profileId, long now) {
        final AlarmInstance[] result = new AlarmInstance[1];
        CalendarAlarmSync.runExclusive(() -> {
            try {
                final ContentResolver cr = context.getContentResolver();
                final CalendarProfile profile = CalendarProfile.getProfile(cr, profileId);
                if (profile == null) {
                    return;
                }
                for (CalendarAlarmEvent old : CalendarAlarmEvent.getTestEvents(cr)) {
                    if (old.profileId == profileId) {
                        CalendarAlarmSync.deleteEventAndAlarm(context, old);
                    }
                }

                final Calendar time = Calendar.getInstance();
                time.setTimeInMillis(now);
                time.set(Calendar.SECOND, 0);
                time.set(Calendar.MILLISECOND, 0);

                final CalendarAlarmEvent event = new CalendarAlarmEvent(profileId,
                    CalendarAlarmEvent.TEST_EVENT_ID, now, title(context, profile));
                final Alarm alarm = new Alarm(time.get(Calendar.YEAR), time.get(Calendar.MONTH),
                    time.get(Calendar.DAY_OF_MONTH), time.get(Calendar.HOUR_OF_DAY), time.get(Calendar.MINUTE));
                CalendarAlarmSync.applyProfile(context, profile, event, alarm);
                alarm.enabled = true;
                alarm.addAlarm(cr);

                // The alarm at the start of an event: no countdown, no "event ended", no extending.
                event.startAlarmId = alarm.id;
                event.save(cr);

                final AlarmInstance instance = alarm.createInstanceAfter(time);
                instance.setAlarmTime(time);
                instance.addInstance(cr);
                // A reused instance number starts without the moved ring end of the old one.
                CalendarAlarmTimes.forget(context, instance.mId);
                CalendarAlarmTimes.setRealTime(context, instance.mId, time.getTimeInMillis());
                result[0] = instance;
                LogUtils.i("CalendarProfileTester: test alarm " + alarm.id + " for profile " + profileId);
            } catch (Throwable e) {
                LogUtils.e("CalendarProfileTester: could not create the test alarm", e);
            }
        });
        return result[0];
    }

    /** Rings the instance the way Android delivers a due alarm. */
    private static void ring(Context context, AlarmInstance instance) {
        final Intent intent = AlarmStateManager.createStateChangeIntent(context, TAG, instance,
            AlarmInstance.FIRED_STATE);
        try {
            // Started from the app while it is open, like the alarm manager starts it.
            context.startService(intent);
        } catch (Throwable e) {
            LogUtils.e("CalendarProfileTester: could not start the test alarm", e);
            showFailed(context);
        }
    }

    /** @return the alarm's title, for example "Test: Work" */
    static String title(Context context, CalendarProfile profile) {
        return context.getString(R.string.calendar_alarm_test_title, CalendarAlarmLog.displayName(profile));
    }

    /**
     * Removes the rows of test alarms that have been dismissed or ran out. Run by every
     * calendar check; there are rarely any rows.
     */
    static void removeFinished(Context context) {
        try {
            final ContentResolver cr = context.getContentResolver();
            for (CalendarAlarmEvent event : CalendarAlarmEvent.getTestEvents(cr)) {
                if (event.startAlarmId < 0 || Alarm.getAlarm(cr, event.startAlarmId) == null) {
                    event.delete(cr);
                }
            }
        } catch (Throwable e) {
            LogUtils.e("CalendarProfileTester: could not remove finished tests", e);
        }
    }
}
