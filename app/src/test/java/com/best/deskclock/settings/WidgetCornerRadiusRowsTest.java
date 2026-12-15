// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import static android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID;
import static org.junit.Assert.assertEquals;
import static org.robolectric.Shadows.shadowOf;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.widgets.DigitalAppWidgetProvider;
import com.best.deskclock.widgets.NextAlarmAppWidgetProvider;
import com.best.deskclock.widgets.VerticalAppWidgetProvider;
import com.best.deskclock.widgets.WidgetConfiguration;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

/**
 * Pins when the digital, vertical and next-alarm widget screens show the "customize corner radius"
 * switch and the radius slider. Android 12+ only needs a background; older versions also need a
 * custom background color. Written before the three screens share the code (#95).
 */
@RunWith(RobolectricTestRunner.class)
public class WidgetCornerRadiusRowsTest {

    private static final String[] DIGITAL = {
        PreferencesKeys.KEY_DIGITAL_WIDGET_DISPLAY_BACKGROUND,
        PreferencesKeys.KEY_DIGITAL_WIDGET_DEFAULT_BACKGROUND_COLOR,
        PreferencesKeys.KEY_DIGITAL_WIDGET_CUSTOMIZE_BACKGROUND_CORNER_RADIUS,
        PreferencesKeys.KEY_DIGITAL_WIDGET_BACKGROUND_CORNER_RADIUS};
    private static final String[] VERTICAL = {
        PreferencesKeys.KEY_VERTICAL_WIDGET_DISPLAY_BACKGROUND,
        PreferencesKeys.KEY_VERTICAL_WIDGET_DEFAULT_BACKGROUND_COLOR,
        PreferencesKeys.KEY_VERTICAL_WIDGET_CUSTOMIZE_BACKGROUND_CORNER_RADIUS,
        PreferencesKeys.KEY_VERTICAL_WIDGET_BACKGROUND_CORNER_RADIUS};
    private static final String[] NEXT_ALARM = {
        PreferencesKeys.KEY_NEXT_ALARM_WIDGET_DISPLAY_BACKGROUND,
        PreferencesKeys.KEY_NEXT_ALARM_WIDGET_DEFAULT_BACKGROUND_COLOR,
        PreferencesKeys.KEY_NEXT_ALARM_WIDGET_CUSTOMIZE_BACKGROUND_CORNER_RADIUS,
        PreferencesKeys.KEY_NEXT_ALARM_WIDGET_BACKGROUND_CORNER_RADIUS};

    // Android 12+: background alone decides the switch; the slider also needs the switch on.

    @Test
    @Config(sdk = 35)
    public void android12AndLater() throws Exception {
        for (Widget w : Widget.values()) {
            // background, custom color, customizable -> switch visible, slider visible
            w.check(true, false, true, true, true);
            w.check(true, false, false, true, false);
            w.check(false, true, true, false, false);
        }
    }

    // Before Android 12 the rows also need a custom background color.

    @Test
    @Config(sdk = 30)
    public void beforeAndroid12() throws Exception {
        for (Widget w : Widget.values()) {
            w.check(true, true, true, true, true);
            w.check(true, false, true, false, false);
            w.check(true, true, false, true, false);
            w.check(false, true, true, false, false);
        }
    }

    private enum Widget {
        DIGITAL_W(WidgetConfiguration.DigitalWidgetConfiguration.class,
            DigitalAppWidgetProvider.class, R.layout.appwidget_digital, DIGITAL),
        VERTICAL_W(WidgetConfiguration.VerticalWidgetConfiguration.class,
            VerticalAppWidgetProvider.class, R.layout.appwidget_vertical, VERTICAL),
        NEXT_ALARM_W(WidgetConfiguration.NextAlarmWidgetConfiguration.class,
            NextAlarmAppWidgetProvider.class, R.layout.appwidget_next_alarm, NEXT_ALARM);

        final Class<? extends AppCompatActivity> activity;
        final Class<? extends AppWidgetProvider> provider;
        final int layout;
        final String[] keys;

        Widget(Class<? extends AppCompatActivity> activity, Class<? extends AppWidgetProvider> provider,
               int layout, String[] keys) {
            this.activity = activity;
            this.provider = provider;
            this.layout = layout;
            this.keys = keys;
        }

        void check(boolean background, boolean customColor, boolean customizable,
                   boolean switchVisible, boolean sliderVisible) throws Exception {
            final Context context = ApplicationProvider.getApplicationContext();
            final SharedPreferences prefs = DeskClockApplication.getDefaultSharedPreferences(context);
            prefs.edit()
                .putBoolean(keys[0], background)
                .putBoolean(keys[1], !customColor)
                .putBoolean(keys[2], customizable)
                .commit();
            final int widgetId = shadowOf(AppWidgetManager.getInstance(context)).createWidget(provider, layout);
            final Intent launch = new Intent(context, activity).putExtra(EXTRA_APPWIDGET_ID, widgetId);
            try (ActivityController<? extends AppCompatActivity> c = Robolectric.buildActivity(activity, launch)) {
                c.create().start().postCreate(null).resume().visible();
                settle();
                final PreferenceFragmentCompat f = (PreferenceFragmentCompat)
                    c.get().getSupportFragmentManager().findFragmentById(R.id.content_frame);
                final Preference toggle = f.findPreference(keys[2]);
                final Preference slider = f.findPreference(keys[3]);
                final String what = name() + " bg=" + background + " custom=" + customColor
                    + " customizable=" + customizable;
                assertEquals(what + " switch", switchVisible, toggle.isVisible());
                assertEquals(what + " slider", sliderVisible, slider.isVisible());
            }
        }
    }

    private static void settle() throws Exception {
        for (int i = 0; i < 3; i++) {
            AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
    }
}
