// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.utils;

import static android.app.Activity.OVERRIDE_TRANSITION_CLOSE;
import static android.app.Activity.OVERRIDE_TRANSITION_OPEN;

import android.app.Activity;

import androidx.annotation.AnimRes;
import androidx.annotation.NonNull;

import com.best.deskclock.R;

/**
 * The animation when a screen opens or closes: it slides in from the right and out to the right,
 * or fades with Settings > Interface > fade transitions.
 */
public final class ScreenTransitions {

    private ScreenTransitions() {
    }

    /** A screen opens: call right after {@code startActivity}, or in its {@code onCreate}. */
    public static void open(@NonNull Activity activity, boolean fade) {
        apply(activity, true, fade ? R.anim.fade_in : R.anim.activity_slide_from_right,
            fade ? R.anim.fade_out : R.anim.activity_slide_to_left);
    }

    /** A screen closes: call right after {@code finish()}. */
    public static void close(@NonNull Activity activity, boolean fade) {
        apply(activity, false, fade ? R.anim.fade_in : R.anim.activity_slide_from_left,
            fade ? R.anim.fade_out : R.anim.activity_slide_to_right);
    }

    @SuppressWarnings("deprecation")
    private static void apply(Activity activity, boolean open, @AnimRes int enter, @AnimRes int exit) {
        if (SdkUtils.isAtLeastAndroid14()) {
            activity.overrideActivityTransition(open ? OVERRIDE_TRANSITION_OPEN : OVERRIDE_TRANSITION_CLOSE,
                enter, exit);
        } else {
            activity.overridePendingTransition(enter, exit);
        }
    }
}
