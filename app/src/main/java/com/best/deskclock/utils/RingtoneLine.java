// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.utils;

import static androidx.core.util.TypedValueCompat.dpToPx;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.content.res.AppCompatResources;

import com.best.deskclock.R;

/**
 * The ringtone line of the alarm screen, the expired timer screen and their previews: a note (or
 * a crossed-out bell for a silent ringtone) and the ringtone's name, both with an optional shadow.
 */
public final class RingtoneLine {

    private static final int ICON_SIZE_DP = 24;

    private RingtoneLine() {
    }

    /**
     * Shows the icon and the name in the given colour; with {@code shadow}, both get a shadow
     * shifted by {@code shadowOffset} pixels.
     */
    public static void show(@NonNull Context context, @NonNull ImageView iconView, @NonNull TextView titleView,
                            boolean silent, CharSequence title, int color, Typeface boldTypeface,
                            boolean shadow, int shadowOffset, int shadowColor) {
        final Drawable icon = silent
            ? AppCompatResources.getDrawable(context, R.drawable.ic_ringtone_silent)
            : AppCompatResources.getDrawable(context, R.drawable.ic_music_note);
        final int iconSize = (int) dpToPx(ICON_SIZE_DP, context.getResources().getDisplayMetrics());
        final float shadowRadius = shadowOffset * 0.5f;

        if (icon != null) {
            icon.setTint(color);
            if (shadow) {
                iconView.setImageBitmap(withShadow(icon, iconSize, shadowOffset, shadowRadius, shadowColor));
                titleView.setShadowLayer(shadowRadius, shadowOffset, shadowOffset, shadowColor);
            } else {
                iconView.setImageDrawable(icon);
            }
        }

        titleView.setText(title);
        titleView.setTypeface(boldTypeface);
        titleView.setTextColor(color);
        // Allow text scrolling (all other attributes are in the screen's layout file)
        titleView.setSelected(true);
    }

    /** Draws the icon on top of a blurred copy of its outline, shifted by {@code offset}. */
    private static Bitmap withShadow(Drawable icon, int size, int offset, float radius, int shadowColor) {
        // Convert the drawable to a bitmap
        final Bitmap iconBitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        final Canvas iconCanvas = new Canvas(iconBitmap);
        icon.setBounds(0, 0, size, size);
        icon.draw(iconCanvas);

        // Create the alpha mask for the shadow
        final Bitmap shadowBitmap = iconBitmap.extractAlpha();
        final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        shadowPaint.setColor(shadowColor);
        shadowPaint.setMaskFilter(new BlurMaskFilter(radius * 1.5f, BlurMaskFilter.Blur.NORMAL));

        // Create the final bitmap with space for the shadow
        final Bitmap finalBitmap = Bitmap.createBitmap(size + offset, size + offset, Bitmap.Config.ARGB_8888);
        final Canvas finalCanvas = new Canvas(finalBitmap);
        // Draw the blurred shadow with an offset, then the normal icon on top
        finalCanvas.drawBitmap(shadowBitmap, offset, offset, shadowPaint);
        finalCanvas.drawBitmap(iconBitmap, 0, 0, null);
        return finalBitmap;
    }
}
