package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Application;
import android.app.AutomaticZenRule;
import android.app.NotificationManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.service.notification.Condition;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.provider.CalendarAlarmEvent;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowAlarmManager;
import org.robolectric.shadows.ShadowNotificationManager;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * The phone test of #112, step by step: Focus goes on, the user turns Do Not Disturb off by hand,
 * a new event is added, and Focus must come on again at its start.
 * <p>
 * Robolectric does not tie a rule's state to Do Not Disturb, so {@link ZenModel} does it as AOSP
 * does (ZenModeHelper): a rule is active while its condition is TRUE and the user hasn't snoozed
 * it; turning an active mode off snoozes it; a condition that is not TRUE ends the snooze.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, shadows = CalendarFocusPhoneSequenceTest.ZenModel.class)
public class CalendarFocusPhoneSequenceTest {

    private static final long MIN = 60_000L;

    @Implements(NotificationManager.class)
    public static class ZenModel extends ShadowNotificationManager {
        private final Map<String, Integer> mStates = new HashMap<>();
        private final Set<String> mSnoozed = new HashSet<>();

        @Override
        @Implementation
        protected void setAutomaticZenRuleState(String id, Condition condition) {
            super.setAutomaticZenRuleState(id, condition);
            mStates.put(id, condition.state);
            if (condition.state != Condition.STATE_TRUE) {
                mSnoozed.remove(id);
            }
        }

        @Override
        @Implementation
        protected int getCurrentInterruptionFilter() {
            int filter = NotificationManager.INTERRUPTION_FILTER_ALL;
            for (Map.Entry<String, AutomaticZenRule> e : getAutomaticZenRules().entrySet()) {
                if (isActive(e.getKey()) && e.getValue().isEnabled()) {
                    filter = e.getValue().getInterruptionFilter();
                }
            }
            return filter;
        }

        boolean isActive(String id) {
            return Integer.valueOf(Condition.STATE_TRUE).equals(mStates.get(id)) && !mSnoozed.contains(id);
        }

        /** The user turns the active mode off in Quick Settings. */
        void userTurnsOff() {
            for (String id : mStates.keySet()) {
                if (isActive(id)) {
                    mSnoozed.add(id);
                }
            }
        }
    }

    private Context mContext;
    private ContentResolver mCr;
    private NotificationManager mNm;
    private ZenModel mZen;

    @Before
    public void setUp() {
        mContext = ApplicationProvider.getApplicationContext();
        mCr = mContext.getContentResolver();
        mNm = mContext.getSystemService(NotificationManager.class);
        mZen = Shadow.extract(mNm);
        mZen.setNotificationPolicyAccessGranted(true);
        shadowOf((Application) mContext).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
    }

    private CalendarAlarmEvent addEvent(CalendarProfile profile, long begin, long end, String title) {
        final CalendarAlarmEvent event = new CalendarAlarmEvent(profile.id, begin, begin, title);
        event.end = end;
        event.save(mCr);
        return event;
    }

    private int focusOnLines(long profileId) {
        int count = 0;
        for (CalendarAlarmLog.Entry entry : CalendarAlarmLog.getEntries(mContext, profileId)) {
            if (CalendarAlarmLog.FOCUS.equals(entry.type) && entry.details != null && !entry.details.isEmpty()
                && !CalendarAlarmLog.FOCUS_OFF_BY_USER.equals(entry.details)) {
                count++;
            }
        }
        return count;
    }

    private int focusOffLines(long profileId, boolean byUser) {
        int count = 0;
        for (CalendarAlarmLog.Entry entry : CalendarAlarmLog.getEntries(mContext, profileId)) {
            if (CalendarAlarmLog.FOCUS.equals(entry.type) && (byUser
                ? CalendarAlarmLog.FOCUS_OFF_BY_USER.equals(entry.details) : "".equals(entry.details))) {
                count++;
            }
        }
        return count;
    }

    private long focusWakeUp() {
        for (ShadowAlarmManager.ScheduledAlarm alarm
                : shadowOf(mContext.getSystemService(AlarmManager.class)).getScheduledAlarms()) {
            if (alarm.operation != null && CalendarFocus.Receiver.class.getName().equals(
                shadowOf(alarm.operation).getSavedIntent().getComponent().getClassName())) {
                return alarm.triggerAtTime;
            }
        }
        return 0;
    }

    private void receiverFires() throws Exception {
        new CalendarFocus.Receiver().onReceive(mContext, new Intent(mContext, CalendarFocus.Receiver.class));
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
    }

    @Test
    public void focusComesBackForTheNextEventAfterAManualOff() throws Exception {
        final CalendarProfile profile = new CalendarProfile();
        profile.focusEnabled = true;
        profile.addProfile(mCr);
        long now = System.currentTimeMillis();

        // 08:40 event A starts: Focus on.
        addEvent(profile, now - MIN, now + 60 * MIN, "A");
        CalendarFocus.update(mContext, CalendarProfile.getProfiles(mCr));
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALARMS, mNm.getCurrentInterruptionFilter());
        assertEquals(1, focusOnLines(profile.id));

        // The user turns Do Not Disturb off; Android tells the app.
        mZen.userTurnsOff();
        new CalendarFocus.ModeReceiver().onReceive(mContext,
            new Intent(NotificationManager.ACTION_AUTOMATIC_ZEN_RULE_STATUS_CHANGED));
        CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALL, mNm.getCurrentInterruptionFilter());
        assertEquals("the log says the user turned Focus off", 1, focusOffLines(profile.id, true));
        assertEquals(0, focusOffLines(profile.id, false));

        // 08:49 a new event B is added a moment ahead; the calendar check runs Focus.
        now = System.currentTimeMillis();
        final long begin = now + 1500;
        addEvent(profile, begin, begin + 60 * MIN, "B");
        CalendarFocus.update(mContext, CalendarProfile.getProfiles(mCr));
        assertEquals("a wake-up at B's start", begin, focusWakeUp());
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALL, mNm.getCurrentInterruptionFilter());

        // 08:50 B starts: the wake-up fires.
        Thread.sleep(Math.max(0, begin - System.currentTimeMillis() + 100));
        receiverFires();
        assertEquals(2, focusOnLines(profile.id));
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALARMS, mNm.getCurrentInterruptionFilter());
    }

    @Test
    public void focusComesOnForAnEventMovedAfterAManualOff() throws Exception {
        final CalendarProfile profile = new CalendarProfile();
        profile.focusEnabled = true;
        profile.addProfile(mCr);
        long now = System.currentTimeMillis();

        final CalendarAlarmEvent first = addEvent(profile, now - MIN, now + 60 * MIN, "A");
        CalendarFocus.update(mContext, CalendarProfile.getProfiles(mCr));
        mZen.userTurnsOff();
        CalendarFocus.update(mContext, CalendarProfile.getProfiles(mCr));
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALL, mNm.getCurrentInterruptionFilter());

        // The user moves the event to a new time: the check deletes its row and adds a new one,
        // which may get the same row id.
        first.delete(mCr);
        now = System.currentTimeMillis();
        final CalendarAlarmEvent moved = addEvent(profile, now - 1000, now + 60 * MIN, "A");
        CalendarFocus.update(mContext, CalendarProfile.getProfiles(mCr));
        assertEquals(2, focusOnLines(profile.id));
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALARMS, mNm.getCurrentInterruptionFilter());

        // The event is deleted: Focus goes off by itself, a plain "Focus off" line.
        moved.delete(mCr);
        CalendarFocus.update(mContext, CalendarProfile.getProfiles(mCr));
        assertEquals(NotificationManager.INTERRUPTION_FILTER_ALL, mNm.getCurrentInterruptionFilter());
        assertEquals(1, focusOffLines(profile.id, false));
        assertEquals(1, focusOffLines(profile.id, true));
        assertEquals(mContext.getString(R.string.focus_off_by_user),
            describeOff(profile.id));
    }

    private String describeOff(long profileId) {
        for (CalendarAlarmLog.Entry entry : CalendarAlarmLog.getEntries(mContext, profileId)) {
            if (CalendarAlarmLog.FOCUS_OFF_BY_USER.equals(entry.details)) {
                return CalendarAlarmLog.describeOutcome(mContext, entry);
            }
        }
        return null;
    }
}
