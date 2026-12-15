// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.dialogfragment;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.os.Bundle;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.FragmentActivity;

import com.best.deskclock.R;
import com.best.deskclock.settings.PreferencesDefaultValues;
import com.best.deskclock.settings.SettingsActivity;
import com.google.android.material.textfield.TextInputLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.concurrent.TimeUnit;

/**
 * Pins the minutes and seconds fields of the auto silence, volume crescendo and "add time" dialogs:
 * 60 minutes locks the seconds at 0, too many seconds turn OK off, OK and the keyboard's Done key
 * return minutes * 60 + seconds, and the "Never" / "Off" choices empty the fields. Also pins that
 * the first field has the focus in all five duration dialogs. Written before the shared field code
 * moved into one place (#95).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class MinutesSecondsDialogsTest {

    private enum Kind {
        AUTO_SILENCE(R.id.text_input_layout_minutes, R.id.text_input_layout_seconds,
            AutoSilenceDurationDialogFragment.REQUEST_KEY, AutoSilenceDurationDialogFragment.AUTO_SILENCE_DURATION_VALUE),
        CRESCENDO(R.id.text_input_layout_minutes, R.id.text_input_layout_seconds,
            VolumeCrescendoDurationDialogFragment.REQUEST_KEY,
            VolumeCrescendoDurationDialogFragment.VOLUME_CRESCENDO_DURATION_VALUE),
        ADD_TIME(R.id.dialog_input_layout_minutes, R.id.dialog_input_layout_seconds,
            TimerAddTimeButtonDialogFragment.REQUEST_KEY, TimerAddTimeButtonDialogFragment.ADD_TIME_BUTTON_VALUE);

        final int minutesLayout;
        final int secondsLayout;
        final String requestKey;
        final String valueKey;

        Kind(int minutesLayout, int secondsLayout, String requestKey, String valueKey) {
            this.minutesLayout = minutesLayout;
            this.secondsLayout = secondsLayout;
            this.requestKey = requestKey;
            this.valueKey = valueKey;
        }

        DialogFragment create() {
            switch (this) {
                case AUTO_SILENCE:
                    return AutoSilenceDurationDialogFragment.newInstance("key_auto_silence_duration", 600);
                case CRESCENDO:
                    return VolumeCrescendoDurationDialogFragment.newInstance("key_volume_crescendo_duration", 10);
                default:
                    return TimerAddTimeButtonDialogFragment.newInstance("key_default_time_to_add_to_timer", 60);
            }
        }
    }

    /** One shown dialog with its fields and the last result it sent. */
    private static final class Shown implements AutoCloseable {
        final ActivityController<SettingsActivity> controller;
        final FragmentActivity activity;
        final DialogFragment fragment;
        final AlertDialog dialog;
        final EditText minutes;
        final EditText seconds;
        final TextInputLayout minutesLayout;
        final TextInputLayout secondsLayout;
        final Button ok;
        Bundle result;

        Shown(Kind kind) {
            controller = Robolectric.buildActivity(SettingsActivity.class).setup();
            activity = controller.get();
            fragment = kind.create();
            activity.getSupportFragmentManager().setFragmentResultListener(kind.requestKey, activity,
                (key, bundle) -> result = bundle);
            fragment.show(activity.getSupportFragmentManager(), "duration");
            ShadowLooper.idleMainLooper();
            dialog = (AlertDialog) fragment.requireDialog();
            minutes = dialog.findViewById(R.id.edit_minutes);
            seconds = dialog.findViewById(R.id.edit_seconds);
            minutesLayout = dialog.findViewById(kind.minutesLayout);
            secondsLayout = dialog.findViewById(kind.secondsLayout);
            ok = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            assertNotNull(minutes);
            assertNotNull(seconds);
            assertNotNull(minutesLayout);
            assertNotNull(secondsLayout);
        }

        void type(EditText field, String text) {
            field.setText(text);
            ShadowLooper.idleMainLooper();
        }

        @Override
        public void close() {
            controller.close();
        }
    }

    @Test
    public void sixtyMinutesLocksTheSecondsAtZero() {
        for (Kind kind : Kind.values()) {
            try (Shown s = new Shown(kind)) {
                s.type(s.minutes, "5");
                s.type(s.seconds, "30");
                s.type(s.minutes, "60");
                assertFalse(kind + " seconds locked", s.secondsLayout.isEnabled());
                assertEquals(kind + " seconds reset", "0", s.seconds.getText().toString());
                assertEquals(kind + " Done on minutes", EditorInfo.IME_ACTION_DONE,
                    s.minutes.getImeOptions() & EditorInfo.IME_MASK_ACTION);
                assertTrue(kind + " OK", s.ok.isEnabled());

                s.type(s.minutes, "5");
                assertTrue(kind + " seconds unlocked", s.secondsLayout.isEnabled());
                assertEquals(kind + " Next on minutes", EditorInfo.IME_ACTION_NEXT,
                    s.minutes.getImeOptions() & EditorInfo.IME_MASK_ACTION);
            }
        }
    }

    @Test
    public void tooManySecondsTurnOkOffAndLockTheMinutes() {
        for (Kind kind : Kind.values()) {
            try (Shown s = new Shown(kind)) {
                s.type(s.minutes, "5");
                s.type(s.seconds, "60");
                final int error = ContextCompat.getColor(s.activity, R.color.md_theme_error);
                assertFalse(kind + " OK off", s.ok.isEnabled());
                assertEquals(kind + " seconds red", error, s.secondsLayout.getBoxStrokeColor());
                assertFalse(kind + " minutes locked", s.minutesLayout.isEnabled());
                assertTrue(kind + " seconds editable", s.secondsLayout.isEnabled());

                s.type(s.seconds, "59");
                assertTrue(kind + " OK on", s.ok.isEnabled());
                assertTrue(kind + " minutes editable", s.minutesLayout.isEnabled());
            }
        }
    }

    @Test
    public void okReturnsMinutesAndSecondsInSeconds() {
        for (Kind kind : Kind.values()) {
            try (Shown s = new Shown(kind)) {
                s.type(s.minutes, "2");
                s.type(s.seconds, "30");
                s.ok.performClick();
                ShadowLooper.idleMainLooper();
                assertNotNull(kind + " result", s.result);
                assertEquals(kind.toString(), 150, s.result.getInt(kind.valueKey));
            }
        }
    }

    @Test
    public void doneKeyOnTheSecondsReturnsTheValueAndCloses() {
        for (Kind kind : Kind.values()) {
            try (Shown s = new Shown(kind)) {
                s.type(s.minutes, "1");
                s.type(s.seconds, "5");
                s.seconds.onEditorAction(EditorInfo.IME_ACTION_DONE);
                ShadowLooper.idleMainLooper();
                assertNotNull(kind + " result", s.result);
                assertEquals(kind.toString(), 65, s.result.getInt(kind.valueKey));
                assertFalse(kind + " closed", s.fragment.isAdded());
            }
        }
    }

    @Test
    public void neverAndOffEmptyAndLockTheFields() {
        checkSwitchOff(Kind.AUTO_SILENCE, R.id.auto_silence_never_checkbox, PreferencesDefaultValues.TIMEOUT_NEVER);
        checkSwitchOff(Kind.CRESCENDO, R.id.crescendo_off_button,
            PreferencesDefaultValues.DEFAULT_VOLUME_CRESCENDO_DURATION);
    }

    private void checkSwitchOff(Kind kind, int switchId, int expected) {
        try (Shown s = new Shown(kind)) {
            final CompoundButton off = s.dialog.findViewById(switchId);
            assertNotNull(off);
            off.setChecked(true);
            ShadowLooper.idleMainLooper();
            assertFalse(kind + " minutes locked", s.minutesLayout.isEnabled());
            assertFalse(kind + " seconds locked", s.secondsLayout.isEnabled());
            assertEquals(kind + " minutes empty", "", s.minutes.getText().toString());
            assertEquals(kind + " seconds empty", "", s.seconds.getText().toString());
            assertTrue(kind + " OK", s.ok.isEnabled());

            off.setChecked(false);
            ShadowLooper.idleMainLooper();
            assertTrue(kind + " minutes editable", s.minutesLayout.isEnabled());

            off.setChecked(true);
            ShadowLooper.idleMainLooper();
            s.ok.performClick();
            ShadowLooper.idleMainLooper();
            assertNotNull(kind + " result", s.result);
            assertEquals(kind.toString(), expected, s.result.getInt(kind.valueKey));
        }
    }

    @Test
    public void firstFieldHasTheFocus() {
        for (Kind kind : Kind.values()) {
            try (Shown s = new Shown(kind)) {
                ShadowLooper.idleMainLooper(300, TimeUnit.MILLISECONDS);
                assertTrue(kind + " minutes focused", s.minutes.hasFocus());
            }
        }
        try (ActivityController<SettingsActivity> c = Robolectric.buildActivity(SettingsActivity.class).setup()) {
            final DialogFragment f = AlarmNotificationReminderDialogFragment.newInstance(
                "key_alarm_notification_reminder_time", 30);
            f.show(c.get().getSupportFragmentManager(), "reminder");
            ShadowLooper.idleMainLooper(300, TimeUnit.MILLISECONDS);
            final EditText hours = f.requireDialog().findViewById(R.id.edit_hours);
            assertTrue("reminder hours focused", hours.hasFocus());
        }
    }
}
