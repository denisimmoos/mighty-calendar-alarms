// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.Timer;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Pins what the normal and the compact timer row share: the state dot and its colours, the end
 * time line, the fonts and the inverted buttons. Written before this code moved into one base
 * class (#95).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class TimerItemsTest {

    private Timer mTimer;

    @After
    public void tearDown() {
        if (mTimer != null) {
            DataModel.getDataModel().removeTimer(DataModel.getDataModel().getTimer(mTimer.getId()));
        }
    }

    @Test
    public void normalRow() {
        check(R.layout.timer_item);
    }

    @Test
    public void compactRow() {
        check(R.layout.timer_item_compact);
    }

    private void check(int layout) {
        final Context context = new ContextThemeWrapper(ApplicationProvider.getApplicationContext(),
            R.style.Theme_DeskClock);
        final View item = LayoutInflater.from(context).inflate(layout, null);
        final TextView endTime = item.findViewById(R.id.timer_end_time);
        final TextView addButton = item.findViewById(R.id.timer_add_time_button);
        final View dot = item.findViewById(R.id.timer_indicator_state);
        final View controls = item.findViewById(R.id.timer_controls_container);

        mTimer = DataModel.getDataModel().addTimer(25 * 60_000L, "Tea", "60", false);
        DataModel.getDataModel().startTimer(mTimer);
        final Timer running = DataModel.getDataModel().getTimer(mTimer.getId());

        final Typeface bold = Typeface.create(Typeface.SERIF, Typeface.BOLD);
        if (item instanceof TimerItem t) {
            t.setGeneralFonts(Typeface.SANS_SERIF, bold);
            t.setTimerEndTimeFormatPattern("HH:mm");
            t.displayTimerEndTime(true);
            t.setIndicatorStateDisplay(true);
            t.setIndicatorColors(Color.YELLOW, Color.GREEN, Color.RED, Color.BLUE);
            t.setButtonPosition(true);
            t.bindTimer(running, false);
        } else {
            final TimerItemCompact t = (TimerItemCompact) item;
            t.setGeneralFonts(Typeface.SANS_SERIF, bold);
            t.setTimerEndTimeFormatPattern("HH:mm");
            t.displayTimerEndTime(true);
            t.setIndicatorStateDisplay(true);
            t.setIndicatorColors(Color.YELLOW, Color.GREEN, Color.RED, Color.BLUE);
            t.setButtonPosition(true);
            t.bindTimer(running, false);
        }

        assertEquals(bold, addButton.getTypeface());
        assertEquals(View.VISIBLE, dot.getVisibility());
        assertEquals(Color.GREEN, ((GradientDrawable) dot.getBackground()).getColor().getDefaultColor());
        assertEquals(View.VISIBLE, endTime.getVisibility());
        assertTrue(endTime.getText().toString().contains(":"));
        assertEquals(View.LAYOUT_DIRECTION_RTL, controls.getLayoutDirection());

        DataModel.getDataModel().pauseTimer(running);
        final Timer paused = DataModel.getDataModel().getTimer(mTimer.getId());
        if (item instanceof TimerItem t) {
            t.bindTimer(paused, false);
        } else {
            ((TimerItemCompact) item).bindTimer(paused, false);
        }
        assertEquals(Color.YELLOW, ((GradientDrawable) dot.getBackground()).getColor().getDefaultColor());
        assertEquals(View.INVISIBLE, endTime.getVisibility());
    }
}
