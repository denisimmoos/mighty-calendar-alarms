// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import static com.best.deskclock.settings.PreferencesKeys.KEY_SW_FONT;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;

import androidx.preference.Preference;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;

import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.nio.file.Files;

/**
 * Pins what picking a custom font does in a settings screen: the picker opens, the font is copied
 * into the app, its path is stored and the row says a custom font is set. Written before the five
 * copies of this code moved into ScreenFragment (#95).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class FontPickerTest {

    @Rule
    public TemporaryFolder mTemp = new TemporaryFolder();

    private ActivityController<SettingsActivity> mController;

    @After
    public void tearDown() throws Exception {
        settle();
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

    @Test
    public void pickedFontIsCopiedStoredAndShown() throws Exception {
        mController = Robolectric.buildActivity(SettingsActivity.class).setup();
        settle();
        final StopwatchSettingsFragment fragment = new StopwatchSettingsFragment();
        mController.get().getSupportFragmentManager().beginTransaction()
            .replace(R.id.content_frame, fragment).commitNow();
        settle();

        final SharedPreferences prefs = DeskClockApplication.getDefaultSharedPreferences(mController.get());
        prefs.edit().remove(KEY_SW_FONT).commit();

        final Preference row = fragment.findPreference(KEY_SW_FONT);
        assertNotNull(row);
        row.performClick();
        settle();

        final ShadowActivity activity = shadowOf(mController.get());
        final Intent picker = activity.getNextStartedActivityForResult().intent;
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.getAction());

        final File font = mTemp.newFile("my.ttf");
        Files.write(font.toPath(), new byte[]{1, 2, 3, 4});
        activity.receiveResult(picker, Activity.RESULT_OK, new Intent().setData(Uri.fromFile(font)));
        settle();

        final String stored = prefs.getString(KEY_SW_FONT, null);
        assertNotNull("No font path stored", stored);
        assertTrue("Font not copied into the app", new File(stored).isFile());
        assertEquals(mController.get().getString(R.string.custom_font_title_variant), row.getTitle().toString());
    }
}
