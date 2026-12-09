// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.widgets;

import static org.junit.Assert.assertEquals;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.LayoutInflater;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Issue #67: the off-screen sizer of the vertical widget shows the hours view that the
 * measurement then reads, also when only the digital widget's clock color is custom.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class VerticalWidgetSizerTest {

    @Test
    public void theSizerFollowsTheVerticalWidgetsHoursColor() {
        final Context context = ApplicationProvider.getApplicationContext();
        final SharedPreferences prefs = DeskClockApplication.getDefaultSharedPreferences(context);
        // Digital widget: custom clock color. Vertical widget: default hours color.
        prefs.edit()
            .putBoolean(com.best.deskclock.settings.PreferencesKeys.KEY_DIGITAL_WIDGET_DEFAULT_CLOCK_COLOR, false)
            .putBoolean(com.best.deskclock.settings.PreferencesKeys.KEY_VERTICAL_WIDGET_DEFAULT_HOURS_COLOR, true)
            .commit();
        final VerticalAppWidgetProvider provider = new VerticalAppWidgetProvider();
        final View sizer = LayoutInflater.from(context).inflate(R.layout.appwidget_vertical_sizer, null);

        provider.configureSizerClock(sizer, prefs);

        assertEquals(View.VISIBLE, sizer.findViewById(provider.getClockHoursViewId()).getVisibility());
        assertEquals(View.GONE, sizer.findViewById(provider.getClockHoursCustomViewId()).getVisibility());
    }
}
