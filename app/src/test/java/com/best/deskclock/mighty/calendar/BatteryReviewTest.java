// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.AlarmManager;
import android.appwidget.AppWidgetManager;
import android.app.Application;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutManager;
import android.os.Looper;
import android.provider.CalendarContract;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.alarms.AlarmStateManager;
import com.best.deskclock.alarms.ExactAlarmPermissionReceiver;
import com.best.deskclock.backup.DeskClockBackupAgent;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.mighty.backup.JsonBackupManager;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarProfile;
import com.best.deskclock.utils.AlarmUtils;
import com.best.deskclock.utils.WidgetUtils;
import com.best.deskclock.widgets.DailyWidgetUpdateReceiver;
import com.best.deskclock.widgets.NextAlarmAppWidgetProvider;
import com.best.deskclock.widgets.TodayAppWidgetProvider;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlarmManager;
import org.robolectric.util.ReflectionHelpers;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.SimpleTimeZone;
import java.util.TimeZone;
import java.util.function.ObjIntConsumer;

/**
 * Battery review of 1.5.8-beta (#86 to #91): the same results with less work in the background.
 */
@RunWith(RobolectricTestRunner.class)
/** Also checked locally on Android 8, 16 and 17 (sdk = {26, 36, 37}); one SDK on CI, as more ran out of memory. */
@Config(sdk = 34)
public class BatteryReviewTest {

    private Application mContext;
    private ContentResolver mCr;
    private ShadowAlarmManager mAlarms;

    @Before
    public void setUp() throws Exception {
        // The app start sets the waiting alarms in the background (#88): let it finish, so its
        // refresh doesn't count in the tests below.
        AppExecutors.getDiskIO().submit(() -> { }).get();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        mContext = ApplicationProvider.getApplicationContext();
        mCr = mContext.getContentResolver();
        mAlarms = Shadows.shadowOf(mContext.getSystemService(AlarmManager.class));
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.READ_CALENDAR);
        Robolectric.setupContentProvider(CalendarAlarmSyncTest.FakeCalendarProvider.class, CalendarContract.AUTHORITY);
        CalendarAlarmSyncTest.clearEvents();
        NextAlarmWifiRefresher.resetForTest();
    }

    @After
    public void drain() throws Exception {
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        AppExecutors.getDiskIO().submit(() -> { }).get();
    }

    private CalendarProfile addProfile() {
        final CalendarProfile profile = new CalendarProfile();
        profile.name = "Work";
        profile.calendarId = 7;
        profile.calendarName = "Calendar 7";
        profile.accountName = "someone@example.com";
        profile.titleRegex = "^Alarm:";
        profile.ringAtStart = true;
        profile.addProfile(mCr);
        return profile;
    }

    private static long hoursFromNow(int hours) {
        final Calendar c = Calendar.getInstance();
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.HOUR_OF_DAY, hours);
        return c.getTimeInMillis();
    }

    private int nextAlarmBroadcasts() {
        int count = 0;
        for (Intent intent : Shadows.shadowOf(mContext).getBroadcastIntents()) {
            count += AlarmUtils.ACTION_NEXT_ALARM_CHANGED_BY_CLOCK.equals(intent.getAction()) ? 1 : 0;
        }
        return count;
    }

    /** #86: a check that sets several alarms refreshes the widgets and the Clock tab once. */
    @Test
    public void calendarCheckRefreshesTheWidgetsOnce() {
        addProfile();
        for (int i = 1; i <= 5; i++) {
            CalendarAlarmSyncTest.addEvent(i, 7, hoursFromNow(i + 1), "Alarm: " + i);
        }
        Shadows.shadowOf(mContext).clearBroadcastIntents();

        CalendarAlarmSync.syncAll(mContext);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));

        assertEquals(5, AlarmInstance.getInstances(mCr, null).size());
        assertEquals(1, nextAlarmBroadcasts());
        // And the next-alarm indicator is set, as before.
        boolean indicator = false;
        for (ShadowAlarmManager.ScheduledAlarm alarm : mAlarms.getScheduledAlarms()) {
            indicator |= alarm.getAlarmClockInfo() != null;
        }
        assertTrue(indicator);
    }

    /** #93: a widget update reads the next alarm and its event off the main thread, then shows it. */
    @Test
    public void widgetUpdateReadsTheNextAlarmOffTheMainThread() throws Exception {
        addProfile();
        CalendarAlarmSyncTest.addEvent(1, 7, hoursFromNow(2), "Alarm: Dentist");
        CalendarAlarmSync.syncAll(mContext);
        drain();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        final AppWidgetManager wm = AppWidgetManager.getInstance(mContext);
        final int widget = Shadows.shadowOf(wm).createWidget(
            NextAlarmAppWidgetProvider.class, R.layout.appwidget_next_alarm);

        AlarmStateManager.sNextAlarmReadOnMainForTest = false;
        WidgetUtils.updateAllDigitalWidgets(mContext);
        AppExecutors.getDiskIO().submit(() -> { }).get();
        Shadows.shadowOf(Looper.getMainLooper()).idle();

        assertFalse(AlarmStateManager.sNextAlarmReadOnMainForTest);
        assertNotNull(Shadows.shadowOf(wm).getViewFor(widget));
    }

    private String eventTimeOf(int widget) {
        final TextView line = Shadows.shadowOf(AppWidgetManager.getInstance(mContext)).getViewFor(widget)
            .findViewById(R.id.nextAlarmEventTime);
        return line.getText().toString();
    }

    private static TimeZone zoneAtHour(int hour) {
        final int offset = hour - Calendar.getInstance(TimeZone.getTimeZone("UTC")).get(Calendar.HOUR_OF_DAY);
        return new SimpleTimeZone(offset * 3_600_000, "Test" + hour);
    }

    /**
     * #136: the update at midnight also shows "Today" on the Next alarm widget, reads off the main
     * thread and plans the next midnight. The phone's time zone moves the test over midnight.
     */
    @Test
    public void nextAlarmWidgetSaysTodayAfterMidnight() throws Exception {
        final TimeZone zone = TimeZone.getDefault();
        try {
            // 23:xx: an event in two hours is tomorrow.
            TimeZone.setDefault(zoneAtHour(23));
            addProfile();
            CalendarAlarmSyncTest.addEvent(1, 7, hoursFromNow(2), "Alarm: Dentist");
            CalendarAlarmSync.syncAll(mContext);
            final int widget = Shadows.shadowOf(AppWidgetManager.getInstance(mContext)).createWidget(
                NextAlarmAppWidgetProvider.class, R.layout.appwidget_next_alarm);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
            drain();
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            final String tomorrow = mContext.getString(R.string.calendar_info_tomorrow);
            assertTrue(eventTimeOf(widget), eventTimeOf(widget).startsWith(tomorrow));

            // 0:xx the next day.
            TimeZone.setDefault(zoneAtHour(24));
            AlarmStateManager.sNextAlarmReadOnMainForTest = false;
            mContext.sendBroadcast(new Intent(mContext, DailyWidgetUpdateReceiver.class));
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            AppExecutors.getDiskIO().submit(() -> { }).get();
            Shadows.shadowOf(Looper.getMainLooper()).idle();

            final String today = mContext.getString(R.string.calendar_info_today);
            assertTrue(eventTimeOf(widget), eventTimeOf(widget).startsWith(today));
            assertFalse(AlarmStateManager.sNextAlarmReadOnMainForTest);
            final long nextMidnight = TodayAlarms.endOfDay(System.currentTimeMillis());
            boolean planned = false;
            for (ShadowAlarmManager.ScheduledAlarm alarm : mAlarms.getScheduledAlarms()) {
                planned |= alarm.operation != null && alarm.getTriggerAtMs() == nextMidnight
                    && new ComponentName(mContext, DailyWidgetUpdateReceiver.class).equals(
                        Shadows.shadowOf(alarm.operation).getSavedIntent().getComponent());
            }
            assertTrue("next midnight planned", planned);
        } finally {
            TimeZone.setDefault(zone);
        }
    }

    /** #86: changes in a row outside a check share one refresh too. */
    @Test
    public void updatesInARowShareOneRefresh() {
        Shadows.shadowOf(mContext).clearBroadcastIntents();
        AlarmStateManager.updateNextAlarm(mContext);
        AlarmStateManager.updateNextAlarm(mContext);
        AlarmStateManager.updateNextAlarm(mContext);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        assertEquals(1, nextAlarmBroadcasts());
    }

    /** #87: inside one widget update every caller gets the same next alarm, read once. */
    @Test
    public void nextRingingAlarmIsWorkedOutOncePerWidgetUpdate() {
        addProfile();
        CalendarAlarmSyncTest.addEvent(1, 7, hoursFromNow(2), "Alarm: Meeting");
        CalendarAlarmSync.syncAll(mContext);
        final AlarmInstance before = AlarmStateManager.getNextRingingAlarm(mContext);
        assertNotNull(before);

        final AlarmInstance[] inside = new AlarmInstance[2];
        AlarmStateManager.withNextRingingAlarm(mContext, () -> {
            inside[0] = AlarmStateManager.getNextRingingAlarm(mContext);
            // Gone from the database, but this update keeps its answer.
            AlarmInstance.deleteInstance(mCr, before.mId);
            inside[1] = AlarmStateManager.getNextRingingAlarm(mContext);
        });

        assertEquals(before.mId, inside[0].mId);
        assertSame(inside[0], inside[1]);
        assertNull("after the update it is read again", AlarmStateManager.getNextRingingAlarm(mContext));
    }

    private static Intent markerIntent(Application context) {
        return new Intent(context, ExactAlarmPermissionReceiver.class).setAction("com.best.deskclock.action.ALARMS_KEPT");
    }

    /** #88: the waiting alarms are set again only when Android deleted them. */
    @Test
    public void alarmsAreSetAgainOnlyAfterTheyWereLost() {
        // Android 8 to 14: the app's start already set the marker; 15 and newer don't need it.
        forceStop();
        assertTrue(AlarmStateManager.wereAlarmsLost(mContext));

        AlarmStateManager.rescheduleWaitingInstances(mContext);
        assertFalse(AlarmStateManager.wereAlarmsLost(mContext));
        // The marker doesn't wake the phone.
        boolean marker = false;
        for (ShadowAlarmManager.ScheduledAlarm alarm : mAlarms.getScheduledAlarms()) {
            if (alarm.operation != null && "com.best.deskclock.action.ALARMS_KEPT".equals(
                    Shadows.shadowOf(alarm.operation).getSavedIntent().getAction())) {
                marker = true;
                assertEquals(AlarmManager.RTC, alarm.type);
            }
        }
        assertTrue(marker);

        forceStop();
        assertTrue(AlarmStateManager.wereAlarmsLost(mContext));
    }

    /** What "Force stop" does to the marker: Android deletes the app's alarms and pending intents. */
    private void forceStop() {
        final PendingIntent pi = PendingIntent.getBroadcast(mContext, 0, markerIntent(mContext),
            PendingIntent.FLAG_NO_CREATE | PendingIntent.FLAG_IMMUTABLE);
        if (pi != null) {
            mContext.getSystemService(AlarmManager.class).cancel(pi);
            pi.cancel();
        }
    }

    /**
     * #86: a check runs as one batch, and the Wi-Fi scan 2 minutes before an alarm of a Wi-Fi
     * profile is still planned as a wake-up that works in deep sleep.
     */
    @Test
    public void wifiPrescanIsStillPlannedAfterABatchedCheck() {
        final CalendarProfile profile = addProfile();
        profile.wifiCheck = true;
        profile.wifiNetworks = CalendarWifi.toJson(List.of(new CalendarWifi.Network("Home", "")));
        profile.updateProfile(mCr);
        final long begin = hoursFromNow(2);
        CalendarAlarmSyncTest.addEvent(1, 7, begin, "Alarm: Meeting");

        CalendarAlarmSync.syncAll(mContext);

        boolean prescan = false;
        for (ShadowAlarmManager.ScheduledAlarm alarm : mAlarms.getScheduledAlarms()) {
            if (alarm.operation != null && Shadows.shadowOf(alarm.operation).getSavedIntent().getComponent() != null
                    && CalendarWifiPrescan.class.getName().equals(
                        Shadows.shadowOf(alarm.operation).getSavedIntent().getComponent().getClassName())) {
                prescan = true;
                assertEquals(begin - CalendarWifiPrescan.LEAD_MS, alarm.getTriggerAtMs());
                assertEquals(AlarmManager.RTC_WAKEUP, alarm.type);
                assertTrue("allowed while idle", alarm.allowWhileIdle);
            }
        }
        assertTrue("Wi-Fi scan before the alarm planned", prescan);
    }

    /** #88: a battery saver that deletes the alarms but not the marker is noticed too. */
    @Test
    public void alarmsDeletedWithoutTheMarkerAreNoticed() {
        addProfile();
        CalendarAlarmSyncTest.addEvent(1, 7, hoursFromNow(2), "Alarm: Meeting");
        CalendarAlarmSync.syncAll(mContext);
        AlarmStateManager.rescheduleWaitingInstances(mContext);
        assertFalse(AlarmStateManager.wereAlarmsLost(mContext));

        final AlarmManager am = mContext.getSystemService(AlarmManager.class);
        for (ShadowAlarmManager.ScheduledAlarm alarm : new ArrayList<>(mAlarms.getScheduledAlarms())) {
            if (alarm.operation != null && !"com.best.deskclock.action.ALARMS_KEPT".equals(
                    Shadows.shadowOf(alarm.operation).getSavedIntent().getAction())) {
                am.cancel(alarm.operation);
            }
        }
        assertTrue(AlarmStateManager.wereAlarmsLost(mContext));
        AlarmStateManager.rescheduleWaitingInstances(mContext);
        assertFalse(AlarmStateManager.wereAlarmsLost(mContext));
    }

    /** #89: the widgets are refreshed only when another alarm is shown than before. */
    @Test
    public void wifiListenerRefreshesOnlyForAnotherAlarm() {
        assertTrue(NextAlarmWifiRefresher.noteShown(mContext, 5));
        assertFalse(NextAlarmWifiRefresher.noteShown(mContext, 5));
        // A new process remembers what was shown.
        NextAlarmWifiRefresher.resetForTest();
        assertFalse(NextAlarmWifiRefresher.noteShown(mContext, 5));
        assertTrue(NextAlarmWifiRefresher.noteShown(mContext, -1));
    }

    /** #89: without a Wi-Fi profile the listener reads nothing more. */
    @Test
    public void wifiStateIsEmptyWithoutWifiProfile() {
        addProfile();
        assertEquals("", NextAlarmWifiRefresher.wifiState(mContext));
    }

    private CalendarProfile.EventFilter filter(boolean matchAll) {
        final CalendarProfile profile = new CalendarProfile();
        profile.titleRegex = "^Alarm:";
        profile.locationRegex = "Room";
        profile.matchAll = matchAll;
        return profile.compileFilter();
    }

    private DeviceCalendars.EventInstance instance(long id, String title) {
        CalendarAlarmSyncTest.addEvent(id, 7, hoursFromNow(2), title);
        CalendarAlarmSyncTest.ROOMS.put(id, List.<String[]>of(new String[]{"Room 1", "room1@example.com"}));
        for (DeviceCalendars.EventInstance instance
                : DeviceCalendars.getEventInstances(mContext, 7, System.currentTimeMillis(), hoursFromNow(3))) {
            if (instance.eventId == id) {
                return instance;
            }
        }
        throw new AssertionError("event " + id + " not read");
    }

    /** #90: the booked rooms are read only when the title leaves the answer open. */
    @Test
    public void roomsAreReadOnlyWhenTheTitleDoesNotDecide() {
        final DeviceCalendars.EventInstance alarm = instance(1, "Alarm: Meeting");
        final DeviceCalendars.EventInstance other = instance(2, "Meeting");
        CalendarAlarmSyncTest.ROOM_QUERIES = 0;

        // Any filter: the title alone matches.
        assertEquals(Boolean.TRUE, DeviceCalendars.matches(mContext, filter(false), alarm));
        // All filters: the title alone fails.
        assertEquals(Boolean.FALSE, DeviceCalendars.matches(mContext, filter(true), other));
        assertEquals(0, CalendarAlarmSyncTest.ROOM_QUERIES);

        // Any filter, title fails: the room decides.
        assertEquals(Boolean.TRUE, DeviceCalendars.matches(mContext, filter(false), other));
        // All filters, title matches: the room must match too.
        assertEquals(Boolean.TRUE, DeviceCalendars.matches(mContext, filter(true), alarm));
        assertEquals(2, CalendarAlarmSyncTest.ROOM_QUERIES);
    }

    /** #90: descriptions are read only for a profile that filters by them. */
    @Test
    public void descriptionsAreReadOnlyWhenNeeded() {
        CalendarAlarmSyncTest.addEvent(1, 7, hoursFromNow(2), "Alarm: Meeting");
        CalendarAlarmSyncTest.EVENT_DETAILS.put(1L, new String[]{"Join the call", ""});
        final long now = System.currentTimeMillis();
        assertEquals("", DeviceCalendars.getEventInstances(mContext, 7, now, hoursFromNow(3), -1, false)
            .get(0).description);
        assertEquals("Join the call", DeviceCalendars.getEventInstances(mContext, 7, now, hoursFromNow(3), -1, true)
            .get(0).description);
    }

    /** #90: a profile with a description filter still finds its events in a check. */
    @Test
    public void descriptionFilterStillWorksInACheck() {
        final CalendarProfile profile = addProfile();
        profile.titleRegex = "";
        profile.descriptionRegex = "call";
        profile.updateProfile(mCr);
        CalendarAlarmSyncTest.addEvent(1, 7, hoursFromNow(2), "Meeting");
        CalendarAlarmSyncTest.EVENT_DETAILS.put(1L, new String[]{"Join the call", ""});
        CalendarAlarmSyncTest.addEvent(2, 7, hoursFromNow(3), "Lunch");

        CalendarAlarmSync.syncAll(mContext);

        assertEquals(1, AlarmInstance.getInstances(mCr, null).size());
    }

    private boolean hasNewDayWakeUp() {
        for (ShadowAlarmManager.ScheduledAlarm alarm : mAlarms.getScheduledAlarms()) {
            if (alarm.operation != null && "com.best.deskclock.action.TODAY_NEW_DAY".equals(
                    Shadows.shadowOf(alarm.operation).getSavedIntent().getAction())) {
                return true;
            }
        }
        return false;
    }

    /** #91: no midnight wake-up without a Today widget or an agenda on screen. */
    @Test
    public void midnightWakeUpOnlyWithATodayWidget() {
        MorningAgenda.schedule(mContext);
        assertFalse(hasNewDayWakeUp());

        Shadows.shadowOf(AppWidgetManager.getInstance(mContext))
            .createWidget(TodayAppWidgetProvider.class, R.layout.appwidget_today);
        MorningAgenda.schedule(mContext);
        assertTrue(hasNewDayWakeUp());
    }

    /**
     * #103: shortcuts, notification channels and the backup work are set after an update or a
     * change of language, not at every process start.
     */
    @Test
    public void processStartSetsShortcutsAndChannelsOnlyAfterAChange() throws Exception {
        final NotificationManager nm = mContext.getSystemService(NotificationManager.class);
        final ShortcutManager sm = mContext.getSystemService(ShortcutManager.class);
        // The app's start (after the install) set them.
        AppExecutors.getDiskIO().submit(() -> { }).get();
        final int channels = nm.getNotificationChannels().size();
        final int shortcuts = sm.getDynamicShortcuts().size();
        assertTrue(channels > 0);
        assertTrue(shortcuts > 0);
        // The next start: nothing changed, nothing is set again.
        sm.removeAllDynamicShortcuts();
        for (NotificationChannel channel : nm.getNotificationChannels()) {
            nm.deleteNotificationChannel(channel.getId());
        }
        assertFalse(DeskClockApplication.updateAfterChange(mContext));
        AppExecutors.getDiskIO().submit(() -> { }).get();
        assertEquals(0, nm.getNotificationChannels().size());
        assertEquals(0, sm.getDynamicShortcuts().size());
        // After an update (or a new language) the same shortcuts and channels come back, once.
        DeskClockApplication.getDeviceSharedPreferences(mContext, "app_start").edit().clear().commit();
        assertTrue(DeskClockApplication.updateAfterChange(mContext));
        AppExecutors.getDiskIO().submit(() -> { }).get();
        assertEquals(channels, nm.getNotificationChannels().size());
        assertEquals(shortcuts, sm.getDynamicShortcuts().size());
        assertFalse(DeskClockApplication.updateAfterChange(mContext));
    }

    /**
     * #103: an Android restore into the same install (same version, same languages) brings back
     * the old stamp, but not the backup work (WorkManager's database is not in the backup and
     * can't be set during the restore): the next start must set it again.
     */
    @Test
    public void restoreIntoTheSameInstallSetsTheBackupWorkAgainAtTheNextStart() throws Exception {
        AppExecutors.getDiskIO().submit(() -> { }).get();
        assertFalse(DeskClockApplication.updateAfterChange(mContext));
        final DeskClockBackupAgent agent = new DeskClockBackupAgent();
        ReflectionHelpers.callInstanceMethod(agent, "attachBaseContext",
            ReflectionHelpers.ClassParameter.from(Context.class, mContext));
        agent.onRestoreFinished();
        assertTrue(DeskClockApplication.updateAfterChange(mContext));
        AppExecutors.getDiskIO().submit(() -> { }).get();
    }

    /**
     * #107: when the backup work can't be set after an update, the next start tries again. The
     * test makes setting the work throw, as it can on a device.
     */
    @Test
    public void failedBackupScheduleIsTriedAgainAtTheNextStart() throws Exception {
        AppExecutors.getDiskIO().submit(() -> { }).get();
        final ObjIntConsumer<Context> schedule = DeskClockApplication.sScheduleBackup;
        final int[] calls = {0};
        DeskClockApplication.sScheduleBackup = (context, hours) -> {
            calls[0]++;
            throw new IllegalStateException("WorkManager not ready");
        };
        try {
            JsonBackupManager.setScheduleEnabled(mContext, true);
            DeskClockApplication.getDeviceSharedPreferences(mContext, "app_start").edit().clear().commit();
            assertTrue(DeskClockApplication.updateAfterChange(mContext));
            assertTrue(DeskClockApplication.updateAfterChange(mContext));
            assertEquals(2, calls[0]);
            // Once it works, the stamp is saved and later starts skip it.
            DeskClockApplication.sScheduleBackup = (context, hours) -> calls[0]++;
            assertTrue(DeskClockApplication.updateAfterChange(mContext));
            assertFalse(DeskClockApplication.updateAfterChange(mContext));
            assertEquals(3, calls[0]);
        } finally {
            DeskClockApplication.sScheduleBackup = schedule;
            JsonBackupManager.setScheduleEnabled(mContext, false);
        }
        AppExecutors.getDiskIO().submit(() -> { }).get();
    }

    /** #138: a longer meeting reaches the widgets with one refresh, a check without changes asks for none. */
    @Test
    public void changedEndRefreshesTheWidgetsOnce() {
        addProfile();
        for (int i = 1; i <= 3; i++) {
            CalendarAlarmSyncTest.addEvent(i, 7, hoursFromNow(i + 1), "Alarm: " + i);
        }
        CalendarAlarmSync.syncAll(mContext);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        Shadows.shadowOf(mContext).clearBroadcastIntents();

        CalendarAlarmSync.syncAll(mContext);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        assertEquals("nothing changed", 0, nextAlarmBroadcasts());

        // Two events end later; their alarms at the start stay as they are.
        CalendarAlarmSyncTest.ENDS.put(1L, hoursFromNow(8));
        CalendarAlarmSyncTest.ENDS.put(2L, hoursFromNow(9));
        CalendarAlarmSync.syncAll(mContext);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        assertEquals("two ends changed", 1, nextAlarmBroadcasts());

        CalendarAlarmSync.syncAll(mContext);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2));
        assertEquals("nothing changed since", 1, nextAlarmBroadcasts());
    }
}
