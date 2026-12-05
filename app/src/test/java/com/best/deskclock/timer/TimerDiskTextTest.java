// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.settings.PreferencesDefaultValues;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** #34: on the 60-minute face the time text, with seconds and hours, stays inside the hub. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "w320dp-h640dp-xxhdpi")
public class TimerDiskTextTest {

    @Test
    public void longTimesShrinkToFitTheHub() {
        final Context context = new ContextThemeWrapper(ApplicationProvider.getApplicationContext(),
            R.style.Theme_DeskClock);
        final TimerItem item = (TimerItem) LayoutInflater.from(context).inflate(R.layout.timer_single_item, null);
        final TextView text = item.findViewById(R.id.timer_time_text);
        final float defaultSize = text.getTextSize();
        item.setTimerStyle(PreferencesDefaultValues.TIMER_STYLE_DISK);

        final float narrow = text.getPaint().measureText("0:00") * 1.2f;
        assertEquals(defaultSize, item.fittingTextSize("4:37", narrow * 10), 0f);
        final float small = item.fittingTextSize("1:00:00", narrow);
        assertTrue(small < defaultSize);
        final android.text.TextPaint paint = new android.text.TextPaint(text.getPaint());
        paint.setTextSize(small);
        assertTrue(paint.measureText("1:00:00") <= narrow + 0.5f);
        // Digits all count as the widest, so the size doesn't jump from second to second.
        assertEquals(item.fittingTextSize("1:11:11", narrow), item.fittingTextSize("1:00:00", narrow), 0f);

        // Laid out, the shown text fits inside the hub.
        item.measure(View.MeasureSpec.makeMeasureSpec(960, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1400, View.MeasureSpec.AT_MOST));
        item.layout(0, 0, 960, item.getMeasuredHeight());
        text.setText("1:00:00");
        final TimerDiskView disk = item.findViewById(R.id.timer_disk);
        final float hub = disk.getHubDiameter();
        if (hub > 0) {
            final float size = item.fittingTextSize("1:00:00", hub * 0.86f);
            paint.setTextSize(size);
            assertTrue(paint.measureText("1:00:00") <= hub);
        }
    }
}
