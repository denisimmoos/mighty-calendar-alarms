// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.widgets;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.view.View;
import android.widget.FrameLayout;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.mighty.mute.GlobalMuteController;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Calendar;

/** Images of the Quiet time widget in its states. Runs only with -DscreenshotDir=... */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 35, qualifiers = "en-rUS-w411dp-h891dp-night-xxhdpi")
public class QuietTimeWidgetScreenshotTest {

    private final Context context = ApplicationProvider.getApplicationContext();

    private void shot(String name) throws Exception {
        final String dir = System.getProperty("screenshotDir");
        Assume.assumeTrue(dir != null);
        final float d = context.getResources().getDisplayMetrics().density;
        final int w = (int) (300 * d);
        final int h = (int) (130 * d);
        final View widget = QuietTimeAppWidgetProvider.build(context, System.currentTimeMillis()).apply(context, null);
        final FrameLayout frame = new FrameLayout(context);
        frame.setBackgroundColor(Color.rgb(20, 23, 31));
        final int pad = (int) (12 * d);
        frame.setPadding(pad, pad, pad, pad);
        frame.addView(widget, new FrameLayout.LayoutParams(w, h));
        frame.measure(View.MeasureSpec.makeMeasureSpec(w + 2 * pad, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h + 2 * pad, View.MeasureSpec.EXACTLY));
        frame.layout(0, 0, w + 2 * pad, h + 2 * pad);
        final Bitmap bmp = Bitmap.createBitmap(w + 2 * pad, h + 2 * pad, Bitmap.Config.ARGB_8888);
        frame.draw(new Canvas(bmp));
        try (FileOutputStream out = new FileOutputStream(new File(dir, name))) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    private static long at(int dayOffset, int hour) {
        final Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_YEAR, dayOffset);
        c.set(Calendar.HOUR_OF_DAY, hour);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        return c.getTimeInMillis();
    }

    @Test
    public void bothOff() throws Exception {
        shot("quiet-time-widget-1-off.png");
    }

    @Test
    public void mutedUntilMorning() throws Exception {
        GlobalMuteController.enableUntil(context, at(1, 7), GlobalMuteController.Mode.VIBRATE);
        shot("quiet-time-widget-2-muted.png");
    }

    @Test
    public void alarmsOffForDays() throws Exception {
        GlobalMuteController.offUntil(context, at(3, 0));
        shot("quiet-time-widget-3-alarms-off.png");
    }
}
