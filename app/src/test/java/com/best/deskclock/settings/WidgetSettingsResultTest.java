// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import static android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;

import androidx.appcompat.app.AppCompatActivity;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.widgets.AnalogAppWidgetProvider;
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
 * Pins what the four widget settings screens report to the launcher: "cancelled" while nothing
 * was saved, then "OK" with the widget's id once the screen is shown. Written before the shared
 * code of the four screens moved into one place (#95).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class WidgetSettingsResultTest {

    @Test
    public void analog() throws Exception {
        check(WidgetConfiguration.AnalogWidgetConfiguration.class,
            AnalogAppWidgetProvider.class, R.layout.appwidget_analog_default);
    }

    @Test
    public void digital() throws Exception {
        check(WidgetConfiguration.DigitalWidgetConfiguration.class,
            DigitalAppWidgetProvider.class, R.layout.appwidget_digital);
    }

    @Test
    public void nextAlarm() throws Exception {
        check(WidgetConfiguration.NextAlarmWidgetConfiguration.class,
            NextAlarmAppWidgetProvider.class, R.layout.appwidget_next_alarm);
    }

    @Test
    public void vertical() throws Exception {
        check(WidgetConfiguration.VerticalWidgetConfiguration.class,
            VerticalAppWidgetProvider.class, R.layout.appwidget_vertical);
    }

    private static void settle() throws Exception {
        for (int i = 0; i < 3; i++) {
            AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
    }

    private <A extends AppCompatActivity> void check(Class<A> activityClass,
                                                     Class<? extends AppWidgetProvider> provider, int layout)
        throws Exception {
        final Context context = ApplicationProvider.getApplicationContext();
        final int widgetId = shadowOf(AppWidgetManager.getInstance(context)).createWidget(provider, layout);
        final Intent launch = new Intent(context, activityClass)
            .putExtra(EXTRA_APPWIDGET_ID, widgetId);
        try (ActivityController<A> c = Robolectric.buildActivity(activityClass, launch)) {
            c.create().start().postCreate(null);
            settle();
            final A activity = c.get();
            assertEquals(Activity.RESULT_CANCELED, shadowOf(activity).getResultCode());

            c.resume().visible();
            settle();
            assertEquals(Activity.RESULT_OK, shadowOf(activity).getResultCode());
            assertEquals(widgetId, shadowOf(activity).getResultIntent().getIntExtra(EXTRA_APPWIDGET_ID, -1));
        }
    }
}
