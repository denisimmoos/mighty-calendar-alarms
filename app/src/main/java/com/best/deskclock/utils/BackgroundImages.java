// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.utils;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.view.View;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;

/**
 * Shows the picked background image of the alarm and timer screens (and their previews).
 */
public final class BackgroundImages {

    private BackgroundImages() {
    }

    /**
     * Shows the image at {@code path} in {@code view}. Without a path nothing changes. With a
     * path the view is made visible first; the image is tinted with {@code tint} when it is not
     * {@code null} and blurred on Android 12 and later when {@code blur} is set.
     *
     * @return {@code true} when the image is shown, {@code false} when there is no path or the
     * file is missing or not an image; the caller then shows its plain background
     */
    public static boolean show(@NonNull ImageView view, @Nullable String path, @Nullable Integer tint,
                               boolean blur, float blurIntensity) {
        if (path == null) {
            return false;
        }

        view.setVisibility(View.VISIBLE);
        final File imageFile = new File(path);
        if (!imageFile.exists()) {
            LogUtils.e("Image file not found: " + path);
            return false;
        }

        final Bitmap bitmap = BitmapFactory.decodeFile(imageFile.getAbsolutePath());
        if (bitmap == null) {
            LogUtils.e("Bitmap null for path: " + path);
            return false;
        }

        view.setImageBitmap(bitmap);
        if (tint != null) {
            view.setColorFilter(tint);
        }
        if (SdkUtils.isAtLeastAndroid12() && blur) {
            view.setRenderEffect(RenderEffect.createBlurEffect(blurIntensity, blurIntensity, Shader.TileMode.CLAMP));
        }
        return true;
    }
}
