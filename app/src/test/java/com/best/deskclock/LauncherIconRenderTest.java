// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/** The launcher icon draws a full picture, not an empty or tiny one. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LauncherIconRenderTest {
    @Test
    public void launcherIconFillsItsSquare() {
        final Drawable icon = ApplicationProvider.getApplicationContext().getDrawable(R.mipmap.ic_launcher);
        final Bitmap bitmap = Bitmap.createBitmap(324, 324, Bitmap.Config.ARGB_8888);
        icon.setBounds(0, 0, 324, 324);
        icon.draw(new Canvas(bitmap));
        int opaque = 0;
        for (int y = 0; y < bitmap.getHeight(); y += 4) {
            for (int x = 0; x < bitmap.getWidth(); x += 4) {
                if (android.graphics.Color.alpha(bitmap.getPixel(x, y)) > 200) {
                    opaque++;
                }
            }
        }
        final int samples = (bitmap.getWidth() / 4) * (bitmap.getHeight() / 4);
        org.junit.Assert.assertTrue("icon covers only " + opaque + " of " + samples, opaque > samples * 9 / 10);
    }
}
