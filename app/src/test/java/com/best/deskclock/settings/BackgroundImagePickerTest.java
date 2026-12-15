// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import static com.best.deskclock.settings.PreferencesKeys.KEY_ALARM_BACKGROUND_IMAGE;
import static com.best.deskclock.settings.PreferencesKeys.KEY_ALARM_BLUR_INTENSITY;
import static com.best.deskclock.settings.PreferencesKeys.KEY_ENABLE_ALARM_BLUR_EFFECT;
import static com.best.deskclock.settings.PreferencesKeys.KEY_ENABLE_TIMER_BLUR_EFFECT;
import static com.best.deskclock.settings.PreferencesKeys.KEY_TIMER_BACKGROUND_IMAGE;
import static com.best.deskclock.settings.PreferencesKeys.KEY_TIMER_BLUR_INTENSITY;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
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
 * Settings > Alarm display and Timer display > Background image: the picked image is copied
 * into the app, its path saved, the row shows it, and the blur rows appear.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class BackgroundImagePickerTest {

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

    private void pick(ScreenFragment fragment, String key, String enableBlurKey, String intensityKey,
            boolean summaryShown) throws Exception {
        mController = Robolectric.buildActivity(SettingsActivity.class).setup();
        settle();
        mController.get().getSupportFragmentManager().beginTransaction()
            .replace(R.id.content_frame, fragment).commitNow();
        settle();
        final SharedPreferences prefs = DeskClockApplication.getDefaultSharedPreferences(mController.get());
        prefs.edit().remove(key).commit();
        final Preference row = fragment.findPreference(key);
        assertNotNull(row);
        row.performClick();
        settle();
        final ShadowActivity activity = shadowOf(mController.get());
        final Intent picker = activity.getNextStartedActivityForResult().intent;
        final File image = mTemp.newFile("sky.png");
        Files.write(image.toPath(), new byte[]{9, 8, 7});
        activity.receiveResult(picker, Activity.RESULT_OK, new Intent().setData(Uri.fromFile(image)));
        settle();
        final String stored = prefs.getString(key, null);
        assertNotNull("no image path stored", stored);
        assertTrue("image not copied into the app", new File(stored).isFile());
        assertEquals(mController.get().getString(R.string.background_image_title_variant), row.getTitle().toString());
        if (summaryShown) {
            assertEquals(mController.get().getString(R.string.background_image_summary), row.getSummary().toString());
        }
        assertTrue("blur can be switched on", fragment.findPreference(enableBlurKey).isVisible());
        assertFalse("intensity only with blur on", fragment.findPreference(intensityKey).isVisible());
    }

    @Test
    public void alarmBackgroundImageIsCopiedStoredAndShown() throws Exception {
        pick(new AlarmDisplayCustomizationFragment(), KEY_ALARM_BACKGROUND_IMAGE, KEY_ENABLE_ALARM_BLUR_EFFECT,
            KEY_ALARM_BLUR_INTENSITY, true);
    }

    @Test
    public void timerBackgroundImageIsCopiedStoredAndShown() throws Exception {
        pick(new TimerDisplayCustomizationFragment(), KEY_TIMER_BACKGROUND_IMAGE, KEY_ENABLE_TIMER_BLUR_EFFECT,
            KEY_TIMER_BLUR_INTENSITY, false);
    }
}
