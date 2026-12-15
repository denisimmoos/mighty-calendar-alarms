// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import static com.best.deskclock.settings.PreferencesKeys.KEY_CLOCK_STYLE;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotEquals;

import android.view.View;
import android.view.ViewGroup;
import android.widget.RadioButton;

import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.preference.ListPreference;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.List;

/**
 * The list dialogs of the settings screens: a tap on a row saves it, also after the screen was
 * rebuilt while the dialog was open (rotation), when the dialog has to find its row again.
 */
@RunWith(RobolectricTestRunner.class)
public class ListPreferenceDialogsTest {

    private ActivityController<SettingsActivity> mController;

    @After
    public void tearDown() {
        if (mController != null) {
            mController.pause().stop().destroy();
        }
    }

    private static void settle() throws Exception {
        for (int i = 0; i < 3; i++) {
            AppExecutors.getDiskIO().submit(() -> { }).get();
            ShadowLooper.idleMainLooper();
        }
    }

    private ClockSettingsFragment openClockSettings() throws Exception {
        mController = Robolectric.buildActivity(SettingsActivity.class).setup();
        settle();
        final ClockSettingsFragment fragment = new ClockSettingsFragment();
        mController.get().getSupportFragmentManager().beginTransaction()
            .replace(R.id.content_frame, fragment).commitNow();
        settle();
        return fragment;
    }

    private static List<RadioButton> options(CustomListPreferenceDialogFragment dialog) {
        final List<RadioButton> out = new ArrayList<>();
        collect(dialog.requireDialog().getWindow().getDecorView(), out);
        return out;
    }

    private static void collect(View view, List<RadioButton> out) {
        if (view instanceof RadioButton button) {
            out.add(button);
        } else if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                collect(group.getChildAt(i), out);
            }
        }
    }

    private static CustomListPreferenceDialogFragment openDialog(FragmentManager fm) {
        for (Fragment f : fm.getFragments()) {
            if (f instanceof CustomListPreferenceDialogFragment d) {
                return d;
            }
        }
        return null;
    }

    @Test
    public void tapOnAnOptionSavesIt() throws Exception {
        final ClockSettingsFragment fragment = openClockSettings();
        final ListPreference row = fragment.findPreference(KEY_CLOCK_STYLE);
        assertNotNull(row);
        final String before = row.getValue();
        row.performClick();
        settle();
        final CustomListPreferenceDialogFragment dialog = openDialog(fragment.getChildFragmentManager());
        assertNotNull("the list dialog opens", dialog);
        final List<RadioButton> options = options(dialog);
        assertEquals(row.getEntries().length, options.size());
        final int other = row.findIndexOfValue(before) == 0 ? 1 : 0;
        options.get(other).performClick();
        settle();
        assertEquals(row.getEntryValues()[other].toString(), row.getValue());
        assertNotEquals(before, row.getValue());
    }

    @Test
    public void tapStillSavesAfterTheScreenWasRebuilt() throws Exception {
        final ClockSettingsFragment fragment = openClockSettings();
        final ListPreference row = fragment.findPreference(KEY_CLOCK_STYLE);
        final String before = row.getValue();
        row.performClick();
        settle();
        mController.recreate();
        settle();
        ClockSettingsFragment rebuilt = null;
        for (Fragment f : mController.get().getSupportFragmentManager().getFragments()) {
            if (f instanceof ClockSettingsFragment c) {
                rebuilt = c;
            }
        }
        assertNotNull(rebuilt);
        final CustomListPreferenceDialogFragment dialog = openDialog(rebuilt.getChildFragmentManager());
        assertNotNull("the dialog comes back", dialog);
        final ListPreference rebuiltRow = rebuilt.findPreference(KEY_CLOCK_STYLE);
        final int other = rebuiltRow.findIndexOfValue(before) == 0 ? 1 : 0;
        options(dialog).get(other).performClick();
        settle();
        assertEquals(rebuiltRow.getEntryValues()[other].toString(), rebuiltRow.getValue());
    }
}
