// SPDX-License-Identifier: GPL-3.0-only
package com.best.deskclock.mighty.mute;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.ContentResolver;
import android.content.Intent;
import android.os.Looper;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.alarms.AlarmService;
import com.best.deskclock.alarms.AlarmServiceTestHooks;
import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.Timer;
import com.best.deskclock.mighty.calendar.CalendarAlarmLog;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.widgets.QuietTimeWidgetReceiver;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;

import java.util.Calendar;
import java.util.concurrent.TimeUnit;

/**
 * #109: switching the app off (Global off) stops every ringing alarm at once and cancels every
 * snoozed one, as dismissed with "app switched off" in the log, whichever way it is switched off.
 * Timers keep ringing, and Mute stops nothing.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class AppOffStopsAlarmsTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();
    private final ContentResolver mCr = mContext.getContentResolver();
    private ServiceController<AlarmService> mService;
    private Timer mTimer;

    @After
    public void tearDown() throws Exception {
        GlobalMuteController.disableOff(mContext);
        GlobalMuteController.disable(mContext);
        if (mService != null) {
            mService.destroy();
        }
        if (mTimer != null) {
            final Timer timer = DataModel.getDataModel().getTimer(mTimer.getId());
            if (timer != null) {
                DataModel.getDataModel().removeTimer(timer);
            }
        }
        drain();
    }

    private static void drain() throws Exception {
        AppExecutors.getDiskIO().submit(() -> { }).get();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private AlarmInstance instance(int state) {
        final Calendar now = Calendar.getInstance();
        final Alarm alarm = new Alarm(now.get(Calendar.YEAR), now.get(Calendar.MONTH),
            now.get(Calendar.DAY_OF_MONTH), now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE));
        alarm.enabled = true;
        alarm.addAlarm(mCr);
        final AlarmInstance instance = alarm.createInstanceAfter(Calendar.getInstance());
        instance.setAlarmTime(now);
        instance.mAlarmState = state;
        instance.addInstance(mCr);
        return instance;
    }

    /** An alarm that is ringing now, through the real AlarmService. */
    private AlarmInstance ringing() throws Exception {
        final AlarmInstance instance = instance(AlarmInstance.SILENT_STATE);
        mService = Robolectric.buildService(AlarmService.class).create();
        mService.get().onStartCommand(AlarmStateManager.createStateChangeIntent(mContext, "TEST",
            instance, AlarmInstance.FIRED_STATE), 0, 1);
        AlarmServiceTestHooks.awaitFireDecisions();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        final AlarmInstance fired = AlarmInstance.getInstance(mCr, instance.mId);
        assertNotNull(fired);
        assertEquals(AlarmInstance.FIRED_STATE, fired.mAlarmState);
        return fired;
    }

    private void assertStoppedForAppOff(AlarmInstance instance) {
        assertNull("alarm " + instance.mId + " still there", AlarmInstance.getInstance(mCr, instance.mId));
        int entries = 0;
        for (CalendarAlarmLog.Entry entry : CalendarAlarmLog.getEntries(mContext, CalendarProfile.INVALID_ID)) {
            if (CalendarAlarmLog.DISMISSED.equals(entry.type)
                && CalendarAlarmLog.DISMISSED_APP_OFF.equals(entry.details)) {
                entries++;
            }
        }
        assertTrue("no 'app switched off' entry in the alarm log", entries > 0);
    }

    @Test
    public void switchingOffStopsTheRingingAlarm() throws Exception {
        final AlarmInstance alarm = ringing();

        GlobalMuteController.setOff(mContext, true);
        drain();

        assertStoppedForAppOff(alarm);
    }

    @Test
    public void switchingOffCancelsASnoozedAlarm() throws Exception {
        final AlarmInstance snoozed = instance(AlarmInstance.SNOOZE_STATE);

        GlobalMuteController.setOff(mContext, true);
        drain();

        assertStoppedForAppOff(snoozed);
    }

    @Test
    public void offUntilStopsTheRingingAlarmToo() throws Exception {
        final AlarmInstance alarm = ringing();

        GlobalMuteController.offUntil(mContext, System.currentTimeMillis() + TimeUnit.HOURS.toMillis(1));
        drain();

        assertStoppedForAppOff(alarm);
    }

    @Test
    public void theWidgetOffButtonStopsTheRingingAlarm() throws Exception {
        final AlarmInstance alarm = ringing();

        new QuietTimeWidgetReceiver().onReceive(mContext,
            new Intent("com.best.deskclock.widgets.QUIET_TOGGLE_OFF"));
        drain();

        assertTrue(GlobalMuteController.isOffActive(mContext));
        assertStoppedForAppOff(alarm);
    }

    @Test
    public void muteStopsNothing() throws Exception {
        final AlarmInstance alarm = ringing();

        GlobalMuteController.setMuted(mContext, true);
        drain();

        final AlarmInstance still = AlarmInstance.getInstance(mCr, alarm.mId);
        assertNotNull(still);
        assertEquals(AlarmInstance.FIRED_STATE, still.mAlarmState);
    }

    @Test
    public void switchingOnAgainStopsNothing() throws Exception {
        final AlarmInstance snoozed = instance(AlarmInstance.SNOOZE_STATE);

        GlobalMuteController.setOff(mContext, false);
        drain();

        assertNotNull(AlarmInstance.getInstance(mCr, snoozed.mId));
    }

    @Test
    public void aRingingTimerKeepsRinging() throws Exception {
        mTimer = DataModel.getDataModel().addTimer(60_000L, "Tea", "60", false);
        DataModel.getDataModel().startTimer(DataModel.getDataModel().getTimer(mTimer.getId()));
        DataModel.getDataModel().expireTimer(null, DataModel.getDataModel().getTimer(mTimer.getId()));
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        GlobalMuteController.setOff(mContext, true);
        drain();

        assertTrue(DataModel.getDataModel().getTimer(mTimer.getId()).isExpired());
    }
}
