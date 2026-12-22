// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.controller;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.content.Intent;
import android.net.Uri;
import android.os.Looper;
import android.provider.AlarmClock;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClock;
import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.SettingsDAO;
import com.best.deskclock.data.Timer;
import com.best.deskclock.settings.PreferencesKeys;
import com.best.deskclock.timer.TimerFragment;
import com.best.deskclock.timer.TimerService;
import com.best.deskclock.uidata.UiDataModel;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Requests of other apps and of the voice assistant (AlarmClock intents): set, show and dismiss
 * timers, show the alarms. Wrong values change nothing and never crash.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class HandleApiCallsTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();

    @Before
    public void setUp() {
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        removeTimers();
    }

    @After
    public void tearDown() {
        removeTimers();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
    }

    private static void removeTimers() {
        for (Timer timer : new ArrayList<>(timers())) {
            DataModel.getDataModel().removeTimer(timer);
        }
    }

    private static List<Timer> timers() {
        return DataModel.getDataModel().getTimers();
    }

    /** @return the screen the request opened, or null. */
    private Intent send(Intent intent) {
        final HandleApiCalls activity =
            Robolectric.buildActivity(HandleApiCalls.class, intent).create().get();
        assertTrue("the invisible activity stays open", activity.isFinishing());
        return Shadows.shadowOf(activity).getNextStartedActivity();
    }

    private static Intent setTimer(int seconds) {
        return new Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, seconds);
    }

    @Test
    public void setTimerStartsANamedTimerAndShowsIt() {
        UiDataModel.getUiDataModel().setSelectedTab(UiDataModel.Tab.CLOCKS);
        final Intent opened = send(setTimer(90).putExtra(AlarmClock.EXTRA_MESSAGE, "Tea"));
        assertEquals(1, timers().size());
        final Timer timer = timers().get(0);
        assertEquals(90_000L, timer.getLength());
        assertEquals("Tea", timer.getLabel());
        assertTrue(timer.isRunning());
        assertNotNull(opened);
        assertEquals(DeskClock.class.getName(), opened.getComponent().getClassName());
        assertEquals(timer.getId(), opened.getIntExtra(TimerService.EXTRA_TIMER_ID, -1));
        assertEquals(UiDataModel.Tab.TIMERS, UiDataModel.getUiDataModel().getSelectedTab());
    }

    @Test
    public void setTimerWithoutUiOpensNothing() {
        assertNull(send(setTimer(60).putExtra(AlarmClock.EXTRA_SKIP_UI, true)));
        assertEquals(1, timers().size());
        assertTrue(timers().get(0).isRunning());
        assertTrue("a timer nobody sees is deleted after use", timers().get(0).getDeleteAfterUse());
    }

    @Test
    public void setTimerReusesAnEqualStoppedTimer() {
        final int id = DataModel.getDataModel().addTimer(60_000L, "Tea", "60", false).getId();
        send(setTimer(60).putExtra(AlarmClock.EXTRA_MESSAGE, "Tea"));
        assertEquals(1, timers().size());
        assertEquals(id, timers().get(0).getId());
        assertTrue(timers().get(0).isRunning());

        // It runs now, so the next request gets its own timer.
        send(setTimer(60).putExtra(AlarmClock.EXTRA_MESSAGE, "Tea"));
        assertEquals(2, timers().size());
    }

    @Test
    public void setTimerWithoutALengthOpensTheSetup() {
        final Intent opened = send(new Intent(AlarmClock.ACTION_SET_TIMER));
        assertTrue(timers().isEmpty());
        assertTrue(opened.filterEquals(TimerFragment.createTimerSetupIntent(mContext)));
        assertEquals(TimerFragment.createTimerSetupIntent(mContext).getExtras().keySet(),
            opened.getExtras().keySet());
    }

    @Test
    public void wrongLengthsSetNoTimer() {
        assertNull(send(setTimer(0)));
        assertNull(send(setTimer(-5)));
        assertNull(send(setTimer(Integer.MIN_VALUE)));
        // Text instead of a number.
        assertNull(send(new Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, "ten")));
        assertTrue(timers().isEmpty());
    }

    @Test
    public void aWrongLabelIsLeftOut() {
        send(setTimer(60).putExtra(AlarmClock.EXTRA_MESSAGE, 7));
        assertEquals(1, timers().size());
        assertEquals("", timers().get(0).getLabel());
    }

    @Test
    public void dismissTimerResetsOnlyTheTimerOfTheAddress() {
        final Timer tea = DataModel.getDataModel().addTimer(60_000L, "Tea", "60", false);
        final Timer pasta = DataModel.getDataModel().addTimer(60_000L, "Pasta", "60", false);
        DataModel.getDataModel().startTimer(tea);
        DataModel.getDataModel().startTimer(pasta);
        assertNull(send(new Intent(AlarmClock.ACTION_DISMISS_TIMER)
            .setData(Uri.parse("timer:/" + tea.getId()))));
        assertTrue(DataModel.getDataModel().getTimer(tea.getId()).isReset());
        assertTrue(DataModel.getDataModel().getTimer(pasta.getId()).isRunning());

        // Unknown or unreadable: nothing changes.
        send(new Intent(AlarmClock.ACTION_DISMISS_TIMER).setData(Uri.parse("timer:/99999")));
        send(new Intent(AlarmClock.ACTION_DISMISS_TIMER).setData(Uri.parse("timer:/pasta")));
        assertTrue(DataModel.getDataModel().getTimer(pasta.getId()).isRunning());
    }

    @Test
    public void dismissTimerWithoutAnAddressResetsAllExpiredTimers() {
        final Timer expired = DataModel.getDataModel().addTimer(1000L, "Tea", "60", false);
        final Timer running = DataModel.getDataModel().addTimer(60_000L, "Pasta", "60", false);
        DataModel.getDataModel().startTimer(expired);
        DataModel.getDataModel().startTimer(running);
        DataModel.getDataModel().expireTimer(null, DataModel.getDataModel().getTimer(expired.getId()));
        assertTrue(DataModel.getDataModel().getTimer(expired.getId()).isExpired());

        send(new Intent(AlarmClock.ACTION_DISMISS_TIMER));
        assertTrue(DataModel.getDataModel().getTimer(expired.getId()).isReset());
        assertTrue(DataModel.getDataModel().getTimer(running.getId()).isRunning());
    }

    @Test
    public void showTimersOpensTheNewestTimer() {
        DataModel.getDataModel().addTimer(60_000L, "Tea", "60", false);
        final Intent opened = send(new Intent(AlarmClock.ACTION_SHOW_TIMERS));
        assertEquals(timers().get(timers().size() - 1).getId(),
            opened.getIntExtra(TimerService.EXTRA_TIMER_ID, -1));
        assertEquals(UiDataModel.Tab.TIMERS, UiDataModel.getUiDataModel().getSelectedTab());
    }

    @Test
    public void showAlarmsOpensTheCalendarTab() {
        UiDataModel.getUiDataModel().setSelectedTab(UiDataModel.Tab.CLOCKS);
        final Intent opened = send(new Intent(AlarmClock.ACTION_SHOW_ALARMS));
        assertEquals(DeskClock.class.getName(), opened.getComponent().getClassName());
        assertEquals(UiDataModel.Tab.CALENDAR_ALARM, UiDataModel.getUiDataModel().getSelectedTab());
    }

    /** Normal alarms were removed: the app does not offer to set one, and a direct request is ignored. */
    @Test
    public void setAlarmIsNotOffered() {
        final Intent setAlarm = new Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, 7).putExtra(AlarmClock.EXTRA_MINUTES, 30);
        assertTrue(mContext.getPackageManager()
            .queryIntentActivities(new Intent(setAlarm).setPackage(mContext.getPackageName()), 0).isEmpty());
        assertFalse(mContext.getPackageManager().queryIntentActivities(
            new Intent(AlarmClock.ACTION_SET_TIMER).setPackage(mContext.getPackageName()), 0).isEmpty());
        assertNull(send(setAlarm));
        assertTrue(com.best.deskclock.provider.Alarm.getAlarms(mContext.getContentResolver(), null).isEmpty());
        assertTrue(timers().isEmpty());
    }

    @Test
    public void aRequestWithoutAnActionIsIgnored() {
        assertNull(send(new Intent()));
        assertTrue(timers().isEmpty());
    }

    /** A hidden tab comes back when a request needs it. */
    @Test
    public void aHiddenTimerTabIsShownAgain() {
        final android.content.SharedPreferences prefs =
            DeskClockApplication.getDefaultSharedPreferences(mContext);
        prefs.edit().putStringSet(PreferencesKeys.KEY_VISIBLE_TABS,
            Set.of(com.best.deskclock.settings.PreferencesDefaultValues.VISIBLE_TAB_CALENDAR_ALARM)).commit();
        send(setTimer(60));
        assertEquals(Set.of(com.best.deskclock.settings.PreferencesDefaultValues.VISIBLE_TAB_CALENDAR_ALARM,
            com.best.deskclock.settings.PreferencesDefaultValues.VISIBLE_TAB_TIMER), SettingsDAO.getVisibleTabs(prefs));
    }
}
