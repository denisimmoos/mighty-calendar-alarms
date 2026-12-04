// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import android.content.Context;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.settings.PreferencesDefaultValues;
import com.google.android.material.button.MaterialButton;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Issue #4: on the 60-minute face the reset/edit button has its own background in the hub colour. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class TimerResetButtonTest {

    @Test
    public void resetButtonGetsTheHubColourOnlyOnTheDisk() {
        final Context context = new ContextThemeWrapper(ApplicationProvider.getApplicationContext(),
            R.style.Theme_DeskClock);
        final TimerItem item = (TimerItem) LayoutInflater.from(context).inflate(R.layout.timer_single_item, null);
        final MaterialButton button = item.findViewById(R.id.reset_or_edit_button);
        final int hub = TimerDiskView.hubColor(context);

        item.setTimerStyle(PreferencesDefaultValues.TIMER_STYLE_DISK);
        assertEquals(hub, button.getBackgroundTintList().getDefaultColor());

        item.setTimerStyle(PreferencesDefaultValues.TIMER_STYLE_DIGITAL);
        assertNotEquals(hub, button.getBackgroundTintList() == null ? 0
            : button.getBackgroundTintList().getDefaultColor());

        // The vibration row stays hidden without a timer.
        assertEquals(View.GONE, item.findViewById(R.id.timer_disk_vibration_row).getVisibility());
    }
}
