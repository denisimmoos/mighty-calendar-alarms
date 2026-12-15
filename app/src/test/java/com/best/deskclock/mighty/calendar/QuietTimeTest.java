// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.content.ContentResolver;
import android.provider.CalendarContract;

import androidx.preference.SwitchPreferenceCompat;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.mighty.mute.GlobalMuteController;
import com.best.deskclock.mighty.mute.GlobalMuteController.Mode;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.settings.QuietTimeSettingsFragment;
import com.best.deskclock.settings.SettingsActivity;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.Calendar;

/** Settings > Quiet time: Global mute and Global off. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en")
public class QuietTimeTest {

    private static final long HOUR = 3_600_000L;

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
        mProfile.name = "Work";
        mProfile.calendarId = 7;
        mProfile.calendarName = "Calendar 7";
        mProfile.accountName = "someone@example.com";
        mProfile.titleRegex = "^Alarm:";
        mProfile.addProfile(mCr);
        final Calendar c = Calendar.getInstance();
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.HOUR_OF_DAY, 2);
        CalendarAlarmSyncTest.clearEvents();
        CalendarAlarmSyncTest.addEvent(1, 7, c.getTimeInMillis(), "Alarm: Wake up");
        CalendarAlarmSync.syncAll(mContext);
        GlobalMuteController.disable(mContext);
        GlobalMuteController.disableOff(mContext);
    }

    @After
    public void drain() throws Exception {
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
    }

    private AlarmInstance instance() {
        final long alarmId = CalendarAlarmEvent.getEventsForProfile(mCr, mProfile.id).get(0).alarmId;
        return AlarmInstance.getInstancesByAlarmId(mCr, alarmId).get(0);
    }

    /** @return {@code true} if the alarm rang, {@code false} if it stayed quiet */
    private boolean fire(AlarmInstance instance) {
        AlarmStateManager.setFiredState(mContext, instance);
        final AlarmInstance after = AlarmInstance.getInstance(mCr, instance.mId);
        return after != null && after.mAlarmState == AlarmInstance.FIRED_STATE;
    }

    // Saved state

    @Test
    public void tapMeansUntilSwitchedOff() {
        GlobalMuteController.enableUntil(mContext, GlobalMuteController.FOREVER, Mode.VIBRATE);
        GlobalMuteController.offUntil(mContext, GlobalMuteController.FOREVER);
        assertTrue(GlobalMuteController.isActive(mContext));
        assertTrue(GlobalMuteController.isOffActive(mContext));
        GlobalMuteController.disableOff(mContext);
        assertFalse(GlobalMuteController.isOffActive(mContext));
        assertTrue("mute runs on its own", GlobalMuteController.isActive(mContext));
    }

    @Test
    public void offEndingFirstLeavesTheMuteRunning() {
        final long now = System.currentTimeMillis();
        GlobalMuteController.enableUntil(mContext, now + 2 * HOUR, Mode.SILENT);
        GlobalMuteController.offUntil(mContext, now - 1);
        assertFalse(GlobalMuteController.isOffActive(mContext));
        assertTrue(GlobalMuteController.isActive(mContext));
        assertEquals(Mode.SILENT, GlobalMuteController.getMode(mContext));
    }

    @Test
    public void lastModeIsUsedForATapAndVibrateAtFirst() {
        assertEquals(Mode.VIBRATE, GlobalMuteController.getLastMode(mContext));
        GlobalMuteController.enableUntil(mContext, System.currentTimeMillis() + HOUR, Mode.SILENT);
        GlobalMuteController.disable(mContext);
        assertEquals(Mode.SILENT, GlobalMuteController.getLastMode(mContext));
    }

    @Test
    public void backupWithPassedEndsRestoresOff() throws Exception {
        final long now = System.currentTimeMillis();
        GlobalMuteController.enableUntil(mContext, now + HOUR, Mode.SILENT);
        GlobalMuteController.offUntil(mContext, now + HOUR);
        final JSONObject json = GlobalMuteController.exportForBackup(mContext);
        json.put("mute_end_time_millis", now - HOUR);
        json.put("off_end_time_millis", now - HOUR);
        GlobalMuteController.restoreFromBackup(mContext, json);
        assertFalse(GlobalMuteController.isActive(mContext));
        assertFalse(GlobalMuteController.isOffActive(mContext));
        assertEquals(Mode.SILENT, GlobalMuteController.getLastMode(mContext));
        // An older backup without Quiet time leaves it as it is.
        GlobalMuteController.offUntil(mContext, GlobalMuteController.FOREVER);
        GlobalMuteController.restoreFromBackup(mContext, null);
        assertTrue(GlobalMuteController.isOffActive(mContext));
    }

    // Ringing

    @Test
    public void globalOffKeepsTheAlarmQuietAndLogsIt() {
        GlobalMuteController.offUntil(mContext, GlobalMuteController.FOREVER);
        final AlarmInstance instance = instance();
        assertFalse(fire(instance));
        assertNull("used up like a skipped alarm", AlarmInstance.getInstance(mCr, instance.mId));
    }

    @Test
    public void globalOffAlsoKeepsASnoozedAlarmQuiet() {
        final AlarmInstance instance = instance();
        instance.mAlarmState = AlarmInstance.SNOOZE_STATE;
        instance.updateInstance(mCr);
        GlobalMuteController.offUntil(mContext, System.currentTimeMillis() + HOUR);
        assertFalse(fire(AlarmInstance.getInstance(mCr, instance.mId)));
    }

    @Test
    public void alarmRingsAgainAfterGlobalOffEnded() {
        GlobalMuteController.offUntil(mContext, System.currentTimeMillis() - 1);
        GlobalMuteController.enableUntil(mContext, System.currentTimeMillis() + HOUR, Mode.VIBRATE);
        assertTrue(fire(instance()));
        assertTrue("rings, muted", GlobalMuteController.isActive(mContext));
    }

    @Test
    public void testOfAProfileRingsDuringGlobalOff() {
        GlobalMuteController.offUntil(mContext, GlobalMuteController.FOREVER);
        final AlarmInstance test = CalendarProfileTester.create(mContext, mProfile.id, System.currentTimeMillis());
        assertTrue(fire(test));
    }

    @Test
    public void widgetSkipsAlarmsBeforeTheEndOfGlobalOff() {
        assertNotNull(AlarmStateManager.getNextRingingAlarm(mContext));
        GlobalMuteController.offUntil(mContext, System.currentTimeMillis() + 3 * HOUR);
        assertNull(AlarmStateManager.getNextRingingAlarm(mContext));
        GlobalMuteController.offUntil(mContext, System.currentTimeMillis() + HOUR);
        assertNotNull("the alarm after the end shows", AlarmStateManager.getNextRingingAlarm(mContext));
    }

    // Settings screen

    private QuietTimeSettingsFragment open(ActivityController<SettingsActivity> controller) throws Exception {
        drain();
        ShadowLooper.idleMainLooper();
        final QuietTimeSettingsFragment fragment = new QuietTimeSettingsFragment();
        controller.get().getSupportFragmentManager().beginTransaction()
            .replace(R.id.content_frame, fragment).commitNow();
        ShadowLooper.idleMainLooper();
        return fragment;
    }

    @Test
    public void tapOnTheSwitchesTurnsThemOnWithoutEnd() throws Exception {
        try (ActivityController<SettingsActivity> c = Robolectric.buildActivity(SettingsActivity.class).setup()) {
            final QuietTimeSettingsFragment fragment = open(c);
            final SwitchPreferenceCompat mute = fragment.findPreference("key_mighty_global_mute");
            final SwitchPreferenceCompat off = fragment.findPreference("key_global_off");
            assertFalse(mute.isChecked());
            mute.performClick();
            off.performClick();
            assertTrue(mute.isChecked());
            assertTrue(off.isChecked());
            assertEquals(GlobalMuteController.FOREVER, GlobalMuteController.getEndTime(mContext));
            assertEquals(Mode.VIBRATE, GlobalMuteController.getMode(mContext));
            assertEquals(GlobalMuteController.FOREVER, GlobalMuteController.getOffEndTime(mContext));
            assertEquals("On: alarms only vibrate until you switch it off", mute.getSummary().toString());
            assertEquals("On: no alarm rings until you switch it off", off.getSummary().toString());
            mute.performClick();
            assertFalse(mute.isChecked());
            assertFalse(GlobalMuteController.isActive(mContext));
            assertTrue("off stays on", GlobalMuteController.isOffActive(mContext));
            // Nothing lands in the main settings, which have their own backup.
            assertFalse(com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(mContext)
                .contains("key_mighty_global_mute"));
        }
    }

    @Test
    public void longPressOpensTheSheetAndSavesTheChosenEndAndMode() throws Exception {
        try (ActivityController<SettingsActivity> c = Robolectric.buildActivity(SettingsActivity.class).setup()) {
            final QuietTimeSettingsFragment fragment = open(c);
            final RecyclerView list = fragment.getListView();
            list.measure(0, 0);
            list.layout(0, 0, 1080, 2000);
            // Rows: category, Global mute, Global off.
            assertTrue(list.getChildAt(1).performLongClick());
            ShadowLooper.idleMainLooper();
            final CalendarPauseSheet sheet = fragment.getSheet();
            assertNotNull(sheet);
            assertTrue(sheet.getDialog().isShowing());
            assertFalse("a long press doesn't flip the switch", GlobalMuteController.isActive(mContext));
            final var b = sheet.getBinding();
            assertEquals("Silence all alarms until…", b.pauseTitle.getText().toString());
            b.pauseMode.getChildAt(1).performClick(); // No vibration
            b.pauseWeeks.getChildAt(0).performClick(); // 1 hour
            b.pauseConfirm.performClick();
            ShadowLooper.idleMainLooper();
            assertTrue(GlobalMuteController.isActive(mContext));
            assertEquals(Mode.SILENT, GlobalMuteController.getMode(mContext));
            final long end = GlobalMuteController.getEndTime(mContext);
            assertTrue(Math.abs(end - (System.currentTimeMillis() + HOUR)) < 2 * 60_000L);
            final SwitchPreferenceCompat mute = fragment.findPreference("key_mighty_global_mute");
            assertTrue(mute.isChecked());
            assertTrue(mute.getSummary().toString().startsWith("On: alarms are silent until "));

            // Global off: no mode chips, the same presets.
            assertTrue(list.getChildAt(2).performLongClick());
            ShadowLooper.idleMainLooper();
            final var off = fragment.getSheet().getBinding();
            assertEquals("Turn all alarms off until…", off.pauseTitle.getText().toString());
            assertEquals(android.view.View.GONE, off.pauseMode.getVisibility());
            off.pauseConfirm.performClick();
            ShadowLooper.idleMainLooper();
            assertTrue(GlobalMuteController.isOffActive(mContext));
            assertTrue(GlobalMuteController.getOffEndTime(mContext) > System.currentTimeMillis());
        }
    }

    // The black and white "All" switch in the toolbar of the Calendar tab

    /** The app on the Calendar tab, with the "All" switch after sync and settings. */
    static com.best.deskclock.DeskClock openCalendarTab(Application context) {
        com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putBoolean(com.best.deskclock.settings.PreferencesKeys.KEY_IS_FIRST_LAUNCH, false)
            .putBoolean(com.best.deskclock.settings.PreferencesKeys.KEY_ESSENTIAL_PERMISSIONS_GRANTED, true)
            .putInt("selected_tab", com.best.deskclock.uidata.UiDataModel.Tab.CALENDAR_ALARM.ordinal())
            .commit();
        final com.best.deskclock.DeskClock activity =
            Robolectric.buildActivity(com.best.deskclock.DeskClock.class).setup().get();
        ShadowLooper.idleMainLooper(500, java.util.concurrent.TimeUnit.MILLISECONDS);
        // The toolbar gets its switches when the menu is built, which can come a little later
        // on a busy machine: wait for them instead of failing at random.
        for (int i = 0; i < 20 && activity.findViewById(com.best.deskclock.R.id.mute_alarms_switch) == null; i++) {
            activity.invalidateOptionsMenu();
            ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS);
        }
        return activity;
    }

    /** Waits for the profile list to load in the background and lays it out. */
    private void drain(androidx.recyclerview.widget.RecyclerView list) throws Exception {
        drain();
        ShadowLooper.idleMainLooper();
        list.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(2000, android.view.View.MeasureSpec.EXACTLY));
        list.layout(0, 0, 1080, 2000);
    }

    @Test
    public void allSwitchTapTurnsGlobalOffOnWithoutEndAndBack() throws Exception {
        final com.best.deskclock.DeskClock activity = openCalendarTab(mContext);
        final com.google.android.material.materialswitch.MaterialSwitch all =
            activity.findViewById(com.best.deskclock.R.id.all_alarms_switch);
        final android.widget.TextView note = activity.findViewById(com.best.deskclock.R.id.quiet_time_note);
        assertTrue("on while alarms ring", all.isChecked());
        all.performClick();
        ShadowLooper.idleMainLooper();
        assertFalse(all.isChecked());
        assertTrue(GlobalMuteController.isOffActive(mContext));
        assertEquals(GlobalMuteController.FOREVER, GlobalMuteController.getOffEndTime(mContext));
        assertEquals(android.view.View.VISIBLE, note.getVisibility());
        assertTrue("a profile keeps its own switch", CalendarProfile.getProfile(mCr, mProfile.id).enabled);
        final androidx.recyclerview.widget.RecyclerView list = activity.findViewById(com.best.deskclock.R.id.profiles_list);
        drain(list);
        assertEquals("grayed while all are off", 0.6f, list.getChildAt(0).getAlpha(), 0.001f);
        all.performClick();
        ShadowLooper.idleMainLooper();
        drain(list);
        assertEquals(1f, list.getChildAt(0).getAlpha(), 0.001f);
        assertTrue(all.isChecked());
        assertFalse(GlobalMuteController.isOffActive(mContext));
        assertEquals(android.view.View.GONE, note.getVisibility());
    }

    @Test
    public void allSwitchShowsGlobalOffFromQuietTimeAfterResume() {
        final org.robolectric.android.controller.ActivityController<com.best.deskclock.DeskClock> c;
        openCalendarTab(mContext);
        GlobalMuteController.offUntil(mContext, System.currentTimeMillis() + HOUR);
        c = Robolectric.buildActivity(com.best.deskclock.DeskClock.class).setup();
        ShadowLooper.idleMainLooper(500, java.util.concurrent.TimeUnit.MILLISECONDS);
        final com.google.android.material.materialswitch.MaterialSwitch all =
            c.get().findViewById(com.best.deskclock.R.id.all_alarms_switch);
        assertFalse(all.isChecked());
    }

    @Test
    public void allSwitchLongPressOpensTheOffUntilSheet() {
        final com.best.deskclock.DeskClock activity = openCalendarTab(mContext);
        final com.google.android.material.materialswitch.MaterialSwitch all =
            activity.findViewById(com.best.deskclock.R.id.all_alarms_switch);
        assertTrue(all.performLongClick());
        ShadowLooper.idleMainLooper();
        final CalendarPauseSheet sheet = activity.getCalendarAllSwitch().getSheet();
        assertNotNull(sheet);
        assertFalse("a long press doesn't flip the switch", GlobalMuteController.isOffActive(mContext));
        final var b = sheet.getBinding();
        assertEquals("Turn all alarms off until…", b.pauseTitle.getText().toString());
        b.pauseWeeks.getChildAt(0).performClick(); // 1 hour
        b.pauseConfirm.performClick();
        ShadowLooper.idleMainLooper();
        assertTrue(GlobalMuteController.isOffActive(mContext));
        final long end = GlobalMuteController.getOffEndTime(mContext);
        assertTrue(Math.abs(end - (System.currentTimeMillis() + HOUR)) < 2 * 60_000L);
        assertFalse(all.isChecked());
    }

    @Test
    public void allSwitchTurnsOnByItselfWhenTheEndComesWhileOpen() throws Exception {
        final com.best.deskclock.DeskClock activity = openCalendarTab(mContext);
        final com.google.android.material.materialswitch.MaterialSwitch all =
            activity.findViewById(com.best.deskclock.R.id.all_alarms_switch);
        // The app reads the real clock, the main looper runs on Robolectric's clock.
        GlobalMuteController.offUntil(mContext, System.currentTimeMillis() + 300L);
        activity.getCalendarAllSwitch().refresh();
        assertFalse(all.isChecked());
        Thread.sleep(500L);
        ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);
        assertTrue(all.isChecked());
    }
    @Test
    public void muteSwitchTapMutesWithoutEndInTheLastModeAndBack() {
        final com.best.deskclock.DeskClock activity = openCalendarTab(mContext);
        final com.google.android.material.materialswitch.MaterialSwitch mute =
            activity.findViewById(com.best.deskclock.R.id.mute_alarms_switch);
        final com.google.android.material.materialswitch.MaterialSwitch all =
            activity.findViewById(com.best.deskclock.R.id.all_alarms_switch);
        final android.widget.TextView note = activity.findViewById(com.best.deskclock.R.id.quiet_time_note);
        assertFalse("off while alarms ring loud", mute.isChecked());
        mute.performClick();
        ShadowLooper.idleMainLooper();
        assertTrue(mute.isChecked());
        assertTrue(GlobalMuteController.isActive(mContext));
        assertEquals(GlobalMuteController.FOREVER, GlobalMuteController.getEndTime(mContext));
        assertEquals(GlobalMuteController.getLastMode(mContext), GlobalMuteController.getMode(mContext));
        assertEquals(android.view.View.VISIBLE, note.getVisibility());
        assertTrue("mute leaves All alone", all.isChecked());
        assertFalse(GlobalMuteController.isOffActive(mContext));
        mute.performClick();
        ShadowLooper.idleMainLooper();
        assertFalse(mute.isChecked());
        assertFalse(GlobalMuteController.isActive(mContext));
        assertEquals(android.view.View.GONE, note.getVisibility());
    }
    /** Global mute crosses out every profile bell, whichever switch turned it on. */
    @Test
    public void globalMuteCrossesOutTheProfileBells() throws Exception {
        final com.best.deskclock.DeskClock activity = openCalendarTab(mContext);
        final com.google.android.material.materialswitch.MaterialSwitch mute =
            activity.findViewById(com.best.deskclock.R.id.mute_alarms_switch);
        final androidx.recyclerview.widget.RecyclerView list = activity.findViewById(com.best.deskclock.R.id.profiles_list);
        drain(list);
        assertEquals(com.best.deskclock.R.drawable.ic_bell, bellOf(list));
        mute.performClick();
        ShadowLooper.idleMainLooper();
        drain(list);
        assertEquals("toolbar Mute", com.best.deskclock.R.drawable.ic_bell_off, bellOf(list));
        final android.widget.TextView line = list.getChildAt(0).findViewById(com.best.deskclock.R.id.profile_silent);
        assertEquals(android.view.View.VISIBLE, line.getVisibility());
        assertEquals("Silent: Global mute", line.getText().toString());
        assertFalse("the profile's own silence stays off", CalendarProfile.getProfile(mCr, mProfile.id)
            .isSilent(System.currentTimeMillis()));
        mute.performClick();
        ShadowLooper.idleMainLooper();
        drain(list);
        assertEquals(com.best.deskclock.R.drawable.ic_bell, bellOf(list));
        // Turned on elsewhere (Settings, widget): shows when the tab comes back.
        GlobalMuteController.setMuted(mContext, true);
        activity.getCalendarAllSwitch().refresh();
        final ActivityController<com.best.deskclock.DeskClock> c =
            Robolectric.buildActivity(com.best.deskclock.DeskClock.class).setup();
        ShadowLooper.idleMainLooper(500, java.util.concurrent.TimeUnit.MILLISECONDS);
        final androidx.recyclerview.widget.RecyclerView list2 = c.get().findViewById(com.best.deskclock.R.id.profiles_list);
        drain(list2);
        assertEquals("Settings or widget", com.best.deskclock.R.drawable.ic_bell_off, bellOf(list2));
    }
    private static int bellOf(androidx.recyclerview.widget.RecyclerView list) {
        final android.widget.ImageView bell = list.getChildAt(0).findViewById(com.best.deskclock.R.id.profile_bell);
        return Shadows.shadowOf(bell.getDrawable()).getCreatedFromResId();
    }
    @Test
    public void muteSwitchLongPressOpensTheMuteUntilSheet() {
        final com.best.deskclock.DeskClock activity = openCalendarTab(mContext);
        final com.google.android.material.materialswitch.MaterialSwitch mute =
            activity.findViewById(com.best.deskclock.R.id.mute_alarms_switch);
        assertTrue(mute.performLongClick());
        ShadowLooper.idleMainLooper();
        final CalendarPauseSheet sheet = activity.getCalendarAllSwitch().getSheet();
        assertNotNull(sheet);
        assertFalse("a long press doesn't flip the switch", GlobalMuteController.isActive(mContext));
        final var b = sheet.getBinding();
        assertEquals("Silence all alarms until…", b.pauseTitle.getText().toString());
        b.pauseWeeks.getChildAt(0).performClick(); // 1 hour
        b.pauseConfirm.performClick();
        ShadowLooper.idleMainLooper();
        assertTrue(GlobalMuteController.isActive(mContext));
        final long end = GlobalMuteController.getEndTime(mContext);
        assertTrue(Math.abs(end - (System.currentTimeMillis() + HOUR)) < 2 * 60_000L);
        assertTrue(mute.isChecked());
        assertFalse(GlobalMuteController.isOffActive(mContext));
    }
    @Test
    public void muteSwitchShowsGlobalMuteFromQuietTimeAfterResume() {
        openCalendarTab(mContext);
        GlobalMuteController.enableUntil(mContext, System.currentTimeMillis() + HOUR, Mode.SILENT);
        final ActivityController<com.best.deskclock.DeskClock> c =
            Robolectric.buildActivity(com.best.deskclock.DeskClock.class).setup();
        ShadowLooper.idleMainLooper(500, java.util.concurrent.TimeUnit.MILLISECONDS);
        final com.google.android.material.materialswitch.MaterialSwitch mute =
            c.get().findViewById(com.best.deskclock.R.id.mute_alarms_switch);
        assertTrue(mute.isChecked());
    }
    @Test
    public void muteSwitchTurnsOffByItselfWhenTheEndComesWhileOpen() throws Exception {
        final com.best.deskclock.DeskClock activity = openCalendarTab(mContext);
        final com.google.android.material.materialswitch.MaterialSwitch mute =
            activity.findViewById(com.best.deskclock.R.id.mute_alarms_switch);
        // The app reads the real clock, the main looper runs on Robolectric's clock.
        GlobalMuteController.enableUntil(mContext, System.currentTimeMillis() + 300L, Mode.VIBRATE);
        activity.getCalendarAllSwitch().refresh();
        assertTrue(mute.isChecked());
        Thread.sleep(500L);
        ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);
        assertFalse(mute.isChecked());
    }
}
