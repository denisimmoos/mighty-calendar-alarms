// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.setup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.R;
import com.best.deskclock.settings.PreferencesKeys;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** About > Main features shows the intro text of the first launch again, without its buttons. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class IntroViewTest {

    @Test
    public void introFromAboutHasNoButtonsAndBackClosesIt() {
        final Context context = ApplicationProvider.getApplicationContext();
        DeskClockApplication.getDefaultSharedPreferences(context).edit()
            .putBoolean(PreferencesKeys.KEY_IS_FIRST_LAUNCH, false).commit();
        final FirstLaunch activity = Robolectric.buildActivity(FirstLaunch.class,
            FirstLaunch.createViewIntent(context)).setup().get();

        assertEquals(View.GONE, activity.findViewById(R.id.first_launch_buttons).getVisibility());
        assertTrue(((android.widget.TextView) activity.findViewById(R.id.first_launch_main_features_text))
            .getText().length() > 0);

        activity.getOnBackPressedDispatcher().onBackPressed();
        assertTrue(activity.isFinishing());
        assertFalse(DeskClockApplication.getDefaultSharedPreferences(context)
            .getBoolean(PreferencesKeys.KEY_IS_FIRST_LAUNCH, true));
    }

    @Test
    public void firstLaunchStillHasItsButtons() {
        final FirstLaunch activity = Robolectric.buildActivity(FirstLaunch.class).setup().get();
        assertEquals(View.VISIBLE, activity.findViewById(R.id.first_launch_buttons).getVisibility());
    }
}
