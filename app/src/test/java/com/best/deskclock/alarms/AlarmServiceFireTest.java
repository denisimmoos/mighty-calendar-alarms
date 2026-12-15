// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.alarms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;

import java.util.Calendar;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Issue #49: the decision before an alarm rings (calendar rules, Wi-Fi with its wait for a fresh
 * scan) runs off the main thread when AlarmService gets the FIRED state change, the way
 * AlarmManager delivers it.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class AlarmServiceFireTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();
    private final ContentResolver mCr = mContext.getContentResolver();

    private AlarmInstance dueInstance() {
        final Calendar now = Calendar.getInstance();
        final Alarm alarm = new Alarm(now.get(Calendar.YEAR), now.get(Calendar.MONTH),
            now.get(Calendar.DAY_OF_MONTH), now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE));
        alarm.enabled = true;
        alarm.addAlarm(mCr);
        final AlarmInstance instance = alarm.createInstanceAfter(Calendar.getInstance());
        instance.setAlarmTime(now);
        instance.addInstance(mCr);
        return instance;
    }

    private static void awaitDecisions() throws Exception {
        AlarmService.FIRE_DECISIONS.submit(() -> { }).get(10, TimeUnit.SECONDS);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void theDecisionRunsOffTheMainThreadAndTheAlarmThenRings() throws Exception {
        final AlarmInstance instance = dueInstance();
        final AtomicBoolean blocked = new AtomicBoolean(true);
        // Hold the decision thread, so onStartCommand can be checked before it decides.
        AlarmService.FIRE_DECISIONS.execute(() -> {
            while (blocked.get()) {
                Thread.onSpinWait();
            }
        });

        final ServiceController<AlarmService> controller = Robolectric.buildService(AlarmService.class).create();
        final Intent fire = AlarmStateManager.createStateChangeIntent(mContext, "TEST", instance,
            AlarmInstance.FIRED_STATE);
        controller.get().onStartCommand(fire, 0, 1);

        // onStartCommand returned without deciding on the main thread.
        assertNotEquals(AlarmInstance.FIRED_STATE,
            AlarmInstance.getInstance(mCr, instance.mId).mAlarmState);
        // But it is already in the foreground, while Android still allows it.
        assertNotNull(Shadows.shadowOf(controller.get()).getLastForegroundNotification());

        blocked.set(false);
        awaitDecisions();

        assertEquals(AlarmInstance.FIRED_STATE, AlarmInstance.getInstance(mCr, instance.mId).mAlarmState);
        controller.destroy();
    }

    /**
     * #98: Android 8 sends a full-screen intent only for a new notification, not for an update.
     * The ringing notification must be a new post, not an update of the "checking" notice, and
     * the service stays in the foreground the whole time.
     */
    @Test
    public void theRingingNotificationIsANewPostNotAnUpdateOfTheCheckingNotice() throws Exception {
        Shadows.shadowOf((android.app.Application) mContext)
            .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS);
        final AlarmInstance instance = dueInstance();
        final ServiceController<AlarmService> controller = Robolectric.buildService(AlarmService.class).create();
        final AlarmService service = controller.get();
        service.onStartCommand(AlarmStateManager.createStateChangeIntent(mContext, "TEST", instance,
            AlarmInstance.FIRED_STATE), 0, 1);
        final int checkingId = Shadows.shadowOf(service).getLastForegroundNotificationId();
        final java.util.Set<Integer> activeBefore = new java.util.HashSet<>();
        for (android.service.notification.StatusBarNotification n
                : mContext.getSystemService(android.app.NotificationManager.class).getActiveNotifications()) {
            activeBefore.add(n.getId());
        }
        assertTrue(activeBefore.contains(checkingId));

        awaitDecisions();

        assertEquals(AlarmInstance.FIRED_STATE, AlarmInstance.getInstance(mCr, instance.mId).mAlarmState);
        final int ringingId = Shadows.shadowOf(service).getLastForegroundNotificationId();
        assertEquals(AlarmNotifications.ALARM_FIRING_NOTIFICATION_ID, ringingId);
        assertFalse("the ringing notification only updated an active one", activeBefore.contains(ringingId));
        assertNotNull(Shadows.shadowOf(service).getLastForegroundNotification()
            .fullScreenIntent);
        assertFalse(Shadows.shadowOf(service).isForegroundStopped());
        controller.destroy();
    }

    /**
     * #99: a decision that throws (Wi-Fi, calendar, database) still rings the alarm, and the
     * alarm log says why.
     */
    @Test
    public void aDecisionThatThrowsStillRingsAndIsLogged() throws Exception {
        final AlarmInstance instance = dueInstance();
        final ServiceController<AlarmService> controller = Robolectric.buildService(AlarmService.class).create();
        final AlarmService service = controller.get();
        AlarmService.sDecide = (context, intent) -> {
            throw new IllegalStateException("decision failed");
        };
        try {
            service.onStartCommand(AlarmStateManager.createStateChangeIntent(mContext, "TEST", instance,
                AlarmInstance.FIRED_STATE), 0, 1);
            awaitDecisions();
        } finally {
            AlarmService.sDecide = AlarmStateManager::handleIntent;
        }

        assertEquals(AlarmInstance.FIRED_STATE, AlarmInstance.getInstance(mCr, instance.mId).mAlarmState);
        assertFalse("nothing rings", Shadows.shadowOf(service).isStoppedBySelf());
        boolean logged = false;
        for (com.best.deskclock.mighty.calendar.CalendarAlarmLog.Entry entry
                : com.best.deskclock.mighty.calendar.CalendarAlarmLog.getEntries(mContext,
                    com.best.deskclock.provider.CalendarProfile.INVALID_ID)) {
            if (com.best.deskclock.mighty.calendar.CalendarAlarmLog.RANG.equals(entry.type)
                && com.best.deskclock.mighty.calendar.CalendarAlarmLog.RANG_DECISION_FAILED.equals(entry.details)) {
                logged = true;
                assertTrue(com.best.deskclock.mighty.calendar.CalendarAlarmLog.describeOutcome(mContext, entry)
                    .contains(mContext.getString(com.best.deskclock.R.string.alarm_log_rang_decision_failed)));
            }
        }
        assertTrue("no log entry for the failed decision", logged);
        controller.destroy();
    }

    @Test
    public void whenNothingRingsTheCheckingNoticeGoesAway() throws Exception {
        final ServiceController<AlarmService> controller = Robolectric.buildService(AlarmService.class).create();
        final AlarmService service = controller.get();
        // An instance that no longer exists: the decision ends with nothing to ring.
        final AlarmInstance gone = dueInstance();
        AlarmInstance.deleteInstance(mCr, gone.mId);
        service.onStartCommand(AlarmStateManager.createStateChangeIntent(mContext, "TEST", gone,
            AlarmInstance.FIRED_STATE), 0, 1);
        assertNotNull(Shadows.shadowOf(service).getLastForegroundNotification());

        awaitDecisions();

        assertTrue(Shadows.shadowOf(service).isForegroundStopped());
        assertTrue(Shadows.shadowOf(service).isStoppedBySelf());
        controller.destroy();
    }

    @Test
    public void aStopForAnotherAlarmDoesNotStopTheServiceWhileADecisionRuns() throws Exception {
        final AlarmInstance instance = dueInstance();
        final AtomicBoolean blocked = new AtomicBoolean(true);
        AlarmService.FIRE_DECISIONS.execute(() -> {
            while (blocked.get()) {
                Thread.onSpinWait();
            }
        });

        final ServiceController<AlarmService> controller = Robolectric.buildService(AlarmService.class).create();
        final AlarmService service = controller.get();
        service.onStartCommand(AlarmStateManager.createStateChangeIntent(mContext, "TEST", instance,
            AlarmInstance.FIRED_STATE), 0, 1);
        // Nothing rings yet: a stop request would otherwise end the service before the decision.
        service.onStartCommand(new Intent(mContext, AlarmService.class)
            .setAction(AlarmService.STOP_ALARM_ACTION)
            .setData(AlarmInstance.getContentUri(instance.mId)), 0, 2);
        assertFalse(Shadows.shadowOf(service).isStoppedBySelf());

        blocked.set(false);
        awaitDecisions();
        assertTrue(AlarmInstance.getInstance(mCr, instance.mId) != null);
        controller.destroy();
    }
}
