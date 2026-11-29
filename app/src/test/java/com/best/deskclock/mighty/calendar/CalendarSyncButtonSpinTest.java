// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.View;

import com.best.deskclock.DeskClock;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.concurrent.TimeUnit;

/** The sync button turns on a tap, also with the phone's animations switched off. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class CalendarSyncButtonSpinTest {

    @Test
    public void tapTurnsTheIconAndStopsItUpright() throws Exception {
        final android.content.Context ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext();
        com.best.deskclock.DeskClockApplication.getDefaultSharedPreferences(ctx).edit()
            .putBoolean(com.best.deskclock.settings.PreferencesKeys.KEY_IS_FIRST_LAUNCH, false)
            .putBoolean(com.best.deskclock.settings.PreferencesKeys.KEY_ESSENTIAL_PERMISSIONS_GRANTED, true)
            .putInt("selected_tab", com.best.deskclock.uidata.UiDataModel.Tab.CALENDAR_ALARM.ordinal())
            .commit();
        // Animations off, as with battery saver or "Remove animations".
        android.animation.ValueAnimator.class.getMethod("setDurationScale", float.class).invoke(null, 0f);
        try {
            final DeskClock activity = Robolectric.buildActivity(DeskClock.class).setup().get();
            ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS);
            final View button = activity.findViewById(com.best.deskclock.R.id.calendar_sync_button);
            assertTrue(button.isEnabled());
            assertEquals(0f, button.getRotation(), 0f);

            button.performClick();
            assertFalse("not tappable while it turns", button.isEnabled());
            final ShadowLooper looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper());
            for (int i = 0; i < 500 && !button.isEnabled(); i++) {
                Thread.sleep(1);
                looper.idleFor(16, TimeUnit.MILLISECONDS);
            }
            for (int i = 0; i < 500 && button.getRotation() != 0f; i++) {
                looper.idleFor(16, TimeUnit.MILLISECONDS);
            }
            assertTrue(button.isEnabled());
            assertEquals(0f, button.getRotation(), 0f);
        } finally {
            android.animation.ValueAnimator.class.getMethod("setDurationScale", float.class).invoke(null, 1f);
        }
    }
}
