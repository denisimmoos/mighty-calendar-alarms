// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.DialogInterface;
import android.content.Intent;
import android.os.Looper;

import androidx.appcompat.app.AlertDialog;
import androidx.preference.Preference;

import com.best.deskclock.ProjectUrls;
import com.best.deskclock.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

/** About has a row for the licenses of other projects, right after the app's own license. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rUS")
public class AboutNoticesTest {

    @Test
    public void theRowOpensTheNotices() {
        final ActivityController<SettingsActivity> controller =
            Robolectric.buildActivity(SettingsActivity.class).setup();
        shadowOf(Looper.getMainLooper()).idle();
        final AboutFragment fragment = new AboutFragment();
        controller.get().getSupportFragmentManager().beginTransaction()
            .replace(R.id.content_frame, fragment).commitNow();
        shadowOf(Looper.getMainLooper()).idle();

        final Preference license = fragment.findPreference(PreferencesKeys.KEY_ABOUT_READ_LICENCE);
        final Preference row = fragment.findPreference(PreferencesKeys.KEY_ABOUT_THIRD_PARTY);
        assertNotNull(row);
        assertEquals("Third-party licenses", String.valueOf(row.getTitle()));
        assertEquals(license.getOrder() + 1, row.getOrder());

        assertTrue(fragment.onPreferenceClick(row));
        shadowOf(Looper.getMainLooper()).idle();
        final AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        assertNotNull(dialog);
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        final Intent opened = shadowOf(controller.get()).getNextStartedActivity();
        assertNotNull(opened);
        assertEquals(ProjectUrls.GITHUB_NOTICES, opened.getDataString());
        controller.pause().stop().destroy();
    }
}
