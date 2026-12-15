// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.view.View;
import android.widget.ImageView;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileOutputStream;

/**
 * The background image of the alarm and timer screens: what it shows and when the caller has to
 * fall back to the plain background. (A file that is no image cannot be
 * tested here: Robolectric decodes any file.) The four screens had the same code before #95.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {30, 31, 35})
public class BackgroundImagesTest {

    @Rule
    public TemporaryFolder mTemp = new TemporaryFolder();

    private ImageView view() {
        final ImageView view = new ImageView(ApplicationProvider.getApplicationContext());
        view.setVisibility(View.GONE);
        return view;
    }

    @Test
    public void noPathChangesNothing() {
        final ImageView view = view();
        assertFalse(BackgroundImages.show(view, null, Color.RED, true, 5f));
        assertEquals(View.GONE, view.getVisibility());
        assertNull(view.getDrawable());
    }

    @Test
    public void missingFileFallsBack() {
        final ImageView view = view();
        assertFalse(BackgroundImages.show(view, new File(mTemp.getRoot(), "gone.png").getPath(), null, false, 0f));
        assertEquals(View.VISIBLE, view.getVisibility());
        assertNull(view.getDrawable());
    }

    @Test
    public void imageIsShownAndTinted() throws Exception {
        final File png = mTemp.newFile("bg.png");
        try (FileOutputStream out = new FileOutputStream(png)) {
            Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        final ImageView view = view();
        assertTrue(BackgroundImages.show(view, png.getPath(), Color.RED, true, 5f));
        assertEquals(View.VISIBLE, view.getVisibility());
        assertNotNull(view.getDrawable());
        assertNotNull(view.getColorFilter());

        final ImageView plain = view();
        assertTrue(BackgroundImages.show(plain, png.getPath(), null, false, 0f));
        assertNull(plain.getColorFilter());
    }
}
