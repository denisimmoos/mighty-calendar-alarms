package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Application;
import android.app.AutomaticZenRule;
import android.app.NotificationManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlarmManager;

import java.util.Map;

/** Focus (#112) end to end: stored events in, Do Not Disturb and the notification out. */
@RunWith(RobolectricTestRunner.class)
public class CalendarFocusUpdateTest {

    private static final long MIN = 60_000L;

    private Context mContext;
    private ContentResolver mCr;
    private NotificationManager mNm;

    @Before
    public void setUp() {
        mContext = ApplicationProvider.getApplicationContext();
        mCr = mContext.getContentResolver();
        mNm = mContext.getSystemService(NotificationManager.class);
        shadowOf(mNm).setNotificationPolicyAccessGranted(true);
        shadowOf((Application) mContext).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
    }

    private CalendarProfile addProfile(boolean focus) {
        final CalendarProfile profile = new CalendarProfile();
        profile.focusEnabled = focus;
        profile.addProfile(mCr);
        return profile;
    }

    private CalendarAlarmEvent addEvent(CalendarProfile profile, long begin, long end) {
        final CalendarAlarmEvent event = new CalendarAlarmEvent(profile.id, 7, begin, "Weekly sync");
        event.end = end;
        event.save(mCr);
        return event;
    }

    @Test
    @Config(sdk = 28)
    public void androidPieSetsTheFilterAndPutsTheOldOneBack() {
        mNm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL);
        final CalendarProfile profile = addProfile(true);
        final long now = System.currentTimeMillis();
        final CalendarAlarmEvent event = addEvent(profile, now - 5 * MIN, now + 30 * MIN);

        CalendarFocus.update(mContext, CalendarProfile.getProfiles(mCr));
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALARMS, mNm.getCurrentInterruptionFilter());
        assertEquals(new CalendarFocus.Times(now - 5 * MIN, now + 30 * MIN), CalendarFocus.activeFor(mContext, profile.id));
        assertEquals(1, shadowOf(mNm).getAllNotifications().size());

        // The event was deleted in the calendar: the check removed its row.
        event.delete(mCr);
        CalendarFocus.update(mContext, CalendarProfile.getProfiles(mCr));
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALL, mNm.getCurrentInterruptionFilter());
        assertNull(CalendarFocus.activeFor(mContext, profile.id));
        assertEquals(0, shadowOf(mNm).getAllNotifications().size());
    }

    @Test
    @Config(sdk = 28)
    public void androidPieKeepsTheUsersOwnChange() {
        mNm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL);
        final CalendarProfile profile = addProfile(true);
        final long now = System.currentTimeMillis();
        addEvent(profile, now - 5 * MIN, now + 30 * MIN);
        CalendarFocus.update(mContext, CalendarProfile.getProfiles(mCr));

        // The user turns Do Not Disturb off during the event: it stays off.
        mNm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL);
        CalendarFocus.update(mContext, CalendarProfile.getProfiles(mCr));
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALL, mNm.getCurrentInterruptionFilter());
        assertNull(CalendarFocus.activeFor(mContext, profile.id));
    }

    @Test
    @Config(sdk = 28)
    public void noAccessNoFocus() {
        shadowOf(mNm).setNotificationPolicyAccessGranted(false);
        mNm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL);
        final CalendarProfile profile = addProfile(true);
        final long now = System.currentTimeMillis();
        addEvent(profile, now - 5 * MIN, now + 30 * MIN);
        CalendarFocus.update(mContext, CalendarProfile.getProfiles(mCr));
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALL, mNm.getCurrentInterruptionFilter());
        assertNull(CalendarFocus.activeFor(mContext, profile.id));
    }

    @Test
    @Config(sdk = 35)
    public void android15CreatesItsOwnModeAndFollowsTheUsersOff() throws Exception {
        final CalendarProfile profile = addProfile(true);
        profile.focusFilter = CalendarProfile.FOCUS_PRIORITY;
        profile.updateProfile(mCr);
        final long now = System.currentTimeMillis();
        addEvent(profile, now - 5 * MIN, now + 30 * MIN);

        CalendarFocus.update(mContext, CalendarProfile.getProfiles(mCr));
        final Map<String, AutomaticZenRule> rules = mNm.getAutomaticZenRules();
        assertEquals(1, rules.size());
        final AutomaticZenRule rule = rules.values().iterator().next();
        assertNotNull(rule);
        assertEquals(mContext.getString(R.string.focus_mode_name), rule.getName());
        assertEquals(NotificationManager.INTERRUPTION_FILTER_PRIORITY, rule.getInterruptionFilter());
        // What Android does when the mode goes on.
        mNm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY);
        assertEquals(new CalendarFocus.Times(now - 5 * MIN, now + 30 * MIN), CalendarFocus.activeFor(mContext, profile.id));

        // A second look reuses the rule, also after the app's data was cleared.
        CalendarFocus.update(mContext, CalendarProfile.getProfiles(mCr));
        assertEquals(1, mNm.getAutomaticZenRules().size());
        DeskClockApplication.getDeviceSharedPreferences(mContext, "calendar_focus").edit().remove("rule_id").commit();
        CalendarFocus.update(mContext, CalendarProfile.getProfiles(mCr));
        assertEquals(1, mNm.getAutomaticZenRules().size());
        assertEquals(1, shadowOf(mNm).getAllNotifications().size());

        // The user turns "MCA Focus" off: the card says so at once, the next look ends Focus for
        // this event and takes the notification away, and it stays off.
        mNm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL);
        assertNull(CalendarFocus.activeFor(mContext, profile.id));
        new CalendarFocus.ModeReceiver().onReceive(mContext,
            new Intent(NotificationManager.ACTION_AUTOMATIC_ZEN_RULE_STATUS_CHANGED));
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        assertEquals(0, shadowOf(mNm).getAllNotifications().size());
        CalendarFocus.update(mContext, CalendarProfile.getProfiles(mCr));
        assertEquals(0, shadowOf(mNm).getAllNotifications().size());
        assertNull(CalendarFocus.activeFor(mContext, profile.id));
    }

    @Test
    @Config(sdk = 35)
    public void profileWithoutFocusLeavesDoNotDisturbAlone() {
        final CalendarProfile profile = addProfile(false);
        final long now = System.currentTimeMillis();
        addEvent(profile, now - 5 * MIN, now + 30 * MIN);
        CalendarFocus.update(mContext, CalendarProfile.getProfiles(mCr));
        assertTrue(mNm.getAutomaticZenRules().isEmpty());
        assertNull(CalendarFocus.activeFor(mContext, profile.id));
        // No profile uses Focus: no wake-up for it (battery).
        addEvent(profile, now + 60 * MIN, now + 90 * MIN);
        CalendarFocus.update(mContext, CalendarProfile.getProfiles(mCr));
        for (ShadowAlarmManager.ScheduledAlarm alarm
                : shadowOf(mContext.getSystemService(AlarmManager.class)).getScheduledAlarms()) {
            assertFalse(alarm.operation != null && CalendarFocus.Receiver.class.getName().equals(
                shadowOf(alarm.operation).getSavedIntent().getComponent().getClassName()));
        }
    }

    @Test
    @Config(sdk = 35)
    public void lastFocusProfileSwitchedOffCancelsTheWakeUp() {
        final CalendarProfile profile = addProfile(true);
        final long now = System.currentTimeMillis();
        addEvent(profile, now + 60 * MIN, now + 90 * MIN);
        CalendarFocus.update(mContext, CalendarProfile.getProfiles(mCr));
        assertEquals(1, focusWakeUps());
        profile.focusEnabled = false;
        profile.updateProfile(mCr);
        CalendarFocus.update(mContext, CalendarProfile.getProfiles(mCr));
        assertEquals(0, focusWakeUps());
    }

    private int focusWakeUps() {
        int count = 0;
        for (ShadowAlarmManager.ScheduledAlarm alarm
                : shadowOf(mContext.getSystemService(AlarmManager.class)).getScheduledAlarms()) {
            if (alarm.operation != null && CalendarFocus.Receiver.class.getName().equals(
                shadowOf(alarm.operation).getSavedIntent().getComponent().getClassName())) {
                count++;
            }
        }
        return count;
    }
}
