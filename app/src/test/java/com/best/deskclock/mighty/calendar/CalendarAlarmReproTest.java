// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;

import android.Manifest;
import android.app.Application;
import android.content.ContentResolver;
import android.provider.CalendarContract;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClock;
import com.best.deskclock.alarms.AlarmActivity;
import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.provider.Alarm;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.Calendar;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class CalendarAlarmReproTest {

    private Application mContext;
    private ContentResolver mCr;
    private CalendarProfile mProfile;

    @Before
    public void setUp() {
        mContext = ApplicationProvider.getApplicationContext();
        mCr = mContext.getContentResolver();
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.READ_CALENDAR);
        Robolectric.setupContentProvider(CalendarAlarmSyncTest.FakeCalendarProvider.class, CalendarContract.AUTHORITY);
        mProfile = new CalendarProfile();
        mProfile.name = "🔕 Profil";
        mProfile.calendarId = 7;
        mProfile.calendarName = "Personal";
        mProfile.accountName = "me@example.com";
        mProfile.titleRegex = "🔕";
        mProfile.addProfile(mCr);
        final Calendar c = Calendar.getInstance();
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.HOUR_OF_DAY, 2);
        CalendarAlarmSyncTest.clearEvents();
        CalendarAlarmSyncTest.CALENDARS.put(7L, "me@example.com");
        CalendarAlarmSyncTest.addEvent(1, 7, c.getTimeInMillis(), "🔕 Aufstehen %s 100%");
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(1, Alarm.getAlarms(mCr, null).size());
    }

    /** Lets background syncs started by the screens finish before the next test starts. */
    @org.junit.After
    public void drainBackgroundWork() throws Exception {
        com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
        // Calendar checks started by a screen run on their own thread; let them finish so they
        // can't change the next test's database.
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
        ShadowLooper.idleMainLooper();
        com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
    }

    @Test
    public void openEventsScreen() throws Exception {
        final androidx.recyclerview.widget.RecyclerView list = openEventsList();
        assertEquals(1, list.getChildCount());
        final android.widget.CompoundButton rings =
            list.getChildAt(0).findViewById(com.best.deskclock.R.id.event_switch);
        org.junit.Assert.assertTrue(rings.isChecked());
    }

    /** @return the rows of the profile's list of upcoming alarms, once they are loaded. */
    private androidx.recyclerview.widget.RecyclerView openEventsList() throws Exception {
        final CalendarProfileEventsActivity activity = Robolectric.buildActivity(CalendarProfileEventsActivity.class,
            CalendarProfileEventsActivity.createIntent(mContext, mProfile.id)).setup().get();
        for (int i = 0; i < 5; i++) {
            CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
            com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
        final androidx.recyclerview.widget.RecyclerView list = activity.findViewById(com.best.deskclock.R.id.events_list);
        list.measure(1080, 1920);
        list.layout(0, 0, 1080, 1920);
        return list;
    }

    @Test
    public void openingTheEventsListFetchesChangesOthersMade() throws Exception {
        Robolectric.buildActivity(CalendarProfileEventsActivity.class,
            CalendarProfileEventsActivity.createIntent(mContext, mProfile.id)).setup();
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        final android.accounts.Account account = new android.accounts.Account("me@example.com", "com.google");
        org.junit.Assert.assertTrue(org.robolectric.shadows.ShadowContentResolver.getStatus(
            account, CalendarContract.AUTHORITY).syncRequests > 0);
    }

    @Test
    public void tappingAnEventOpensTheCalendarEntry() throws Exception {
        final CalendarProfileEventsActivity activity = Robolectric.buildActivity(CalendarProfileEventsActivity.class,
            CalendarProfileEventsActivity.createIntent(mContext, mProfile.id)).setup().get();
        for (int i = 0; i < 5; i++) {
            com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
        final androidx.recyclerview.widget.RecyclerView list = activity.findViewById(com.best.deskclock.R.id.events_list);
        list.measure(1080, 1920);
        list.layout(0, 0, 1080, 1920);
        org.junit.Assert.assertTrue(list.getChildCount() > 0);
        list.getChildAt(0).performClick();
        final android.content.Intent started = Shadows.shadowOf(activity).getNextStartedActivity();
        org.junit.Assert.assertNotNull(started);
        assertEquals(android.content.Intent.ACTION_VIEW, started.getAction());
        assertEquals(android.content.ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, 1),
            started.getData());
    }

    @Test
    public void extendOnSnoozeIsGrayedOutForOutlookCalendars() throws Exception {
        CalendarAlarmSyncTest.CALENDAR_TYPES.put(7L, "com.microsoft.office.outlook.USER_ACCOUNT");
        mProfile.ringAtEnd = true;
        mProfile.extendOnSnooze = true;
        mProfile.updateProfile(mCr);
        final CalendarProfileEditActivity activity = Robolectric.buildActivity(CalendarProfileEditActivity.class,
            CalendarProfileEditActivity.createIntent(mContext, mProfile.id)).setup().get();
        ProfileEditTestUtil.awaitLoaded();
        com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
        ShadowLooper.idleMainLooper();
        final android.widget.CompoundButton extend = activity.findViewById(com.best.deskclock.R.id.extend_on_snooze_switch);
        final android.view.View note = activity.findViewById(com.best.deskclock.R.id.extend_on_snooze_outlook_note);
        final android.widget.CompoundButton snooze = activity.findViewById(com.best.deskclock.R.id.snooze_switch);
        snooze.setChecked(true);
        assertEquals(android.view.View.VISIBLE, extend.getVisibility());
        org.junit.Assert.assertFalse(extend.isEnabled());
        org.junit.Assert.assertFalse(extend.isChecked());
        assertEquals(android.view.View.VISIBLE, note.getVisibility());
    }

    @Test
    public void extendOnSnoozeIsOfferedOnlyWithAnEndAlarmAndSnooze() {
        final CalendarProfileEditActivity activity = Robolectric.buildActivity(CalendarProfileEditActivity.class,
            CalendarProfileEditActivity.createIntent(mContext, mProfile.id)).setup().get();
        ProfileEditTestUtil.awaitLoaded();
        final android.view.View extend = activity.findViewById(com.best.deskclock.R.id.extend_on_snooze_switch);
        final android.widget.CompoundButton end = activity.findViewById(com.best.deskclock.R.id.ring_at_end_switch);
        final android.widget.CompoundButton snooze = activity.findViewById(com.best.deskclock.R.id.snooze_switch);
        end.setChecked(true);
        snooze.setChecked(true);
        assertEquals(android.view.View.VISIBLE, extend.getVisibility());
        snooze.setChecked(false);
        assertEquals(android.view.View.GONE, extend.getVisibility());
        snooze.setChecked(true);
        end.setChecked(false);
        assertEquals(android.view.View.GONE, extend.getVisibility());
    }

    /** Issue #2: "Ring before the end" and "Extend on snooze" gray each other out. */
    @Test
    public void ringBeforeTheEndAndExtendOnSnoozeGrayEachOtherOut() throws Exception {
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.WRITE_CALENDAR);
        final CalendarProfileEditActivity activity = Robolectric.buildActivity(CalendarProfileEditActivity.class,
            CalendarProfileEditActivity.createIntent(mContext, mProfile.id)).setup().get();
        ProfileEditTestUtil.awaitLoaded();
        final android.widget.CompoundButton beforeEnd = activity.findViewById(com.best.deskclock.R.id.ring_before_end_switch);
        final android.view.View fields = activity.findViewById(com.best.deskclock.R.id.ring_before_end_fields);
        final android.view.View beforeEndNote = activity.findViewById(com.best.deskclock.R.id.ring_before_end_extend_note);
        final android.widget.CompoundButton extend = activity.findViewById(com.best.deskclock.R.id.extend_on_snooze_switch);
        final android.view.View extendNote = activity.findViewById(com.best.deskclock.R.id.extend_on_snooze_before_end_note);
        final android.widget.EditText minutes = activity.findViewById(com.best.deskclock.R.id.end_offset_minutes_input);
        ((android.widget.CompoundButton) activity.findViewById(com.best.deskclock.R.id.ring_at_end_switch)).setChecked(true);
        ((android.widget.CompoundButton) activity.findViewById(com.best.deskclock.R.id.snooze_switch)).setChecked(true);

        assertEquals(android.view.View.GONE, fields.getVisibility());
        assertEquals("3", minutes.getText().toString());
        beforeEnd.setChecked(true);
        assertEquals(android.view.View.VISIBLE, fields.getVisibility());
        org.junit.Assert.assertFalse(extend.isEnabled());
        assertEquals(android.view.View.VISIBLE, extendNote.getVisibility());

        beforeEnd.setChecked(false);
        org.junit.Assert.assertTrue(extend.isEnabled());
        extend.setChecked(true);
        org.junit.Assert.assertFalse(beforeEnd.isEnabled());
        assertEquals(android.view.View.VISIBLE, beforeEndNote.getVisibility());
        assertEquals(android.view.View.GONE, extendNote.getVisibility());

        // Only ringing before the end, 16 minutes is refused, 5 is saved.
        extend.setChecked(false);
        beforeEnd.setChecked(true);
        minutes.setText("16");
        activity.findViewById(com.best.deskclock.R.id.save_button).performClick();
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        org.junit.Assert.assertFalse(CalendarProfile.getProfile(mCr, mProfile.id).ringBeforeEnd);
        minutes.setText("5");
        activity.findViewById(com.best.deskclock.R.id.save_button).performClick();
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        final CalendarProfile saved = CalendarProfile.getProfile(mCr, mProfile.id);
        org.junit.Assert.assertTrue(saved.ringBeforeEnd);
        assertEquals(5, saved.endOffsetMinutes);
        org.junit.Assert.assertFalse(saved.extendOnSnooze);
    }

    @Test
    public void openEditScreenAndSave() throws Exception {
        final CalendarProfileEditActivity activity = Robolectric.buildActivity(CalendarProfileEditActivity.class,
            CalendarProfileEditActivity.createIntent(mContext, mProfile.id)).setup().get();
        ProfileEditTestUtil.awaitLoaded();
        activity.findViewById(com.best.deskclock.R.id.save_button).performClick();
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        ShadowLooper.idleMainLooper();
        // Saving without a change keeps the profile and its alarm.
        org.junit.Assert.assertTrue(activity.isFinishing());
        final CalendarProfile saved = CalendarProfile.getProfile(mCr, mProfile.id);
        assertEquals(mProfile.name, saved.name);
        assertEquals(mProfile.titleRegex, saved.titleRegex);
        assertEquals(mProfile.calendarId, saved.calendarId);
        assertEquals(1, Alarm.getAlarms(mCr, null).size());
    }

    private static void assertCalendarTabOpen(DeskClock activity) {
        org.junit.Assert.assertFalse(activity.isFinishing());
        assertEquals(com.best.deskclock.uidata.UiDataModel.Tab.CALENDAR_ALARM,
            com.best.deskclock.uidata.UiDataModel.getUiDataModel().getSelectedTab());
        org.junit.Assert.assertNotNull("the tab shows no profiles",
            activity.findViewById(com.best.deskclock.R.id.profiles_list));
    }

    @Test
    public void openMainScreen() {
        com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(mContext).edit()
            .putBoolean(com.best.deskclock.settings.PreferencesKeys.KEY_IS_FIRST_LAUNCH, false)
            .putBoolean(com.best.deskclock.settings.PreferencesKeys.KEY_ESSENTIAL_PERMISSIONS_GRANTED, true)
            .commit();
        final DeskClock activity = Robolectric.buildActivity(DeskClock.class).setup().get();
        ShadowLooper.idleMainLooper();
        assertCalendarTabOpen(activity);
    }

    @Test
    public void reopenWithCalendarTabSelected() {
        com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(mContext).edit()
            .putBoolean(com.best.deskclock.settings.PreferencesKeys.KEY_IS_FIRST_LAUNCH, false)
            .putBoolean(com.best.deskclock.settings.PreferencesKeys.KEY_ESSENTIAL_PERMISSIONS_GRANTED, true)
            .putInt("selected_tab", com.best.deskclock.uidata.UiDataModel.Tab.CALENDAR_ALARM.ordinal())
            .commit();
        org.robolectric.android.controller.ActivityController<DeskClock> c =
            Robolectric.buildActivity(DeskClock.class).setup();
        ShadowLooper.idleMainLooper();
        c.pause().stop().destroy();
        org.robolectric.shadows.ShadowLog.stream = System.out;
        final DeskClock activity = Robolectric.buildActivity(DeskClock.class).setup().get();
        for (int i = 0; i < 20; i++) {
            ShadowLooper.idleMainLooper(500, java.util.concurrent.TimeUnit.MILLISECONDS);
            try { Thread.sleep(50); } catch (InterruptedException ignored) { }
        }
        assertCalendarTabOpen(activity);
    }

    @Test
    public void openWithCalendarTabToDisplay() {
        com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(mContext).edit()
            .putBoolean(com.best.deskclock.settings.PreferencesKeys.KEY_IS_FIRST_LAUNCH, false)
            .putBoolean(com.best.deskclock.settings.PreferencesKeys.KEY_ESSENTIAL_PERMISSIONS_GRANTED, true)
            .putInt("selected_tab", com.best.deskclock.uidata.UiDataModel.Tab.CLOCKS.ordinal())
            .putString(com.best.deskclock.settings.PreferencesKeys.KEY_TAB_TO_DISPLAY, "4")
            .commit();
        final DeskClock activity = Robolectric.buildActivity(DeskClock.class).setup().get();
        ShadowLooper.idleMainLooper();
        assertCalendarTabOpen(activity);
    }

    private void syncInBackground() throws Exception {
        final Throwable[] error = new Throwable[1];
        final Thread t = new Thread(() -> {
            try {
                CalendarAlarmSync.syncAll(mContext);
            } catch (Throwable e) {
                error[0] = e;
            }
        });
        t.setUncaughtExceptionHandler((thread, e) -> error[0] = e);
        t.start();
        t.join();
        if (error[0] != null) {
            throw new AssertionError(error[0]);
        }
    }

    /** Sync runs in the background on a phone: creating and updating alarms there must work. */
    @Test
    public void syncOffMainThread() throws Exception {
        final long alarmId = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0).alarmId;
        AlarmStateManager.deleteAllInstances(mContext, alarmId);
        Alarm.deleteAlarm(mCr, alarmId);
        CalendarAlarmEvent.deleteEventsForProfile(mCr, mProfile.id);
        org.robolectric.shadows.ShadowLog.clear();

        syncInBackground();
        final long newId = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0).alarmId;
        org.junit.Assert.assertNotNull(Alarm.getAlarm(mCr, newId));
        assertEquals(1, AlarmInstance.getInstancesByAlarmId(mCr, newId).size());

        // An existing alarm is checked again: this used to crash the app in the background.
        AlarmStateManager.deleteAllInstances(mContext, newId);
        syncInBackground();
        assertEquals(1, AlarmInstance.getInstancesByAlarmId(mCr, newId).size());

        for (org.robolectric.shadows.ShadowLog.LogItem item : org.robolectric.shadows.ShadowLog.getLogs()) {
            org.junit.Assert.assertFalse(String.valueOf(item.msg), item.type >= android.util.Log.ERROR
                && String.valueOf(item.msg).contains("CalendarAlarm"));
        }
    }

    /** Moving an event is checked in the background on a phone: the old alarm must go away. */
    @Test
    public void movedEventOffMainThreadLeavesOneAlert() throws Exception {
        org.robolectric.shadows.ShadowLog.stream = System.out;
        CalendarAlarmSyncTest.clearEvents();
        CalendarAlarmSyncTest.CALENDARS.put(7L, "me@example.com");
        final Calendar c = Calendar.getInstance();
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.HOUR_OF_DAY, 5);
        CalendarAlarmSyncTest.addEvent(1, 7, c.getTimeInMillis(), "🔕 Aufstehen %s 100%");
        syncInBackground();
        final java.util.List<CalendarAlarmEvent> rows = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id);
        assertEquals(1, rows.size());
        assertEquals(c.getTimeInMillis(), rows.get(0).begin);
        assertEquals(1, Alarm.getAlarms(mCr, null).size());
        assertEquals(c.getTimeInMillis(), AlarmInstance.getInstancesByAlarmId(mCr, rows.get(0).alarmId)
            .get(0).getAlarmTime().getTimeInMillis());
    }

    @Test
    public void fireSnoozeDismiss() {
        final long alarmId = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0).alarmId;
        AlarmInstance instance = AlarmInstance.getInstancesByAlarmId(mCr, alarmId).get(0);
        AlarmStateManager.setFiredState(mContext, instance);
        instance = AlarmInstance.getInstancesByAlarmId(mCr, alarmId).get(0);
        AlarmStateManager.setSnoozeState(mContext, instance, false);
        instance = AlarmInstance.getInstancesByAlarmId(mCr, alarmId).get(0);
        AlarmStateManager.setFiredState(mContext, instance);
        instance = AlarmInstance.getInstancesByAlarmId(mCr, alarmId).get(0);
        AlarmStateManager.deleteInstanceAndUpdateParent(mContext, instance, false);
        org.junit.Assert.assertNull(Alarm.getAlarm(mCr, alarmId));
        CalendarAlarmSync.syncAll(mContext);
        assertEquals(0, Alarm.getAlarms(mCr, null).size());
    }

    private void openMainPrefs() {
        com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(mContext).edit()
            .putBoolean(com.best.deskclock.settings.PreferencesKeys.KEY_IS_FIRST_LAUNCH, false)
            .putBoolean(com.best.deskclock.settings.PreferencesKeys.KEY_ESSENTIAL_PERMISSIONS_GRANTED, true)
            .putInt("selected_tab", com.best.deskclock.uidata.UiDataModel.Tab.CALENDAR_ALARM.ordinal())
            .commit();
    }

    @Test
    public void reopenAfterDismiss() throws Exception {
        final long alarmId = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0).alarmId;
        AlarmInstance instance = AlarmInstance.getInstancesByAlarmId(mCr, alarmId).get(0);
        AlarmStateManager.setFiredState(mContext, instance);
        instance = AlarmInstance.getInstancesByAlarmId(mCr, alarmId).get(0);
        AlarmStateManager.deleteInstanceAndUpdateParent(mContext, instance, false);
        CalendarAlarmSync.syncAll(mContext);
        openMainPrefs();
        final DeskClock activity = Robolectric.buildActivity(DeskClock.class).setup().get();
        ShadowLooper.idleMainLooper();
        assertCalendarTabOpen(activity);
        final android.widget.CompoundButton rings =
            openEventsList().getChildAt(0).findViewById(com.best.deskclock.R.id.event_switch);
        org.junit.Assert.assertFalse("the dismissed alarm shows as on", rings.isChecked());
        assertEquals("opening the app set the dismissed alarm again", 0, Alarm.getAlarms(mCr, null).size());
    }

    @Test
    public void reopenWhileFiredAndMissed() {
        final long alarmId = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0).alarmId;
        AlarmInstance instance = AlarmInstance.getInstancesByAlarmId(mCr, alarmId).get(0);
        AlarmStateManager.setFiredState(mContext, instance);
        openMainPrefs();
        Robolectric.buildActivity(DeskClock.class).setup();
        ShadowLooper.idleMainLooper();
        instance = AlarmInstance.getInstancesByAlarmId(mCr, alarmId).get(0);
        assertEquals("opening the app stopped the ringing alarm",
            AlarmInstance.FIRED_STATE, instance.mAlarmState);
        AlarmStateManager.setMissedState(mContext, instance);
        CalendarAlarmSync.syncAll(mContext);
        final DeskClock activity = Robolectric.buildActivity(DeskClock.class).setup().get();
        ShadowLooper.idleMainLooper();
        assertCalendarTabOpen(activity);
        final java.util.List<AlarmInstance> after = AlarmInstance.getInstancesByAlarmId(mCr, alarmId);
        assertEquals(1, after.size());
        assertEquals(AlarmInstance.MISSED_STATE, after.get(0).mAlarmState);
    }

    @Test(timeout = 60000)
    public void fireAlarmCreateOnly() {
        final long alarmId = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0).alarmId;
        final AlarmInstance instance = AlarmInstance.getInstancesByAlarmId(mCr, alarmId).get(0);
        AlarmStateManager.setFiredState(mContext, instance);
        final AlarmActivity activity = Robolectric.buildActivity(AlarmActivity.class,
            new android.content.Intent(mContext, AlarmActivity.class)
                .setData(AlarmInstance.getContentUri(instance.mId))).create().start().postCreate(null).resume().get();
        // Calendar alarms say "Dismiss", not "Delete".
        final String delete = mContext.getString(com.best.deskclock.R.string.delete);
        final android.widget.TextView dismiss =
            activity.findViewById(com.best.deskclock.R.id.calendar_dismiss_button);
        org.junit.Assert.assertNotEquals(delete, dismiss.getText().toString());
    }

    @Test(timeout = 60000)
    public void alarmScreenSnoozesOnlyWithTheThreeLengthButtons() {
        final long alarmId = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0).alarmId;
        final AlarmInstance instance = AlarmInstance.getInstancesByAlarmId(mCr, alarmId).get(0);
        AlarmStateManager.setFiredState(mContext, instance);
        final AlarmActivity activity = Robolectric.buildActivity(AlarmActivity.class,
            new android.content.Intent(mContext, AlarmActivity.class)
                .setData(AlarmInstance.getContentUri(instance.mId))).create().start().postCreate(null).resume().get();
        assertEquals(android.view.View.VISIBLE,
            activity.findViewById(com.best.deskclock.R.id.calendar_snooze_choices).getVisibility());
        final int[] ids = {com.best.deskclock.R.id.calendar_snooze_choice_1,
            com.best.deskclock.R.id.calendar_snooze_choice_2, com.best.deskclock.R.id.calendar_snooze_choice_3};
        final String[] labels = {"+5", "+10", "+20"};
        for (int i = 0; i < ids.length; i++) {
            assertEquals(labels[i], ((android.widget.TextView) activity.findViewById(ids[i])).getText().toString());
        }
        // No slider, no snooze picker, no other buttons: those views no longer exist.
        assertEquals(android.view.View.VISIBLE,
            activity.findViewById(com.best.deskclock.R.id.calendar_actions).getVisibility());
        assertEquals(mContext.getString(com.best.deskclock.R.string.button_action_dismiss),
            ((android.widget.TextView) activity.findViewById(com.best.deskclock.R.id.calendar_dismiss_button))
                .getText().toString());
        // This profile doesn't extend events, so no line about it.
        assertEquals(android.view.View.GONE,
            activity.findViewById(com.best.deskclock.R.id.calendar_extend_hint).getVisibility());

        final long before = System.currentTimeMillis();
        activity.findViewById(com.best.deskclock.R.id.calendar_snooze_choice_3).performClick();
        final AlarmInstance snoozed = AlarmInstance.getInstance(mCr, instance.mId);
        assertEquals(AlarmInstance.SNOOZE_STATE, snoozed.mAlarmState);
        final long expected = before + java.util.concurrent.TimeUnit.MINUTES.toMillis(20);
        org.junit.Assert.assertTrue(Math.abs(snoozed.getAlarmTime().getTimeInMillis() - expected) < 61_000);
    }

    @Test(timeout = 60000)
    public void bigDismissBubbleDismisses() {
        final long alarmId = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0).alarmId;
        final AlarmInstance instance = AlarmInstance.getInstancesByAlarmId(mCr, alarmId).get(0);
        AlarmStateManager.setFiredState(mContext, instance);
        final AlarmActivity activity = Robolectric.buildActivity(AlarmActivity.class,
            new android.content.Intent(mContext, AlarmActivity.class)
                .setData(AlarmInstance.getContentUri(instance.mId))).create().start().postCreate(null).resume().get();
        activity.findViewById(com.best.deskclock.R.id.calendar_dismiss_button).performClick();
        org.junit.Assert.assertNull(AlarmInstance.getInstance(mCr, instance.mId));
    }

    @Test
    public void notificationOffersTheThreeSnoozeLengths() throws Exception {
        final long alarmId = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0).alarmId;
        final AlarmInstance instance = AlarmInstance.getInstancesByAlarmId(mCr, alarmId).get(0);
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        AlarmStateManager.setFiredState(mContext, instance);
        final java.lang.reflect.Method show = com.best.deskclock.alarms.AlarmNotifications.class
            .getDeclaredMethod("showAlarmNotification", android.content.Context.class, AlarmInstance.class);
        show.setAccessible(true);
        show.invoke(null, mContext, AlarmInstance.getInstance(mCr, instance.mId));
        final android.app.NotificationManager nm = mContext.getSystemService(android.app.NotificationManager.class);
        android.app.Notification ringing = null;
        for (android.app.Notification n : Shadows.shadowOf(nm).getAllNotifications()) {
            if (android.app.Notification.CATEGORY_ALARM.equals(n.category) && n.fullScreenIntent != null) {
                ringing = n;
            }
        }
        org.junit.Assert.assertNotNull(ringing);
        // The lengths are buttons in the small and the large view; the actions only dismiss.
        org.junit.Assert.assertNotNull(ringing.headsUpContentView);
        org.junit.Assert.assertNotNull(ringing.contentView);
        for (android.app.Notification.Action a : ringing.actions) {
            org.junit.Assert.assertNotEquals(mContext.getString(com.best.deskclock.R.string.alarm_alert_snooze_text),
                a.title.toString());
        }

        // A tap on "+10 min" snoozes for 10 minutes.
        final android.content.Intent snooze = AlarmStateManager.createStateChangeIntent(mContext,
            AlarmStateManager.ALARM_SNOOZE_TAG, instance, AlarmInstance.SNOOZE_STATE);
        snooze.putExtra(AlarmStateManager.SNOOZE_MINUTES_EXTRA, 10);
        final long before = System.currentTimeMillis();
        AlarmStateManager.handleIntent(mContext, snooze);
        final AlarmInstance snoozed = AlarmInstance.getInstance(mCr, instance.mId);
        assertEquals(AlarmInstance.SNOOZE_STATE, snoozed.mAlarmState);
        final long expected = before + java.util.concurrent.TimeUnit.MINUTES.toMillis(10);
        org.junit.Assert.assertTrue(Math.abs(snoozed.getAlarmTime().getTimeInMillis() - expected) < 61_000);
    }

    @Test
    public void notificationSaysDismiss() {
        final long alarmId = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0).alarmId;
        final AlarmInstance instance = AlarmInstance.getInstancesByAlarmId(mCr, alarmId).get(0);
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        com.best.deskclock.alarms.AlarmNotifications.showUpcomingNotification(mContext, instance);
        final android.app.NotificationManager nm = mContext.getSystemService(android.app.NotificationManager.class);
        final java.util.List<android.app.Notification> all = Shadows.shadowOf(nm).getAllNotifications();
        org.junit.Assert.assertFalse(all.isEmpty());
        boolean found = false;
        for (android.app.Notification n : all) {
            if (n.actions == null) continue;
            for (android.app.Notification.Action a : n.actions) {
                if (a.title.toString().equals(mContext.getString(com.best.deskclock.R.string.alarm_alert_dismiss_text))) found = true;
            }
        }
        org.junit.Assert.assertTrue(found);
    }

    /** Not visible(): the screen's animations keep the looper busy under Robolectric. */
    @Test(timeout = 60000)
    public void fireAlarm() {
        final long alarmId = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0).alarmId;
        final AlarmInstance instance = AlarmInstance.getInstancesByAlarmId(mCr, alarmId).get(0);
        AlarmStateManager.setFiredState(mContext, instance);
        final AlarmActivity activity = Robolectric.buildActivity(AlarmActivity.class,
            new android.content.Intent(mContext, AlarmActivity.class)
                .setData(AlarmInstance.getContentUri(instance.mId))).create().start().postCreate(null).resume().get();
        assertEquals(AlarmInstance.FIRED_STATE, AlarmInstance.getInstance(mCr, instance.mId).mAlarmState);
        assertEquals("a % in the title is no placeholder", "🔕 Aufstehen %s 100%",
            ((android.widget.TextView) activity.findViewById(com.best.deskclock.R.id.alarm_title)).getText().toString());
    }

    @Test(timeout = 60000)
    public void placeIsTheLocationOrElseTheBookedRooms() {
        assertEquals("", DeviceCalendars.getEventLocation(mContext, 1));
        CalendarAlarmSyncTest.EVENT_DETAILS.put(1L, new String[]{"", null});
        assertEquals("", DeviceCalendars.getEventLocation(mContext, 1));
        // An Outlook meeting with only a booked room: the room's name, or its address.
        CalendarAlarmSyncTest.ROOMS.put(1L, java.util.List.of(
            new String[]{"Room 3.14 (Zürich)", "room314@example.com"}, new String[]{"", "beamer@example.com"}));
        assertEquals("Room 3.14 (Zürich); beamer@example.com", DeviceCalendars.getEventLocation(mContext, 1));
        // The event's own location wins.
        CalendarAlarmSyncTest.EVENT_DETAILS.put(1L, new String[]{"", "Konferenzraum Säntis"});
        assertEquals("Konferenzraum Säntis", DeviceCalendars.getEventLocation(mContext, 1));
    }

    @Test(timeout = 60000)
    public void nextAlarmWidgetAndUpcomingListShowThePlace() throws Exception {
        assertEquals("", com.best.deskclock.widgets.NextAlarmAppWidgetProvider.getNextAlarmLocation(mContext));
        CalendarAlarmSyncTest.EVENT_DETAILS.put(1L, new String[]{"", "Room 3.14"});
        assertEquals("Room 3.14", com.best.deskclock.widgets.NextAlarmAppWidgetProvider.getNextAlarmLocation(mContext));

        try (org.robolectric.android.controller.ActivityController<CalendarProfileEventsActivity> controller =
                 Robolectric.buildActivity(CalendarProfileEventsActivity.class,
                     CalendarProfileEventsActivity.createIntent(mContext, mProfile.id)).setup()) {
            com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
            final androidx.recyclerview.widget.RecyclerView list =
                controller.get().findViewById(com.best.deskclock.R.id.events_list);
            list.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(2000, android.view.View.MeasureSpec.EXACTLY));
            list.layout(0, 0, 1080, 2000);
            final android.widget.TextView place = list.getChildAt(0).findViewById(com.best.deskclock.R.id.event_location);
            assertEquals(android.view.View.VISIBLE, place.getVisibility());
            assertEquals("Room 3.14", place.getText().toString());
        }
    }

    @Test(timeout = 60000)
    public void alarmShowsPlaceRingTimeAndProfileButNoDescription() throws Exception {
        CalendarAlarmSyncTest.EVENT_DETAILS.put(1L, new String[]{"Bring the <b>insurance card</b><br>Room 3",
            "Bahnhofstrasse 1, Zürich"});
        final long alarmId = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0).alarmId;
        final AlarmInstance instance = AlarmInstance.getInstancesByAlarmId(mCr, alarmId).get(0);
        AlarmStateManager.setFiredState(mContext, instance);
        final AlarmActivity activity = Robolectric.buildActivity(AlarmActivity.class,
            new android.content.Intent(mContext, AlarmActivity.class)
                .setData(AlarmInstance.getContentUri(instance.mId))).create().start().postCreate(null).resume().get();
        com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
        ShadowLooper.idleMainLooper();

        final android.widget.TextView location = activity.findViewById(com.best.deskclock.R.id.calendar_location);
        // Descriptions are never shown: only place, ring, event time and profile.
        org.junit.Assert.assertEquals(0, activity.getResources().getIdentifier("calendar_description", "id",
            activity.getPackageName()));
        assertEquals(android.view.View.VISIBLE, location.getVisibility());
        assertEquals(android.text.TextUtils.TruncateAt.MARQUEE, location.getEllipsize());
        // The test clock is before the event, so it also says how long until it starts.
        org.junit.Assert.assertTrue(((android.widget.TextView) activity.findViewById(com.best.deskclock.R.id.calendar_countdown))
            .getText().toString().startsWith(mContext.getString(com.best.deskclock.R.string.calendar_info_rings,
                mContext.getString(com.best.deskclock.R.string.calendar_info_at_start))));
        final CalendarAlarmEvent shown = CalendarAlarmEvent.getEventForAlarm(mCr, alarmId);
        assertEquals(CalendarAlarmInfo.eventTime(mContext, shown, System.currentTimeMillis()),
            ((android.widget.TextView) activity.findViewById(com.best.deskclock.R.id.calendar_event_time)).getText().toString());
        assertEquals(CalendarAlarmInfo.profileText(mContext, mProfile.name),
            ((android.widget.TextView) activity.findViewById(com.best.deskclock.R.id.calendar_profile)).getText().toString());
        assertEquals("Bahnhofstrasse 1, Zürich", location.getText().toString());

        location.performClick();
        final android.content.Intent maps = Shadows.shadowOf(activity).getNextStartedActivity();
        org.junit.Assert.assertNotNull(maps);
        assertEquals("com.google.android.apps.maps", maps.getPackage());
        assertEquals("geo:0,0?q=Bahnhofstrasse%201%2C%20Z%C3%BCrich", maps.getDataString());
    }

    @Test(timeout = 60000)
    public void alarmWithoutLocationShowsNoPlaceLine() throws Exception {
        final long alarmId = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0).alarmId;
        final AlarmInstance instance = AlarmInstance.getInstancesByAlarmId(mCr, alarmId).get(0);
        AlarmStateManager.setFiredState(mContext, instance);
        final AlarmActivity activity = Robolectric.buildActivity(AlarmActivity.class,
            new android.content.Intent(mContext, AlarmActivity.class)
                .setData(AlarmInstance.getContentUri(instance.mId))).create().start().postCreate(null).resume().get();
        com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
        ShadowLooper.idleMainLooper();
        assertEquals(android.view.View.VISIBLE,
            activity.findViewById(com.best.deskclock.R.id.calendar_info).getVisibility());
        assertEquals(android.view.View.GONE,
            activity.findViewById(com.best.deskclock.R.id.calendar_location).getVisibility());
    }

    @Test
    public void earlyAlarmShowsHowLongUntilTheEvent() throws Exception {
        mProfile.offsetEnabled = true;
        mProfile.offsetMinutes = 10;
        mProfile.updateProfile(mCr);
        CalendarAlarmSync.syncAll(mContext);
        final CalendarAlarmEvent event = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0);
        final AlarmInstance instance = AlarmInstance.getInstancesByAlarmId(mCr, event.alarmId).get(0);
        AlarmStateManager.setFiredState(mContext, instance);
        final AlarmActivity activity = Robolectric.buildActivity(AlarmActivity.class,
            new android.content.Intent(mContext, AlarmActivity.class)
                .setData(AlarmInstance.getContentUri(instance.mId))).create().start().postCreate(null).resume().get();
        com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
        ShadowLooper.idleMainLooper();
        final android.widget.TextView countdown = activity.findViewById(com.best.deskclock.R.id.calendar_countdown);
        assertEquals(android.view.View.VISIBLE, countdown.getVisibility());
        final String expected = mContext.getString(com.best.deskclock.R.string.calendar_info_rings,
            mContext.getString(com.best.deskclock.R.string.calendar_info_before, "10 min")) + " · "
            + mContext.getString(com.best.deskclock.R.string.calendar_info_starts_in,
            CalendarEventText.formatTimeUntil(mContext, event.begin, System.currentTimeMillis()));
        assertEquals(expected, countdown.getText().toString());
        assertEquals(android.view.View.VISIBLE,
            activity.findViewById(com.best.deskclock.R.id.calendar_info).getVisibility());
        activity.finish();
    }

    @Test
    public void gearInTheTitleBarOpensTheProfileSettings() {
        final CalendarProfileEventsActivity activity = Robolectric.buildActivity(CalendarProfileEventsActivity.class,
            CalendarProfileEventsActivity.createIntent(mContext, mProfile.id)).setup().get();
        ShadowLooper.idleMainLooper();
        org.junit.Assert.assertNull(activity.findViewById(
            activity.getResources().getIdentifier("edit_profile_button", "id", activity.getPackageName())));
        final android.view.View gear = activity.findViewById(com.best.deskclock.R.id.calendar_profile_settings_gear);
        org.junit.Assert.assertNotNull(gear);
        gear.performClick();
        final android.content.Intent started = Shadows.shadowOf(activity).getNextStartedActivity();
        assertEquals(CalendarProfileEditActivity.class.getName(), started.getComponent().getClassName());
    }

    @Test(timeout = 60000)
    public void deleteButtonDeletesTheProfileAndItsAlarms() throws Exception {
        // Even a ringing alarm goes away with its profile.
        final long alarmId = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0).alarmId;
        AlarmStateManager.setFiredState(mContext, AlarmInstance.getInstancesByAlarmId(mCr, alarmId).get(0));
        final CalendarProfileEditActivity activity = Robolectric.buildActivity(CalendarProfileEditActivity.class,
            CalendarProfileEditActivity.createIntent(mContext, mProfile.id)).setup().get();
        ProfileEditTestUtil.awaitLoaded();
        ShadowLooper.idleMainLooper();
        activity.findViewById(com.best.deskclock.R.id.delete_button).performClick();
        ShadowLooper.idleMainLooper();
        final android.app.Dialog dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog();
        org.junit.Assert.assertNotNull(dialog);
        ((androidx.appcompat.app.AlertDialog) dialog).getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick();
        // The dialog posts its button click to the main looper; run it first, so the deletion is
        // queued on the disk thread before the test waits for it. Waiting first was a race: the
        // test could check while moveToDeleted was still running and see the alarms.
        ShadowLooper.idleMainLooper();
        com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
        ShadowLooper.idleMainLooper();
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        ShadowLooper.idleMainLooper();

        org.junit.Assert.assertTrue(activity.isFinishing());
        org.junit.Assert.assertTrue(AlarmInstance.getInstances(mCr, null).isEmpty());
        org.junit.Assert.assertNull(CalendarProfile.getProfile(mCr, mProfile.id));
        org.junit.Assert.assertTrue(Alarm.getAlarms(mCr, null).isEmpty());
        org.junit.Assert.assertTrue(CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).isEmpty());
    }

    @Test(timeout = 60000)
    public void hiddenDetailsKeepTheTitleOffTheLockScreenUntilUnlock() throws Exception {
        mProfile.showDetailsLocked = false;
        mProfile.updateProfile(mCr);
        CalendarAlarmSyncTest.EVENT_DETAILS.put(1L, new String[]{"Private note", "Somewhere"});
        final android.app.KeyguardManager keyguard = mContext.getSystemService(android.app.KeyguardManager.class);
        Shadows.shadowOf(keyguard).setKeyguardLocked(true);

        final long alarmId = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0).alarmId;
        final AlarmInstance instance = AlarmInstance.getInstancesByAlarmId(mCr, alarmId).get(0);
        AlarmStateManager.setFiredState(mContext, instance);
        final AlarmActivity activity = Robolectric.buildActivity(AlarmActivity.class,
            new android.content.Intent(mContext, AlarmActivity.class)
                .setData(AlarmInstance.getContentUri(instance.mId))).create().start().postCreate(null).resume().get();
        com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
        ShadowLooper.idleMainLooper();

        final android.widget.TextView title = activity.findViewById(com.best.deskclock.R.id.alarm_title);
        assertEquals(mContext.getString(com.best.deskclock.R.string.calendar_alarm_hidden_title), title.getText().toString());
        // When it rings and the event time are not private, the place is.
        assertEquals(android.view.View.GONE,
            activity.findViewById(com.best.deskclock.R.id.calendar_location).getVisibility());

        // Unlocking shows everything.
        Shadows.shadowOf(keyguard).setKeyguardLocked(false);
        mContext.sendBroadcast(new android.content.Intent(android.content.Intent.ACTION_USER_PRESENT));
        ShadowLooper.idleMainLooper();
        com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
        ShadowLooper.idleMainLooper();
        assertEquals("🔕 Aufstehen %s 100%", title.getText().toString());
        assertEquals(android.view.View.VISIBLE,
            activity.findViewById(com.best.deskclock.R.id.calendar_location).getVisibility());
    }

    @Test
    public void hiddenDetailsKeepTheTitleOutOfTheLockScreenNotification() {
        mProfile.showDetailsLocked = false;
        mProfile.updateProfile(mCr);
        final long alarmId = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0).alarmId;
        final AlarmInstance instance = AlarmInstance.getInstancesByAlarmId(mCr, alarmId).get(0);
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        com.best.deskclock.alarms.AlarmNotifications.showUpcomingNotification(mContext, instance);
        final android.app.NotificationManager nm = mContext.getSystemService(android.app.NotificationManager.class);
        boolean found = false;
        for (android.app.Notification n : Shadows.shadowOf(nm).getAllNotifications()) {
            if (n.publicVersion == null) continue;
            found = true;
            assertEquals(android.app.Notification.VISIBILITY_PRIVATE, n.visibility);
            assertEquals(mContext.getString(com.best.deskclock.R.string.calendar_alarm_hidden_title),
                n.publicVersion.extras.getCharSequence(android.app.Notification.EXTRA_TITLE).toString());
        }
        org.junit.Assert.assertTrue(found);
    }

    /** Issue #19: a pause that ends while the settings are open stays ended after Save. */
    @Test
    public void savingKeepsAPauseThatEndedMeanwhile() throws Exception {
        mProfile.enabled = false;
        mProfile.offUntil = System.currentTimeMillis() + 60_000;
        mProfile.updateProfile(mCr);
        final CalendarProfileEditActivity activity = Robolectric.buildActivity(CalendarProfileEditActivity.class,
            CalendarProfileEditActivity.createIntent(mContext, mProfile.id)).setup().get();
        ProfileEditTestUtil.awaitLoaded();

        // The pause ends while the screen is open.
        final CalendarProfile resumed = CalendarProfile.getProfile(mCr, mProfile.id);
        resumed.enabled = true;
        resumed.offUntil = 0;
        resumed.updateProfile(mCr);

        final android.widget.EditText maxSnoozes = activity.findViewById(com.best.deskclock.R.id.max_snoozes_input);
        maxSnoozes.setText("7");
        activity.findViewById(com.best.deskclock.R.id.save_button).performClick();
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();

        final CalendarProfile saved = CalendarProfile.getProfile(mCr, mProfile.id);
        org.junit.Assert.assertTrue(saved.enabled);
        assertEquals(0, saved.offUntil);
        assertEquals(7, saved.maxSnoozeCount);
    }

    /** Issue #19: the switch the user flipped in the screen wins over the stored value. */
    @Test
    public void savingTakesTheSwitchTheUserFlipped() throws Exception {
        mProfile.enabled = true;
        mProfile.updateProfile(mCr);
        final CalendarProfileEditActivity activity = Robolectric.buildActivity(CalendarProfileEditActivity.class,
            CalendarProfileEditActivity.createIntent(mContext, mProfile.id)).setup().get();
        ProfileEditTestUtil.awaitLoaded();

        final android.widget.CompoundButton enabled = activity.findViewById(com.best.deskclock.R.id.enabled_switch);
        enabled.setChecked(false);
        activity.findViewById(com.best.deskclock.R.id.save_button).performClick();
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();

        org.junit.Assert.assertFalse(CalendarProfile.getProfile(mCr, mProfile.id).enabled);
    }

    /** Issue #19: a calendar check that moved the profile to its calendar's new id is kept. */
    @Test
    public void keepConcurrentChangesKeepsTheMovedCalendar() {
        final CalendarProfile edited = new CalendarProfile();
        edited.calendarId = 7;
        edited.calendarName = "Old";
        edited.enabled = true;
        final CalendarProfile current = new CalendarProfile();
        current.calendarId = 9;
        current.calendarName = "New";
        current.enabled = true;
        current.sortOrder = 3;
        CalendarProfileEditActivity.keepConcurrentChanges(edited, current, true, 7);
        assertEquals(9, edited.calendarId);
        assertEquals("New", edited.calendarName);
        assertEquals(3, edited.sortOrder);

        // A calendar the user picked in the screen wins.
        edited.calendarId = 11;
        CalendarProfileEditActivity.keepConcurrentChanges(edited, current, true, 7);
        assertEquals(11, edited.calendarId);
    }

    /** Issue #9: event info and buttons never overlap, and the alarm screen is always portrait. */
    @Test(timeout = 60000)
    @org.robolectric.annotation.Config(qualifiers = "w360dp-h640dp-land-mdpi")
    public void alarmScreenInfoStaysAboveTheButtonsInPortrait() throws Exception {
        org.robolectric.RuntimeEnvironment.setFontScale(1.3f);
        final long alarmId = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0).alarmId;
        final AlarmInstance instance = AlarmInstance.getInstancesByAlarmId(mCr, alarmId).get(0);
        AlarmStateManager.setFiredState(mContext, instance);
        final AlarmActivity activity = Robolectric.buildActivity(AlarmActivity.class,
            new android.content.Intent(mContext, AlarmActivity.class)
                .setData(AlarmInstance.getContentUri(instance.mId))).create().start().postCreate(null).resume().get();
        assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, activity.getRequestedOrientation());
        for (int i = 0; i < 3; i++) {
            com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
        final android.view.View info = activity.findViewById(com.best.deskclock.R.id.calendar_info);
        final android.view.View actions = activity.findViewById(com.best.deskclock.R.id.calendar_actions);
        assertEquals(android.view.View.VISIBLE, info.getVisibility());
        final android.view.View root = activity.findViewById(com.best.deskclock.R.id.alarm_root_view);
        root.measure(android.view.View.MeasureSpec.makeMeasureSpec(360, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(640, android.view.View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 360, 640);
        org.junit.Assert.assertTrue("info bottom " + info.getBottom() + " > buttons top " + actions.getTop(),
            info.getBottom() <= actions.getTop());
        org.junit.Assert.assertTrue(activity.findViewById(com.best.deskclock.R.id.alarm_title).getBottom() <= info.getTop());
    }

    /** Issue #6: in a profile's own list, its own alarms don't repeat the profile's name. */
    @Test
    public void ownAlarmsInTheProfileListHideTheProfileLine() throws Exception {
        final CalendarProfileEventsActivity activity = Robolectric.buildActivity(CalendarProfileEventsActivity.class,
            CalendarProfileEventsActivity.createIntent(mContext, mProfile.id)).setup().get();
        for (int i = 0; i < 5; i++) {
            com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
        final androidx.recyclerview.widget.RecyclerView list = activity.findViewById(com.best.deskclock.R.id.events_list);
        list.measure(1080, 1920);
        list.layout(0, 0, 1080, 1920);
        org.junit.Assert.assertTrue(list.getChildCount() > 0);
        final android.widget.TextView profileLine =
            list.getChildAt(0).findViewById(com.best.deskclock.R.id.event_profile);
        assertEquals(android.view.View.GONE, profileLine.getVisibility());
        assertEquals(android.view.View.TEXT_ALIGNMENT_VIEW_END, profileLine.getTextAlignment());
    }

    /** Issue #5: a long offset moves the look-ahead up with it; short ones leave it alone. */
    @Test
    public void lookaheadFollowsALongOffset() throws Exception {
        mProfile.offsetEnabled = true;
        mProfile.offsetMinutes = 10;
        mProfile.lookaheadDays = 7;
        mProfile.updateProfile(mCr);
        final CalendarProfileEditActivity activity = Robolectric.buildActivity(CalendarProfileEditActivity.class,
            CalendarProfileEditActivity.createIntent(mContext, mProfile.id)).setup().get();
        ProfileEditTestUtil.awaitLoaded();
        final android.widget.EditText days = activity.findViewById(com.best.deskclock.R.id.offset_days_input);
        final com.google.android.material.slider.Slider lookahead =
            activity.findViewById(com.best.deskclock.R.id.lookahead_slider);

        days.setText("5");
        assertEquals(7f, lookahead.getValue(), 0f);
        // 10 days and 10 minutes need 11 days.
        days.setText("10");
        assertEquals(11f, lookahead.getValue(), 0f);

        activity.findViewById(com.best.deskclock.R.id.save_button).performClick();
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        final CalendarProfile saved = CalendarProfile.getProfile(mCr, mProfile.id);
        assertEquals(10 * 24 * 60 + 10, saved.offsetMinutes);
        assertEquals(11, saved.lookaheadDays);
    }

    /** Issue #5: more than 30 days is refused. */
    @Test
    public void offsetOverThirtyDaysIsRefused() throws Exception {
        mProfile.offsetEnabled = true;
        mProfile.offsetMinutes = 10;
        mProfile.updateProfile(mCr);
        final CalendarProfileEditActivity activity = Robolectric.buildActivity(CalendarProfileEditActivity.class,
            CalendarProfileEditActivity.createIntent(mContext, mProfile.id)).setup().get();
        ProfileEditTestUtil.awaitLoaded();
        ((android.widget.EditText) activity.findViewById(com.best.deskclock.R.id.offset_days_input)).setText("30");
        activity.findViewById(com.best.deskclock.R.id.save_button).performClick();
        org.junit.Assert.assertFalse(activity.isFinishing());
        ((android.widget.EditText) activity.findViewById(com.best.deskclock.R.id.offset_minutes_input)).setText("0");
        activity.findViewById(com.best.deskclock.R.id.save_button).performClick();
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        assertEquals(30 * 24 * 60, CalendarProfile.getProfile(mCr, mProfile.id).offsetMinutes);
    }
}
