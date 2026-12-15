// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.settings;

import static android.app.Activity.OVERRIDE_TRANSITION_CLOSE;
import static android.app.Activity.OVERRIDE_TRANSITION_OPEN;
import static com.best.deskclock.settings.PreferencesKeys.KEY_ALARM_PREVIEW;
import static com.best.deskclock.settings.PreferencesKeys.KEY_FADE_TRANSITIONS;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.robolectric.Shadows.shadowOf;

import androidx.preference.Preference;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.worldclock.CitySelectionActivity;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowLooper;

/**
 * Opening and closing a screen slides it in from the side, or fades it with Settings >
 * Interface > fade transitions. Android 14+ has its own call for it, older Android the old one.
 */
@RunWith(RobolectricTestRunner.class)
public class ScreenTransitionsTest {

    private ActivityController<?> mController;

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

    private static void fade(boolean on) {
        DeskClockApplication.getDefaultSharedPreferences(ApplicationProvider.getApplicationContext())
            .edit().putBoolean(KEY_FADE_TRANSITIONS, on).commit();
    }

    /** Taps Settings > Alarm display > Preview and returns the activity it was tapped in. */
    private SettingsActivity tapAlarmPreview() throws Exception {
        final ActivityController<SettingsActivity> c = Robolectric.buildActivity(SettingsActivity.class).setup();
        mController = c;
        settle();
        final AlarmDisplayCustomizationFragment fragment = new AlarmDisplayCustomizationFragment();
        c.get().getSupportFragmentManager().beginTransaction().replace(R.id.content_frame, fragment).commitNow();
        settle();
        final Preference preview = fragment.findPreference(KEY_ALARM_PREVIEW);
        assertNotNull(preview);
        preview.performClick();
        settle();
        return c.get();
    }

    @Test
    @Config(sdk = 35)
    public void openingSlidesInFromTheRight() throws Exception {
        fade(false);
        final ShadowActivity.OverriddenActivityTransition t =
            shadowOf(tapAlarmPreview()).getOverriddenActivityTransition(OVERRIDE_TRANSITION_OPEN);
        assertNotNull(t);
        assertEquals(R.anim.activity_slide_from_right, t.enterAnim);
        assertEquals(R.anim.activity_slide_to_left, t.exitAnim);
    }

    @Test
    @Config(sdk = 35)
    public void openingFadesWithFadeTransitions() throws Exception {
        fade(true);
        final ShadowActivity.OverriddenActivityTransition t =
            shadowOf(tapAlarmPreview()).getOverriddenActivityTransition(OVERRIDE_TRANSITION_OPEN);
        assertEquals(R.anim.fade_in, t.enterAnim);
        assertEquals(R.anim.fade_out, t.exitAnim);
    }

    @Test
    @Config(sdk = 33)
    public void openingOnAndroid13UsesTheOldCall() throws Exception {
        fade(false);
        final ShadowActivity shadow = shadowOf(tapAlarmPreview());
        assertEquals(R.anim.activity_slide_from_right, shadow.getPendingTransitionEnterAnimationResourceId());
        assertEquals(R.anim.activity_slide_to_left, shadow.getPendingTransitionExitAnimationResourceId());
    }

    @Test
    @Config(sdk = 35)
    public void backSlidesOutToTheRight() throws Exception {
        fade(false);
        final ActivityController<CitySelectionActivity> c = Robolectric.buildActivity(CitySelectionActivity.class).setup();
        mController = c;
        settle();
        c.get().getOnBackPressedDispatcher().onBackPressed();
        final ShadowActivity.OverriddenActivityTransition t =
            shadowOf(c.get()).getOverriddenActivityTransition(OVERRIDE_TRANSITION_CLOSE);
        assertNotNull(t);
        assertEquals(R.anim.activity_slide_from_left, t.enterAnim);
        assertEquals(R.anim.activity_slide_to_right, t.exitAnim);
    }

    @Test
    @Config(sdk = 33)
    public void backOnAndroid13FadesWithTheOldCall() throws Exception {
        fade(true);
        final ActivityController<CitySelectionActivity> c = Robolectric.buildActivity(CitySelectionActivity.class).setup();
        mController = c;
        settle();
        c.get().getOnBackPressedDispatcher().onBackPressed();
        final ShadowActivity shadow = shadowOf(c.get());
        assertEquals(R.anim.fade_in, shadow.getPendingTransitionEnterAnimationResourceId());
        assertEquals(R.anim.fade_out, shadow.getPendingTransitionExitAnimationResourceId());
    }
}
