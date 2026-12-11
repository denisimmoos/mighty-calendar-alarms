// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.utils;

import android.os.Handler;
import android.os.Looper;
import android.view.View;

import androidx.core.view.ViewCompat;

/**
 * Screen reader messages without {@code View.announceForAccessibility}, which Android 16
 * deprecates (#54): the view becomes a polite live region for a moment and its state description
 * says the text, so TalkBack reads it after what it is saying now.
 */
public final class AccessibilityUtils {

    /** How long the message stays on the view; after that the view reads as before. */
    private static final long MESSAGE_MS = 4_000L;

    private AccessibilityUtils() {
    }

    /** Lets a screen reader say {@code text} for {@code view}. Does nothing without a screen reader. */
    public static void say(View view, CharSequence text) {
        view.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        ViewCompat.setStateDescription(view, text);
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            // Live region off first, so taking the message away says nothing.
            view.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);
            ViewCompat.setStateDescription(view, null);
        }, MESSAGE_MS);
    }
}
