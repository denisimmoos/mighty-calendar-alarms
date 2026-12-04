// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;

import com.best.deskclock.base.AppExecutors;

/** The profile settings screen reads its profile in the background (issue #19). */
public final class ProfileEditTestUtil {

    private ProfileEditTestUtil() {
    }

    /** Waits until the profile settings screen has read its profile and shown the form. */
    public static void awaitLoaded() {
        try {
            AppExecutors.getDiskIO().submit(() -> { }).get();
        } catch (Exception e) {
            throw new AssertionError(e);
        }
        shadowOf(Looper.getMainLooper()).idle();
    }
}
