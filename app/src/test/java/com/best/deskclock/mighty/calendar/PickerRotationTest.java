// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.app.Application;

import androidx.fragment.app.FragmentManager;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.settings.MorningAgendaSettingsFragment;
import com.best.deskclock.settings.SettingsActivity;
import com.google.android.material.timepicker.MaterialTimePicker;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

/** Date and time pickers that are open during a rotation work on, or close with their sheet (#142). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rGB")
public class PickerRotationTest {

    private final Application mContext = ApplicationProvider.getApplicationContext();

    @Test
    public void theMorningAgendaTimeIsSetAfterARotation() {
        try (ActivityController<SettingsActivity> c = Robolectric.buildActivity(SettingsActivity.class).setup()) {
            final MorningAgendaSettingsFragment fragment = new MorningAgendaSettingsFragment();
            c.get().getSupportFragmentManager().beginTransaction()
                .replace(R.id.content_frame, fragment).commitNow();
            fragment.findPreference("key_morning_agenda_time").performClick();
            ShadowLooper.idleMainLooper();
            c.recreate();
            ShadowLooper.idleMainLooper();
            final MaterialTimePicker picker = (MaterialTimePicker) c.get().getSupportFragmentManager()
                .findFragmentByTag("morning_agenda_time");
            picker.setHour(4);
            picker.setMinute(35);
            picker.requireDialog().findViewById(com.google.android.material.R.id.material_timepicker_ok_button)
                .performClick();
            ShadowLooper.idleMainLooper();
            assertEquals(4 * 60 + 35, MorningAgenda.getMinutes(mContext));
        }
    }

    /** The "Off until" sheet does not come back after a rotation; its picker would set nothing. */
    @Test
    public void thePickersOfOffUntilCloseWithTheirSheet() {
        try (ActivityController<SettingsActivity> c = Robolectric.buildActivity(SettingsActivity.class).setup()) {
            final FragmentManager fragments = c.get().getSupportFragmentManager();
            final CalendarPauseSheet sheet = CalendarPauseSheet.showAgenda(c.get(), fragments, () -> { });
            sheet.getBinding().pausePickDate.performClick();
            sheet.getBinding().pausePickTime.performClick();
            ShadowLooper.idleMainLooper();
            assertNotNull(fragments.findFragmentByTag("calendar_pause_date"));
            assertNotNull(fragments.findFragmentByTag("calendar_pause_time"));
            c.recreate();
            ShadowLooper.idleMainLooper();
            assertNull(c.get().getSupportFragmentManager().findFragmentByTag("calendar_pause_date"));
            assertNull(c.get().getSupportFragmentManager().findFragmentByTag("calendar_pause_time"));
            sheet.getDialog().dismiss();
        }
    }
}
