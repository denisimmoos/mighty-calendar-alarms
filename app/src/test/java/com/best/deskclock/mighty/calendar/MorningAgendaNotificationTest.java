// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.app.Notification;
import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;

/** The morning agenda stays for the day and never makes a sound. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rGB")
public class MorningAgendaNotificationTest {

    @Test
    public void staysUntilTheNextAgenda() {
        final Context context = ApplicationProvider.getApplicationContext();
        final Notification n = MorningAgenda.build(context, List.of(), null);
        assertEquals(Notification.FLAG_ONGOING_EVENT, n.flags & Notification.FLAG_ONGOING_EVENT);
        assertEquals(0, n.flags & Notification.FLAG_AUTO_CANCEL);
        assertEquals("Today: no alarms", n.extras.getCharSequence(Notification.EXTRA_TITLE).toString());
    }

    @Test
    public void listsTheAlarms() {
        final Context context = ApplicationProvider.getApplicationContext();
        final Notification n = MorningAgenda.build(context, List.of(
            new TodayAlarms.Item(1000, "Stand-up", "", "Work", TodayAlarms.STATE_RINGS, 1, 0, 1, 1000, 0),
            new TodayAlarms.Item(2000, "Dentist", "", "Personal", TodayAlarms.STATE_OFF, 2, 0, 2, 2000, 0)), null);
        assertEquals("Today: 2 alarms", n.extras.getCharSequence(Notification.EXTRA_TITLE).toString());
        assertNotNull(n.bigContentView);
    }
}
