// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.Timer;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * Pins how the normal and the compact timer row show a timer: the label and its font, the text of
 * the "add time" button, which buttons show in each state, and the colour of the time while it is
 * pressed. Written before this code moved into the shared base class (#95).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class TimerRowBindTest {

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
        final BaseTimerItem item = (BaseTimerItem) LayoutInflater.from(context).inflate(layout, null);
        final TextView label = item.findViewById(R.id.timer_label);
        final TextView addButton = item.findViewById(R.id.timer_add_time_button);
        final TextView time = item.findViewById(R.id.timer_time_text);
        final MaterialButton resetOrEdit = item.findViewById(R.id.reset_or_edit_button);
        final MaterialButton playPause = item.findViewById(R.id.play_pause_button);
        final Typeface regular = Typeface.SANS_SERIF;
        final Typeface bold = Typeface.create(Typeface.SERIF, Typeface.BOLD);
        item.setGeneralFonts(regular, bold);

        mTimer = DataModel.getDataModel().addTimer(25 * 60_000L, "Tea", "90", false);
        bind(item, current());
        assertEquals("Tea", label.getText().toString());
        assertSame(bold, label.getTypeface());
        assertEquals(context.getString(R.string.timer_add_custom_time, "1:30"), addButton.getText().toString());
        assertEquals(context.getString(R.string.timer_add_custom_time_with_seconds_description, "1", "30"),
            addButton.getContentDescription().toString());
        assertEquals(View.VISIBLE, resetOrEdit.getVisibility());
        assertNotNull(resetOrEdit.getIcon());
        assertNotNull(playPause.getIcon());
        final Object resetIcon = resetOrEdit.getIcon();
        final Object playIcon = playPause.getIcon();

        DataModel.getDataModel().startTimer(current());
        bind(item, current());
        assertEquals(View.VISIBLE, resetOrEdit.getVisibility());
        assertNotSame("running shows another reset/edit icon than a new timer", resetIcon, resetOrEdit.getIcon());
        assertNotSame("running shows pause instead of play", playIcon, playPause.getIcon());

        DataModel.getDataModel().pauseTimer(current());
        bind(item, current());
        assertEquals(View.VISIBLE, resetOrEdit.getVisibility());

        DataModel.getDataModel().expireTimer(null, current());
        bind(item, current());
        assertEquals(View.INVISIBLE, resetOrEdit.getVisibility());

        // No label, and a whole number of minutes for the button.
        DataModel.getDataModel().resetOrDeleteTimer(current(), R.string.label_deskclock);
        final Timer reset = current();
        assertNotNull("the timer stays after a reset", reset);
        DataModel.getDataModel().setTimerLabel(reset, "");
        DataModel.getDataModel().setTimerButtonTime(current(), "120");
        bind(item, current());
        assertEquals("", label.getText().toString());
        assertSame(regular, label.getTypeface());
        assertEquals(context.getString(R.string.timer_add_custom_time, "2:00"), addButton.getText().toString());
        assertEquals(context.getString(R.string.timer_add_custom_time_description, "2"),
            addButton.getContentDescription().toString());
        assertEquals(View.VISIBLE, resetOrEdit.getVisibility());

        final int accent = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, Color.BLACK);
        assertEquals(accent, time.getTextColors().getColorForState(
            new int[]{android.R.attr.state_activated}, Color.TRANSPARENT));
    }

    private Timer current() {
        return DataModel.getDataModel().getTimer(mTimer.getId());
    }

    private static void bind(BaseTimerItem item, Timer timer) {
        if (item instanceof TimerItem t) {
            t.bindTimer(timer, false);
        } else {
            ((TimerItemCompact) item).bindTimer(timer, false);
        }
    }
}
