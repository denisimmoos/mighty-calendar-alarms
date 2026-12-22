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

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.mighty.calendar.TodayAlarms;
import com.best.deskclock.utils.BackupAndRestoreUtils;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.zip.ZipInputStream;

/** The bell of the Today widget switches between the whole day (default) and what is still to come. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class TodayWidgetModeTest {

    private final Context context = ApplicationProvider.getApplicationContext();

    private static TodayAlarms.Item item(long time, int state) {
        return new TodayAlarms.Item(time, "Stand-up", "", "Work", state, 11, 0, 7, time, time + 1000);
    }

    @Test
    public void upcomingOnlyKeepsWhatIsStillToComeOrRingingNow() {
        final TodayAlarms.Item rang = item(100, TodayAlarms.STATE_RANG);
        final TodayAlarms.Item ringing = item(200, TodayAlarms.STATE_ACTIVE);
        final TodayAlarms.Item offPast = item(300, TodayAlarms.STATE_OFF);
        final TodayAlarms.Item next = item(2000, TodayAlarms.STATE_RINGS);
        final TodayAlarms.Item dismissedEarly = item(3000, TodayAlarms.STATE_RANG);
        final TodayAlarms.Item offLater = item(4000, TodayAlarms.STATE_OFF);
        final List<TodayAlarms.Item> all = List.of(rang, ringing, offPast, next, dismissedEarly, offLater);
        assertEquals(all, TodayAppWidgetProvider.shown(all, 1000, false));
        assertEquals(List.of(ringing, next, offLater), TodayAppWidgetProvider.shown(all, 1000, true));
    }

    @Test
    public void wholeDayIsTheDefaultAndTheBellTogglesIt() {
        assertFalse(TodayAppWidgetProvider.isUpcomingOnly(context));
        final Intent tap = new Intent(context, TodayWidgetModeReceiver.class);
        new TodayWidgetModeReceiver().onReceive(context, tap);
        assertTrue(TodayAppWidgetProvider.isUpcomingOnly(context));
        // Third tap: the statistics (#113); the fourth goes back to the whole day.
        new TodayWidgetModeReceiver().onReceive(context, tap);
        assertFalse(TodayAppWidgetProvider.isUpcomingOnly(context));
        assertTrue(TodayAppWidgetProvider.isStatsScreen(context));
        new TodayWidgetModeReceiver().onReceive(context, tap);
        assertFalse(TodayAppWidgetProvider.isUpcomingOnly(context));
        assertFalse(TodayAppWidgetProvider.isStatsScreen(context));
        ShadowLooper.idleMainLooper();
    }

    @Test
    public void headerAndEmptyTextSayWhichMode() {
        final View upcoming = TodayAppWidgetProvider.build(context, 1, List.of(), 0, true, null).apply(context, null);
        final String date = ((TextView) upcoming.findViewById(R.id.todayHeader)).getText().toString();
        assertTrue(date, date.startsWith(context.getString(R.string.today_widget_header_upcoming, "")));
        assertEquals(context.getString(R.string.today_widget_empty_upcoming),
            ((TextView) upcoming.findViewById(R.id.todayEmpty)).getText().toString());
        assertEquals(context.getString(R.string.today_widget_show_stats),
            upcoming.findViewById(R.id.todayModeToggle).getContentDescription().toString());
        final View stats = TodayAppWidgetProvider.buildStatsScreen(context, 1, null).apply(context, null);
        assertEquals(context.getString(R.string.today_widget_header_stats),
            ((TextView) stats.findViewById(R.id.todayHeader)).getText().toString());
        assertEquals(context.getString(R.string.today_widget_show_whole_day),
            stats.findViewById(R.id.todayModeToggle).getContentDescription().toString());
        final View day = TodayAppWidgetProvider.build(context, 1, List.of(), 0, false, null).apply(context, null);
        assertEquals(context.getString(R.string.today_widget_empty),
            ((TextView) day.findViewById(R.id.todayEmpty)).getText().toString());
    }

    /** A setting: it goes into the main backup. */
    @Test
    public void modeIsInTheBackup() throws Exception {
        DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putBoolean(TodayAppWidgetProvider.KEY_UPCOMING_ONLY, true).commit();
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        BackupAndRestoreUtils.writeFullBackup(context, DeskClockApplication.getDefaultSharedPreferences(context), out);
        final StringBuilder all = new StringBuilder();
        try (ZipInputStream zip = new ZipInputStream(new java.io.ByteArrayInputStream(out.toByteArray()))) {
            while (zip.getNextEntry() != null) {
                all.append(new String(zip.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            }
        }
        assertTrue(all.toString().contains(TodayAppWidgetProvider.KEY_UPCOMING_ONLY));
    }

    /** Issue #148: the statistics screen shows the reset numbers at once. */
    @Test
    public void resettingTheStatisticsRefreshesTheWidget() throws Exception {
        final org.robolectric.shadows.ShadowAppWidgetManager widgets =
            org.robolectric.Shadows.shadowOf(android.appwidget.AppWidgetManager.getInstance(context));
        widgets.setAlwaysRecreateViewsDuringUpdate(true);
        final int id = widgets.createWidget(TodayAppWidgetProvider.class, R.layout.appwidget_today);
        try (org.robolectric.android.controller.ActivityController<com.best.deskclock.settings.SettingsActivity> c =
                 org.robolectric.Robolectric.buildActivity(com.best.deskclock.settings.SettingsActivity.class).setup()) {
            settle();
            final View before = widgets.getViewFor(id);
            com.best.deskclock.settings.MightySettingsRows.showDeviceStatsDialog(c.get(), null);
            ((androidx.appcompat.app.AlertDialog) org.robolectric.shadows.ShadowDialog.getLatestDialog())
                .getButton(android.content.DialogInterface.BUTTON_NEGATIVE).performClick();
            settle();
            org.junit.Assert.assertNotSame("The widget still shows the old numbers", before, widgets.getViewFor(id));
        }
    }

    private static void settle() throws Exception {
        for (int i = 0; i < 3; i++) {
            com.best.deskclock.base.AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
    }
}
