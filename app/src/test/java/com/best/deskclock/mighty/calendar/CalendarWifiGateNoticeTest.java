// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.provider.AlarmInstance;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowNotificationManager;

/**
 * A calendar alarm skipped by its Wi-Fi condition tells the user why in a notice (away, Wi-Fi
 * off, Wi-Fi not checkable), titled with the alarm's label or a neutral title; without the
 * notification permission nothing is posted. A Wi-Fi check without networks checks nothing,
 * and each status has its text.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class CalendarWifiGateNoticeTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();
    private ShadowNotificationManager mNm;

    @Before
    public void setUp() {
        mNm = Shadows.shadowOf(mContext.getSystemService(NotificationManager.class));
    }

    private static AlarmInstance instance(long id, String label) {
        final AlarmInstance instance = new AlarmInstance(java.util.Calendar.getInstance());
        instance.mId = id;
        instance.mLabel = label;
        return instance;
    }

    private String textOfOnlyNotice() {
        assertEquals(1, mNm.getAllNotifications().size());
        final Notification n = mNm.getAllNotifications().get(0);
        return n.extras.getString(Notification.EXTRA_TITLE) + "|" + n.extras.getCharSequence(Notification.EXTRA_TEXT);
    }

    private void assertNotice(CalendarWifi.Result reason, String label, int textId) {
        mContext.getSystemService(NotificationManager.class).cancelAll();
        CalendarWifiGate.notifySkipped(mContext, instance(5, label), reason);
        final String shownLabel = label.isEmpty() ? mContext.getString(R.string.calendar_alarm_hidden_title) : label;
        assertEquals(mContext.getString(R.string.calendar_alarm_wifi_skipped_title, shownLabel)
            + "|" + mContext.getString(textId), textOfOnlyNotice());
    }

    @Test
    public void skippedAlarmShowsWhy() {
        Shadows.shadowOf(mContext).grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        assertNotice(CalendarWifi.Result.NOT_NEAR, "Alarm: Dentist", R.string.calendar_alarm_wifi_skipped_away);
        assertNotice(CalendarWifi.Result.WIFI_OFF, "Stand-up", R.string.calendar_alarm_wifi_skipped_off);
        assertNotice(CalendarWifi.Result.UNKNOWN, "", R.string.calendar_alarm_wifi_skipped_unknown);
        final Notification n = mNm.getAllNotifications().get(0);
        assertNotNull(n.contentIntent);
        assertTrue((n.flags & Notification.FLAG_AUTO_CANCEL) != 0);
    }

    @Test
    public void withoutNotificationPermissionNothingIsPosted() {
        Shadows.shadowOf(mContext).denyPermissions(Manifest.permission.POST_NOTIFICATIONS);
        CalendarWifiGate.notifySkipped(mContext, instance(6, "Stand-up"), CalendarWifi.Result.NOT_NEAR);
        assertTrue(mNm.getAllNotifications().isEmpty());
    }

    @Test
    public void wifiCheckWithoutNetworksChecksNothing() {
        final CalendarProfile profile = new CalendarProfile();
        profile.wifiCheck = true;
        profile.wifiNetworks = "[]";
        assertEquals(CalendarWifiGate.Status.NO_CHECK, CalendarWifiGate.status(mContext, profile, false));
        assertEquals(CalendarWifiGate.Status.NO_CHECK, CalendarWifiGate.status(mContext, null, false));
    }

    @Test
    public void everyStatusHasItsTextAndSkipFlag() {
        assertEquals(mContext.getString(R.string.calendar_alarm_wifi_status_unknown),
            CalendarWifiGate.describe(mContext, CalendarWifiGate.Status.UNKNOWN));
        for (CalendarWifiGate.Status status : CalendarWifiGate.Status.values()) {
            final String text = CalendarWifiGate.describe(mContext, status);
            assertEquals(status.name(), status == CalendarWifiGate.Status.NO_CHECK, text == null);
        }
        assertTrue(CalendarWifiGate.isSkipping(CalendarWifiGate.Status.UNKNOWN));
        assertFalse(CalendarWifiGate.isSkipping(CalendarWifiGate.Status.WIFI_OFF_RINGS));
        assertFalse(CalendarWifiGate.isSkipping(CalendarWifiGate.Status.NEAR));
    }
}
