// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.widgets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.mighty.calendar.TodayAlarms;
import com.best.deskclock.mighty.mute.GlobalMuteController;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

/** Quiet time widget: a tap switches Global mute or Global off, the time line says until when. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class QuietTimeWidgetTest {

    private final Context context = ApplicationProvider.getApplicationContext();

    @After
    public void drain() throws Exception {
        com.best.deskclock.mighty.calendar.CalendarAlarmSync.EXECUTOR.submit(() -> { }).get();
        ShadowLooper.idleMainLooper();
    }

    private void tap(String action) {
        new QuietTimeWidgetReceiver().onReceive(context, new Intent(context, QuietTimeWidgetReceiver.class)
            .setAction(action));
    }

    @Test
    public void tapsSwitchMuteAndOffWithoutAnEnd() {
        assertFalse(GlobalMuteController.isActive(context));
        tap(QuietTimeWidgetReceiver.ACTION_TOGGLE_MUTE);
        assertTrue(GlobalMuteController.isActive(context));
        assertEquals(GlobalMuteController.FOREVER, GlobalMuteController.getEndTime(context));
        tap(QuietTimeWidgetReceiver.ACTION_TOGGLE_MUTE);
        assertFalse(GlobalMuteController.isActive(context));

        tap(QuietTimeWidgetReceiver.ACTION_TOGGLE_OFF);
        assertTrue(GlobalMuteController.isOffActive(context));
        assertEquals(GlobalMuteController.FOREVER, GlobalMuteController.getOffEndTime(context));
        tap(QuietTimeWidgetReceiver.ACTION_TOGGLE_OFF);
        assertFalse(GlobalMuteController.isOffActive(context));
    }

    @Test
    public void buttonsShowTheState() {
        final long now = System.currentTimeMillis();
        GlobalMuteController.offUntil(context, now + 3_600_000);
        final View widget = QuietTimeAppWidgetProvider.build(context, now).apply(context, null);
        assertEquals(context.getString(R.string.quiet_widget_mute),
            ((TextView) widget.findViewById(R.id.quietMuteToggle)).getText().toString());
        assertEquals(context.getString(R.string.quiet_widget_alarms_off),
            ((TextView) widget.findViewById(R.id.quietOffToggle)).getText().toString());
        assertTrue(((TextView) widget.findViewById(R.id.quietOffTime)).getText().toString()
            .startsWith(context.getString(R.string.quiet_widget_until, "").replace(" ›", "").trim()));
        // Nothing rings while Global off is on: the mute button is dimmed.
        assertEquals(0.5f, widget.findViewById(R.id.quietMuteButton).getAlpha(), 0.01f);
        assertEquals(context.getString(R.string.quiet_widget_off_turn_off),
            widget.findViewById(R.id.quietOffToggle).getContentDescription().toString());
    }

    /** The button stayed blue after the mute ended: the refresh at the end came hours late. */
    @Test
    public void endTimeWakesUpTheWidgetExactlyAndTurnsItGray() {
        final long end = System.currentTimeMillis() + 60_000;
        GlobalMuteController.enableUntil(context, end, GlobalMuteController.Mode.SILENT);
        GlobalMuteController.offUntil(context, end + 120_000);
        QuietTimeAppWidgetProvider.scheduleRefresh(context);
        final org.robolectric.shadows.ShadowAlarmManager am = org.robolectric.Shadows.shadowOf(
            context.getSystemService(android.app.AlarmManager.class));
        final org.robolectric.shadows.ShadowAlarmManager.ScheduledAlarm alarm = refreshAlarm(am);
        org.junit.Assert.assertNotNull(alarm);
        // The first end (the mute), waking the phone, allowed while idle.
        assertEquals(end + 1000, alarm.getTriggerAtMs());
        assertEquals(android.app.AlarmManager.RTC_WAKEUP, alarm.getType());
        assertTrue(alarm.isAllowWhileIdle());

        // At the end the mute is over: the widget shows it as off.
        GlobalMuteController.enableUntil(context, System.currentTimeMillis() - 1, GlobalMuteController.Mode.SILENT);
        final View widget = QuietTimeAppWidgetProvider.build(context, System.currentTimeMillis()).apply(context, null);
        assertEquals(context.getString(R.string.quiet_widget_mute),
            ((TextView) widget.findViewById(R.id.quietMuteToggle)).getText().toString());
    }

    @Test
    public void nothingWithAnEndPlansNoRefresh() {
        GlobalMuteController.enableUntil(context, GlobalMuteController.FOREVER, GlobalMuteController.Mode.SILENT);
        QuietTimeAppWidgetProvider.scheduleRefresh(context);
        org.junit.Assert.assertNull(refreshAlarm(org.robolectric.Shadows.shadowOf(
            context.getSystemService(android.app.AlarmManager.class))));
    }

    /** @return the widget's refresh among the planned alarms, or null */
    private org.robolectric.shadows.ShadowAlarmManager.ScheduledAlarm refreshAlarm(
            org.robolectric.shadows.ShadowAlarmManager am) {
        final android.app.PendingIntent refresh = QuietTimeAppWidgetProvider.refreshIntent(context);
        for (org.robolectric.shadows.ShadowAlarmManager.ScheduledAlarm a : am.getScheduledAlarms()) {
            if (refresh.equals(a.operation)) {
                return a;
            }
        }
        return null;
    }

    @Test
    public void timeLineSaysUntilWhen() {
        final long now = TodayAlarms.startOfDay(System.currentTimeMillis()) + 8 * 3_600_000L;
        assertEquals(context.getString(R.string.quiet_widget_pick), QuietTimeAppWidgetProvider.timeLine(context, false, 0, now));
        // On without an end: only the way to set one.
        assertEquals(context.getString(R.string.quiet_widget_pick),
            QuietTimeAppWidgetProvider.timeLine(context, true, GlobalMuteController.FOREVER, now));
        final long later = now + 2 * 3_600_000L;
        assertEquals(context.getString(R.string.quiet_widget_until, TodayAlarms.time(context, later)),
            QuietTimeAppWidgetProvider.timeLine(context, true, later, now));
        // Another day: with the weekday.
        final String tomorrow = QuietTimeAppWidgetProvider.timeLine(context, true, now + 86_400_000L, now);
        assertTrue(tomorrow, tomorrow.length() > context.getString(R.string.quiet_widget_until,
            TodayAlarms.time(context, now)).length());
    }
}
