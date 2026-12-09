// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;

import android.content.Context;
import android.graphics.Typeface;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Map;

/**
 * Issue #66: the TextViews found for a typeface are kept on the view itself, not in a static map
 * that held every view and its activity for the whole process.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ThemeUtilsTextViewCacheTest {

    @Test
    public void theTextViewsAreKeptOnTheViewAndTheTypefaceIsApplied() {
        final Context context = ApplicationProvider.getApplicationContext();
        final LinearLayout root = new LinearLayout(context);
        final TextView a = new TextView(context);
        final TextView b = new TextView(context);
        root.addView(a);
        root.addView(b);

        ThemeUtils.applyTypeface(root, Typeface.MONOSPACE);

        final Object tag = root.getTag(R.id.theme_text_views);
        assertNotNull(tag);
        assertEquals(2, ((List<?>) tag).size());
        assertEquals(Typeface.MONOSPACE, b.getTypeface());
    }

    @Test
    public void noStaticMapHoldsViews() {
        for (Field field : ThemeUtils.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && Map.class.isAssignableFrom(field.getType())) {
                assertFalse(field.getName() + " holds views",
                    field.getGenericType().getTypeName().contains(View.class.getName()));
            }
        }
    }
}
