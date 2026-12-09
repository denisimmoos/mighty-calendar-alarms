// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Intent;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

/**
 * Issue #63: the expired-timers screen leaves no screen-off receiver behind, also when it
 * finishes right away because no timer has expired.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ExpiredTimersReceiverTest {

    @Test
    public void noReceiverIsLeftAfterTheScreenClosesWithoutExpiredTimers() {
        final Application app = ApplicationProvider.getApplicationContext();
        final ActivityController<ExpiredTimersActivity> controller =
            Robolectric.buildActivity(ExpiredTimersActivity.class).create();
        controller.destroy();

        assertTrue(Shadows.shadowOf(app).getReceiversForIntent(new Intent(Intent.ACTION_SCREEN_OFF)).isEmpty());
    }
}
