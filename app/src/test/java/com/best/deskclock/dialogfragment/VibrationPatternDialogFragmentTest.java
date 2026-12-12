// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.dialogfragment;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.DialogInterface;
import android.os.Vibrator;
import android.view.View;
import android.widget.Button;
import android.widget.RadioButton;

import androidx.appcompat.app.AlertDialog;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.mighty.calendar.CalendarProfileEditActivity;
import com.best.deskclock.mighty.calendar.ProfileEditTestUtil;
import com.best.deskclock.provider.CalendarProfile;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

/** The one vibration pattern picker of Settings > Alarms and the profile editor. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en")
public class VibrationPatternDialogFragmentTest {

    @Test
    public void patternNamesFollowTheSettingsList() {
        final Application app = ApplicationProvider.getApplicationContext();
        assertEquals("Heartbeat", VibrationPatternDialogFragment.patternName(app, "heartbeat"));
        assertEquals("Tick-Tock", VibrationPatternDialogFragment.patternName(app, "tick_tock"));
        // Unknown keys ring with the default pattern, so they show as "Default".
        assertEquals("Default", VibrationPatternDialogFragment.patternName(app, "gone"));
        assertEquals("Default", VibrationPatternDialogFragment.patternName(app, null));
        DeskClockApplication.getDefaultSharedPreferences(app).edit()
            .putString("key_vibration_pattern", "soft").commit();
        assertEquals("As in Settings (Soft)", VibrationPatternDialogFragment.appPatternName(app));
    }

    @Test
    public void profilePickerVibratesAtOnceAndKeepsThePickOnOk() {
        final Application app = ApplicationProvider.getApplicationContext();
        DeskClockApplication.getDefaultSharedPreferences(app).edit()
            .putString("key_vibration_pattern", "strong").commit();
        final CalendarProfileEditActivity activity = Robolectric.buildActivity(CalendarProfileEditActivity.class,
            CalendarProfileEditActivity.createIntent(app, CalendarProfile.INVALID_ID)).setup().get();
        ProfileEditTestUtil.awaitLoaded();
        final Button button = activity.findViewById(R.id.vibration_pattern_button);
        assertEquals("Vibration pattern: As in Settings (Strong)", button.getText().toString());

        button.performClick();
        ShadowLooper.idleMainLooper();
        final AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        final RadioButton appPattern = dialog.findViewById(R.id.vibration_pattern_app_button);
        assertEquals(View.VISIBLE, appPattern.getVisibility());
        assertTrue(appPattern.isChecked());
        final Vibrator vibrator = app.getSystemService(Vibrator.class);
        assertFalse(Shadows.shadowOf(vibrator).isVibrating());

        dialog.findViewById(R.id.vibration_pattern_heartbeat_button).performClick();
        assertTrue(Shadows.shadowOf(vibrator).isVibrating());

        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertEquals("Vibration pattern: Heartbeat", button.getText().toString());
    }

    @Test
    public void settingsPickerHasNoAppEntryAndVibratesAtOnce() {
        final Application app = ApplicationProvider.getApplicationContext();
        final CalendarProfileEditActivity activity = Robolectric.buildActivity(CalendarProfileEditActivity.class,
            CalendarProfileEditActivity.createIntent(app, CalendarProfile.INVALID_ID)).setup().get();
        ProfileEditTestUtil.awaitLoaded();
        VibrationPatternDialogFragment.show(activity.getSupportFragmentManager(),
            VibrationPatternDialogFragment.newInstance("key_vibration_pattern", "soft"));
        ShadowLooper.idleMainLooper();
        final AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        assertEquals(View.GONE, dialog.findViewById(R.id.vibration_pattern_app_button).getVisibility());
        assertTrue(((RadioButton) dialog.findViewById(R.id.vibration_pattern_soft_button)).isChecked());
        dialog.findViewById(R.id.vibration_pattern_tick_tock_button).performClick();
        assertTrue(Shadows.shadowOf(app.getSystemService(Vibrator.class)).isVibrating());
    }
}
