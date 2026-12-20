// SPDX-License-Identifier: GPL-3.0-only
package com.best.deskclock;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ContentResolver;
import android.content.Intent;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.alarms.AlarmActivity;
import com.best.deskclock.alarms.AlarmService;
import com.best.deskclock.alarms.AlarmServiceTestHooks;
import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.Timer;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.settings.PreferencesKeys;
import com.best.deskclock.timer.ExpiredTimersActivity;
import com.best.deskclock.uidata.UiDataModel;
import com.best.deskclock.utils.NotificationUtils;
import com.best.deskclock.utils.PermissionUtils;
import com.best.deskclock.utils.RingingScreens;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowApplication;
import org.robolectric.shadows.ShadowSettings;

import java.util.Calendar;
import java.util.concurrent.TimeUnit;

/**
 * #102: without notification permission the ringing screens never open by themselves (they open
 * only through the full-screen intent of the ringing notification), so nothing can stop an alarm
 * or a timer from the lock screen. The app says so on every tab, opens the screen itself when it
 * may draw over other apps, and when it is opened while something rings.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class NotificationsOffTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();
    private final ContentResolver mCr = mContext.getContentResolver();
    private ShadowApplication mShadowApp;
    private Timer mTimer;

    @Before
    public void setUp() {
        mShadowApp = Shadows.shadowOf(mContext);
        mShadowApp.denyPermissions(Manifest.permission.POST_NOTIFICATIONS);
        ShadowSettings.setCanDrawOverlays(false);
        RingingScreens.resetForTest();
        DeskClockApplication.getDefaultSharedPreferences(mContext).edit()
            .putBoolean(PreferencesKeys.KEY_IS_FIRST_LAUNCH, false)
            .putBoolean(PreferencesKeys.KEY_ESSENTIAL_PERMISSIONS_GRANTED, true)
            .commit();
    }

    @After
    public void tearDown() {
        if (mTimer != null) {
            final Timer timer = DataModel.getDataModel().getTimer(mTimer.getId());
            if (timer != null) {
                DataModel.getDataModel().removeTimer(timer);
            }
        }
        ShadowSettings.setCanDrawOverlays(false);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private DeskClock openApp(UiDataModel.Tab tab) {
        DeskClockApplication.getDefaultSharedPreferences(mContext).edit()
            .putInt("selected_tab", tab.ordinal()).commit();
        final DeskClock activity = Robolectric.buildActivity(DeskClock.class).setup().get();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS);
        return activity;
    }

    private static View banner(DeskClock activity) {
        return activity.findViewById(R.id.notifications_off_banner);
    }

    /** The next activity the app started, skipping DeskClock itself. */
    private Intent nextStartedScreen() {
        Intent intent;
        do {
            intent = mShadowApp.getNextStartedActivity();
        } while (intent != null && intent.getComponent() != null
            && DeskClock.class.getName().equals(intent.getComponent().getClassName()));
        return intent;
    }

    private void clearStartedActivities() {
        while (mShadowApp.getNextStartedActivity() != null) {
            // Drop what earlier steps started.
        }
    }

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

    private ServiceController<AlarmService> ring(AlarmInstance instance) throws Exception {
        final ServiceController<AlarmService> controller = Robolectric.buildService(AlarmService.class).create();
        controller.get().onStartCommand(AlarmStateManager.createStateChangeIntent(mContext, "TEST",
            instance, AlarmInstance.FIRED_STATE), 0, 1);
        AlarmServiceTestHooks.awaitFireDecisions();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        return controller;
    }

    private void expireTimer() {
        mTimer = DataModel.getDataModel().addTimer(60_000L, "Tea", "60", false);
        DataModel.getDataModel().startTimer(DataModel.getDataModel().getTimer(mTimer.getId()));
        DataModel.getDataModel().expireTimer(null, DataModel.getDataModel().getTimer(mTimer.getId()));
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void theBannerShowsOnEveryTabWhileNotificationsAreOff() {
        for (UiDataModel.Tab tab : UiDataModel.Tab.values()) {
            final DeskClock activity = openApp(tab);
            final View banner = banner(activity);
            assertNotNull(banner);
            assertEquals("banner on " + tab, View.VISIBLE, banner.getVisibility());
            final TextView text = activity.findViewById(R.id.notifications_off_text);
            assertEquals(mContext.getString(R.string.notifications_off_banner), text.getText().toString());
        }
    }

    @Test
    public void theBannerGoesAwayByItselfOnceNotificationsAreAllowed() {
        final ActivityController<DeskClock> controller = Robolectric.buildActivity(DeskClock.class).setup();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(View.VISIBLE, banner(controller.get()).getVisibility());

        mShadowApp.grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        controller.pause().resume();

        assertEquals(View.GONE, banner(controller.get()).getVisibility());
    }

    /**
     * Notifications allowed, but the category of ringing alarms turned off in Android's settings:
     * the full-screen intent can't open the alarm screen either, so it counts as notifications off
     * (banner, Permissions warning, alarm screen opened directly).
     */
    @Test
    public void aBlockedRingingCategoryCountsAsNotificationsOff() throws Exception {
        mShadowApp.grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        final NotificationManager nm = mContext.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(NotificationUtils.FIRING_NOTIFICATION_CHANNEL_ID,
            "Ringing", NotificationManager.IMPORTANCE_NONE));
        assertFalse(PermissionUtils.areNotificationsEnabled(mContext));
        assertTrue(PermissionUtils.isNotificationPermissionGranted(mContext));
        assertEquals(View.VISIBLE, banner(openApp(UiDataModel.Tab.CLOCKS)).getVisibility());

        ShadowSettings.setCanDrawOverlays(true);
        final AlarmInstance instance = dueInstance();
        clearStartedActivities();
        final ServiceController<AlarmService> controller = ring(instance);
        final Intent intent = nextStartedScreen();
        assertNotNull("no alarm screen opened", intent);
        assertEquals(AlarmActivity.class.getName(), intent.getComponent().getClassName());
        controller.destroy();
    }

    @Test
    public void turnOnOpensTheNotificationSettingsOfTheApp() {
        final DeskClock activity = openApp(UiDataModel.Tab.CLOCKS);
        clearStartedActivities();

        activity.findViewById(R.id.notifications_off_button).performClick();

        final Intent intent = mShadowApp.getNextStartedActivity();
        assertNotNull(intent);
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, intent.getAction());
        assertEquals(mContext.getPackageName(), intent.getStringExtra(Settings.EXTRA_APP_PACKAGE));
    }

    @Test
    public void aRingingAlarmOpensItsScreenDirectlyWhenTheAppMayDrawOverOtherApps() throws Exception {
        ShadowSettings.setCanDrawOverlays(true);
        final AlarmInstance instance = dueInstance();
        clearStartedActivities();

        final ServiceController<AlarmService> controller = ring(instance);

        final Intent intent = nextStartedScreen();
        assertNotNull("no alarm screen opened", intent);
        assertEquals(AlarmActivity.class.getName(), intent.getComponent().getClassName());
        assertEquals(instance.mId, AlarmInstance.getId(intent.getData()));
        assertTrue((intent.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK) != 0);
        controller.destroy();
    }

    @Test
    public void withoutDisplayOverOtherAppsNothingIsStartedFromTheBackground() throws Exception {
        final AlarmInstance instance = dueInstance();
        clearStartedActivities();

        final ServiceController<AlarmService> controller = ring(instance);

        assertNull(nextStartedScreen());
        controller.destroy();
    }

    /** #106: the app is open when the alarm starts: its screen opens at once, no overlay needed. */
    @Test
    public void anAlarmThatRingsWhileTheAppIsOpenOpensItsScreenAtOnce() throws Exception {
        final AlarmInstance instance = dueInstance();
        final ActivityController<DeskClock> app = Robolectric.buildActivity(DeskClock.class).setup();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        clearStartedActivities();

        final ServiceController<AlarmService> service = ring(instance);

        final Intent intent = nextStartedScreen();
        assertNotNull("no alarm screen while the app is open", intent);
        assertEquals(AlarmActivity.class.getName(), intent.getComponent().getClassName());
        assertEquals(instance.mId, AlarmInstance.getId(intent.getData()));
        // Coming back to the app does not open it a second time.
        app.pause().resume();
        assertNull(nextStartedScreen());
        service.destroy();
    }

    /** #106: the same for a timer that expires while the app is open. */
    @Test
    public void aTimerThatExpiresWhileTheAppIsOpenOpensItsScreenAtOnce() {
        openApp(UiDataModel.Tab.TIMERS);
        clearStartedActivities();

        expireTimer();

        final Intent intent = nextStartedScreen();
        assertNotNull("no timer screen while the app is open", intent);
        assertEquals(ExpiredTimersActivity.class.getName(), intent.getComponent().getClassName());
    }

    /** #106: after Home nothing is started from the background without the overlay permission. */
    @Test
    public void afterHomeAnAlarmStillOpensNothingFromTheBackground() throws Exception {
        final AlarmInstance instance = dueInstance();
        final ActivityController<DeskClock> app = Robolectric.buildActivity(DeskClock.class).setup();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        app.pause().stop();
        clearStartedActivities();

        final ServiceController<AlarmService> service = ring(instance);

        assertNull(nextStartedScreen());
        service.destroy();
    }

    @Test
    public void withNotificationsAllowedTheFullScreenIntentOpensTheScreenInstead() throws Exception {
        mShadowApp.grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        ShadowSettings.setCanDrawOverlays(true);
        final AlarmInstance instance = dueInstance();
        clearStartedActivities();

        final ServiceController<AlarmService> controller = ring(instance);

        assertNull(nextStartedScreen());
        controller.destroy();
    }

    @Test
    public void anExpiredTimerOpensItsScreenDirectlyWhenTheAppMayDrawOverOtherApps() {
        ShadowSettings.setCanDrawOverlays(true);
        clearStartedActivities();

        expireTimer();

        final Intent intent = nextStartedScreen();
        assertNotNull("no timer screen opened", intent);
        assertEquals(ExpiredTimersActivity.class.getName(), intent.getComponent().getClassName());
    }

    @Test
    public void openingTheAppWhileAnAlarmRingsOpensTheAlarmScreenOnce() throws Exception {
        final AlarmInstance instance = dueInstance();
        final ServiceController<AlarmService> service = ring(instance);
        clearStartedActivities();

        final ActivityController<DeskClock> app = Robolectric.buildActivity(DeskClock.class).setup();
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        final Intent intent = nextStartedScreen();
        assertNotNull("no alarm screen opened", intent);
        assertEquals(AlarmActivity.class.getName(), intent.getComponent().getClassName());
        assertEquals(instance.mId, AlarmInstance.getId(intent.getData()));

        // Back from the alarm screen leads into the app, not straight back to the alarm screen.
        app.pause().resume();
        assertNull(nextStartedScreen());
        service.destroy();
    }

    @Test
    public void afterHomeOrBackTheAlarmScreenOpensAgainWhenTheAppComesToTheFront() throws Exception {
        final AlarmInstance instance = dueInstance();
        final ServiceController<AlarmService> service = ring(instance);
        final ActivityController<DeskClock> app = Robolectric.buildActivity(DeskClock.class).setup();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        clearStartedActivities();

        // Home or Back: no screen of the app is shown any more, the alarm still rings.
        app.pause().stop();
        app.start().resume();
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        final Intent intent = nextStartedScreen();
        assertNotNull("no alarm screen after the app came back to the front", intent);
        assertEquals(AlarmActivity.class.getName(), intent.getComponent().getClassName());
        assertEquals(instance.mId, AlarmInstance.getId(intent.getData()));
        service.destroy();
    }

    @Test
    public void afterHomeOrBackTheTimerScreenOpensAgainWhenTheAppComesToTheFront() {
        expireTimer();
        final ActivityController<DeskClock> app = Robolectric.buildActivity(DeskClock.class).setup();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        clearStartedActivities();

        app.pause().stop();
        app.start().resume();
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        final Intent intent = nextStartedScreen();
        assertNotNull("no timer screen after the app came back to the front", intent);
        assertEquals(ExpiredTimersActivity.class.getName(), intent.getComponent().getClassName());
    }

    @Test
    public void openingTheAppWhileATimerRingsOpensTheTimerScreen() {
        expireTimer();
        clearStartedActivities();

        openApp(UiDataModel.Tab.CLOCKS);

        final Intent intent = nextStartedScreen();
        assertNotNull("no timer screen opened", intent);
        assertEquals(ExpiredTimersActivity.class.getName(), intent.getComponent().getClassName());
    }
}
