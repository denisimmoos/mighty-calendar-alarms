// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Application;
import android.app.AutomaticZenRule;
import android.app.NotificationManager;
import android.content.ContentResolver;
import android.content.Context;
import android.service.notification.ZenPolicy;

import androidx.test.core.app.ApplicationProvider;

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
import org.robolectric.shadows.ShadowNotificationManager;

/**
 * #118: the app's Do Not Disturb mode lets alarms through, so a Priority Focus never silences the
 * profile's own alarms during the event, whatever the phone's Do Not Disturb settings say.
 * Robolectric keeps no policy in its copy of a rule, so {@link Recorder} keeps what the app sent.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, shadows = CalendarFocusPolicyTest.Recorder.class)
public class CalendarFocusPolicyTest {

    private static final long MIN = 60_000L;

    @Implements(NotificationManager.class)
    public static class Recorder extends ShadowNotificationManager {
        AutomaticZenRule mLastSent;

        @Override
        @Implementation
        protected String addAutomaticZenRule(AutomaticZenRule rule) {
            mLastSent = rule;
            return super.addAutomaticZenRule(rule);
        }

        @Override
        @Implementation
        protected boolean updateAutomaticZenRule(String id, AutomaticZenRule rule) {
            mLastSent = rule;
            return super.updateAutomaticZenRule(id, rule);
        }
    }

    private Context mContext;
    private ContentResolver mCr;
    private Recorder mRecorder;

    @Before
    public void setUp() {
        mContext = ApplicationProvider.getApplicationContext();
        mCr = mContext.getContentResolver();
        mRecorder = Shadow.extract(mContext.getSystemService(NotificationManager.class));
        mRecorder.setNotificationPolicyAccessGranted(true);
        shadowOf((Application) mContext).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
    }

    @Test
    public void theModeLetsAlarmsThrough() {
        final CalendarProfile profile = new CalendarProfile();
        profile.focusEnabled = true;
        profile.focusFilter = CalendarProfile.FOCUS_PRIORITY;
        profile.addProfile(mCr);
        final long now = System.currentTimeMillis();
        final CalendarAlarmEvent event = new CalendarAlarmEvent(profile.id, 7, now - 5 * MIN, "Weekly sync");
        event.end = now + 30 * MIN;
        event.save(mCr);

        CalendarFocus.update(mContext, CalendarProfile.getProfiles(mCr));

        assertNotNull(mRecorder.mLastSent);
        assertNotNull(mRecorder.mLastSent.getZenPolicy());
        assertEquals(ZenPolicy.STATE_ALLOW, mRecorder.mLastSent.getZenPolicy().getPriorityCategoryAlarms());
        assertEquals(NotificationManager.INTERRUPTION_FILTER_PRIORITY, mRecorder.mLastSent.getInterruptionFilter());
    }
}
