// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.app.AlarmManager;
import android.app.Application;
import android.appwidget.AppWidgetManager;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.settings.PreferencesKeys;
import com.best.deskclock.widgets.DigitalAppWidgetProvider;
import com.best.deskclock.widgets.TodayAppWidgetProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlarmManager;

import java.util.Calendar;

/**
 * The widget helpers: the midnight update is set for the next midnight (without waking the
 * phone, #144; inexactly when exact alarms are not allowed) and can be cancelled, widget counts report the change, stable ids
 * never become 0, lock screen widgets are not clickable, font scaling stays within its bounds,
 * and the background colors and AM/PM ratio follow the settings and Android version.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class WidgetUtilsTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();

    private ShadowAlarmManager alarms() {
        return Shadows.shadowOf(mContext.getSystemService(AlarmManager.class));
    }

    private static long nextMidnight() {
        final Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.DAY_OF_YEAR, 1);
        return c.getTimeInMillis();
    }

    private boolean hasMidnightUpdate() {
        for (ShadowAlarmManager.ScheduledAlarm alarm : alarms().getScheduledAlarms()) {
            if (alarm.getTriggerAtMs() == nextMidnight() && alarm.getType() == AlarmManager.RTC) {
                return true;
            }
        }
        return false;
    }

    @Test
    public void dailyUpdateIsSetForNextMidnightAndCanBeCancelled() {
        WidgetUtils.scheduleDailyWidgetUpdate(mContext, TodayAppWidgetProvider.class);
        assertTrue(hasMidnightUpdate());

        WidgetUtils.cancelDailyWidgetUpdate(mContext, TodayAppWidgetProvider.class);
        assertFalse(hasMidnightUpdate());
    }

    @Test
    @Config(sdk = 31)
    public void withoutExactAlarmsTheUpdateIsStillSet() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false);
        try {
            WidgetUtils.scheduleDailyWidgetUpdate(mContext, TodayAppWidgetProvider.class);
            assertTrue(hasMidnightUpdate());
        } finally {
            ShadowAlarmManager.setCanScheduleExactAlarms(true);
        }
    }

    @Test
    public void widgetCountReportsTheChange() {
        final SharedPreferences prefs = DeskClockApplication.getDefaultSharedPreferences(mContext);
        assertEquals(2, WidgetUtils.updateWidgetCount(prefs, DigitalAppWidgetProvider.class, 2));
        assertEquals(-1, WidgetUtils.updateWidgetCount(prefs, DigitalAppWidgetProvider.class, 1));
        assertEquals(-1, WidgetUtils.updateWidgetCount(prefs, DigitalAppWidgetProvider.class, 0));
        assertFalse(prefs.contains("DigitalAppWidgetProvider_widget_count"));
        // The overload that also sends events.
        WidgetUtils.updateWidgetCount(mContext, DigitalAppWidgetProvider.class, 1, com.best.deskclock.R.string.category_digital_widget);
        WidgetUtils.updateWidgetCount(mContext, DigitalAppWidgetProvider.class, 0, com.best.deskclock.R.string.category_digital_widget);
        assertFalse(prefs.contains("DigitalAppWidgetProvider_widget_count"));
    }

    @Test
    public void stableIdsAreNeverZero() {
        assertEquals(1L, WidgetUtils.combineStableIds(0, 0));
        assertEquals((3L << 32) | 4L, WidgetUtils.combineStableIds(3, 4));
        assertEquals(0xffffffffL, WidgetUtils.combineStableIds(0, -1));
        assertEquals(1L, WidgetUtils.getStableIdForCity(null));
    }

    @Test
    public void launchedFromWidgetNeedsTheFlag() {
        assertFalse(WidgetUtils.isLaunchedFromWidget(null));
        assertFalse(WidgetUtils.isLaunchedFromWidget(new Bundle()));
        final Bundle args = new Bundle();
        args.putBoolean(WidgetUtils.KEY_LAUNCHED_FROM_WIDGET, true);
        assertTrue(WidgetUtils.isLaunchedFromWidget(args));
    }

    @Test
    public void lockScreenWidgetsAreNotClickable() {
        final AppWidgetManager wm = AppWidgetManager.getInstance(mContext);
        final int home = Shadows.shadowOf(wm).createWidget(DigitalAppWidgetProvider.class,
            com.best.deskclock.R.layout.appwidget_digital);
        final int lock = Shadows.shadowOf(wm).createWidget(DigitalAppWidgetProvider.class,
            com.best.deskclock.R.layout.appwidget_digital);
        final Bundle keyguard = new Bundle();
        keyguard.putInt(AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY, android.appwidget.AppWidgetProviderInfo.WIDGET_CATEGORY_KEYGUARD);
        wm.updateAppWidgetOptions(lock, keyguard);
        final Bundle homeScreen = new Bundle();
        homeScreen.putInt(AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY, android.appwidget.AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN);
        wm.updateAppWidgetOptions(home, homeScreen);

        assertTrue(WidgetUtils.isWidgetClickable(wm, home));
        assertFalse(WidgetUtils.isWidgetClickable(wm, lock));
    }

    @Test
    public void fontScaleStaysWithinItsBounds() {
        assertEquals(1f, WidgetUtils.getScaleRatio(mContext, new Bundle(), 0, 0), 0f);

        final Bundle tiny = new Bundle();
        tiny.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 10);
        tiny.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 10);
        assertEquals(0.71f, WidgetUtils.getScaleRatio(mContext, tiny, 0, 0), 0.001f);

        final Bundle huge = new Bundle();
        huge.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 5000);
        huge.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 5000);
        assertEquals(1.6f, WidgetUtils.getScaleRatio(mContext, huge, 0, 0), 0.001f);
        // With cities the clock never grows.
        assertEquals(1f, WidgetUtils.getScaleRatio(mContext, huge, 0, 2), 0.001f);
        // Without a size, nothing is scaled.
        assertEquals(1f, WidgetUtils.getScaleRatio(mContext, null, 12345, 0), 0f);
    }

    @Test
    public void amPmRatioFollowsTheSetting() {
        final SharedPreferences prefs = DeskClockApplication.getDefaultSharedPreferences(mContext);
        prefs.edit().putBoolean(PreferencesKeys.KEY_DIGITAL_WIDGET_HIDE_AM_PM, true).commit();
        assertEquals(0f, WidgetUtils.getAmPmRatio(prefs), 0f);
        prefs.edit().putBoolean(PreferencesKeys.KEY_DIGITAL_WIDGET_HIDE_AM_PM, false).commit();
        assertEquals(0.4f, WidgetUtils.getAmPmRatio(prefs), 0f);
    }

    @Test
    public void backgroundColorsUseDynamicColorsFromAndroid12() {
        assertNotEquals(Color.TRANSPARENT, WidgetUtils.getBackgroundColorDay(mContext));
        assertNotEquals(Color.TRANSPARENT, WidgetUtils.getBackgroundColorNight(mContext));
    }

    @Test
    @Config(sdk = 30)
    public void backgroundColorsAreTransparentBeforeAndroid12() {
        assertEquals(Color.TRANSPARENT, WidgetUtils.getBackgroundColorDay(mContext));
        assertEquals(Color.TRANSPARENT, WidgetUtils.getBackgroundColorNight(mContext));
    }

    @Test
    public void roundedIconAndDateFormat() {
        assertTrue(WidgetUtils.createRoundedIcon(40, 20, Color.RED, 8) != null);
        final String date = WidgetUtils.getDateFormat(mContext);
        assertFalse(date.isEmpty());
        assertEquals(Character.toUpperCase(date.charAt(0)), date.charAt(0));
    }
}
