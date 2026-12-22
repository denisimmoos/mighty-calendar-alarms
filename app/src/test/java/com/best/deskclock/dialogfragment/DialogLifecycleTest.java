// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.dialogfragment;

import static org.junit.Assert.assertEquals;

import android.os.Bundle;
import android.widget.EditText;

import androidx.fragment.app.DialogFragment;

import com.best.deskclock.R;
import com.best.deskclock.settings.SettingsActivity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.time.Duration;

/**
 * Issue #143: a dialog closed at once must not crash, and one that is turned keeps what was typed.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class DialogLifecycleTest {

    /** The keyboard opens 200 ms after the dialog, which may be gone by then. */
    @Test
    public void closingTheLabelDialogAtOnceDoesNotCrash() {
        try (ActivityController<SettingsActivity> c = Robolectric.buildActivity(SettingsActivity.class).setup()) {
            final DialogFragment dialog = new LabelDialogFragment();
            dialog.setArguments(new Bundle());
            dialog.show(c.get().getSupportFragmentManager(), "label");
            ShadowLooper.idleMainLooper(50, java.util.concurrent.TimeUnit.MILLISECONDS);
            dialog.dismiss();
            c.get().getSupportFragmentManager().executePendingTransactions();
            ShadowLooper.shadowMainLooper().idleFor(Duration.ofSeconds(1));
        }
    }

    @Test
    public void theTimerDurationKeepsTypedValues() {
        final Bundle args = new Bundle();
        args.putInt("arg_edit_hours", 0);
        args.putInt("arg_edit_minutes", 10);
        args.putInt("arg_edit_seconds", 0);
        checkRestored(new TimerSetNewDurationDialogFragment(), args, "7");
    }

    @Test
    public void theAddTimeButtonKeepsTypedValues() {
        final Bundle args = new Bundle();
        args.putInt("arg_edit_minutes", 1);
        args.putInt("arg_edit_seconds", 0);
        checkRestored(new TimerAddTimeButtonDialogFragment(), args, "7");
    }

    private void checkRestored(DialogFragment dialog, Bundle args, String typed) {
        try (ActivityController<SettingsActivity> c = Robolectric.buildActivity(SettingsActivity.class).setup()) {
            dialog.setArguments(args);
            dialog.show(c.get().getSupportFragmentManager(), "duration");
            ShadowLooper.idleMainLooper();
            ((EditText) dialog.requireDialog().findViewById(R.id.edit_minutes)).setText(typed);

            c.recreate();
            ShadowLooper.idleMainLooper();
            final DialogFragment turned =
                (DialogFragment) c.get().getSupportFragmentManager().findFragmentByTag("duration");
            final EditText restored = turned.requireDialog().findViewById(R.id.edit_minutes);
            assertEquals(typed, restored.getText().toString());
        }
    }
}
