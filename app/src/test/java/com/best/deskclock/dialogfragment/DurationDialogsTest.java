// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.dialogfragment;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Color;
import android.widget.Button;
import android.widget.EditText;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentActivity;

import com.best.deskclock.R;
import com.best.deskclock.settings.SettingsActivity;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.textfield.TextInputLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

/**
 * Pins how the duration dialogs react to typing: a value out of range colours its field red and
 * turns OK off; a value in range colours it back and turns OK on. Written before their shared
 * field colouring moved into one place (#95).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class DurationDialogsTest {

    @Test
    public void autoSilence() {
        check(AutoSilenceDurationDialogFragment.newInstance("key_auto_silence_duration", 600),
            R.id.edit_minutes, R.id.text_input_layout_minutes, "61", "5");
    }

    @Test
    public void crescendo() {
        check(VolumeCrescendoDurationDialogFragment.newInstance("key_volume_crescendo_duration", 10),
            R.id.edit_minutes, R.id.text_input_layout_minutes, "61", "5");
    }

    @Test
    public void timerAddTime() {
        check(TimerAddTimeButtonDialogFragment.newInstance("key_default_time_to_add_to_timer", 60),
            R.id.edit_minutes, R.id.dialog_input_layout_minutes, "61", "5");
    }

    @Test
    public void notificationReminder() {
        check(AlarmNotificationReminderDialogFragment.newInstance("key_alarm_notification_reminder_time", 30),
            R.id.edit_hours, R.id.text_input_layout_hours, "25", "2");
    }

    private void check(DialogFragment dialog, int editId, int layoutId, String bad, String good) {
        try (ActivityController<SettingsActivity> c = Robolectric.buildActivity(SettingsActivity.class).setup()) {
            final FragmentActivity activity = c.get();
            dialog.show(activity.getSupportFragmentManager(), "duration");
            ShadowLooper.idleMainLooper();

            final AlertDialog shown = (AlertDialog) dialog.requireDialog();
            final EditText edit = shown.findViewById(editId);
            final TextInputLayout layout = shown.findViewById(layoutId);
            final Button ok = shown.getButton(AlertDialog.BUTTON_POSITIVE);
            assertNotNull(edit);
            assertNotNull(layout);

            final int error = ContextCompat.getColor(activity, R.color.md_theme_error);
            final int primary = MaterialColors.getColor(shown.getContext(), androidx.appcompat.R.attr.colorPrimary,
                Color.BLACK);

            edit.setText(bad);
            ShadowLooper.idleMainLooper();
            assertFalse("OK must be off for " + bad, ok.isEnabled());
            assertEquals(error, layout.getBoxStrokeColor());
            assertEquals(error, layout.getHintTextColor().getDefaultColor());

            edit.setText(good);
            ShadowLooper.idleMainLooper();
            assertTrue("OK must be on for " + good, ok.isEnabled());
            assertEquals(primary, layout.getBoxStrokeColor());
            assertEquals(primary, layout.getHintTextColor().getDefaultColor());
        }
    }
}
