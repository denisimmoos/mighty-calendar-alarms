// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.appcompat.app.AppCompatActivity;

import com.best.deskclock.R;
import com.google.android.material.floatingactionbutton.FloatingActionButton;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

/** The bubbles of a long press on the round + button sit above it, clear of the tab bar. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rGB-w411dp-h891dp-xxhdpi")
public class ProfileActionBubblesTest {

    @Test
    public void bubblesOfThePlusButtonSitAboveIt() {
        try (ActivityController<AppCompatActivity> c = Robolectric.buildActivity(AppCompatActivity.class)) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.setup();
            final AppCompatActivity activity = c.get();
            final float density = activity.getResources().getDisplayMetrics().density;
            final FloatingActionButton fab = new FloatingActionButton(
                new android.view.ContextThemeWrapper(activity, R.style.FloatingActionButton));
            fab.setCustomSize(Math.round(75 * density));
            final FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            params.bottomMargin = Math.round(90 * density);
            ((ViewGroup) activity.findViewById(android.R.id.content)).addView(fab, params);
            final View root = activity.getWindow().getDecorView();
            layout(root, root.getWidth(), root.getHeight());
            assertTrue(ProfileActionBubbles.isRoundButton(fab));

            final View layer = ProfileActionBubbles.build(fab, 0, 0, 0, 0, () -> { }, () -> { }, () -> { });
            layout(layer, root.getWidth(), root.getHeight());
            ShadowLooper.idleMainLooper();
            layout(layer, root.getWidth(), root.getHeight());

            final View row = ((ViewGroup) layer).getChildAt(0);
            final int[] fabAt = new int[2];
            fab.getLocationOnScreen(fabAt);
            assertTrue(row.getHeight() > 0);
            assertTrue("bubbles at " + row.getTranslationY() + " + " + row.getHeight() + ", + at " + fabAt[1],
                row.getTranslationY() + row.getHeight() <= fabAt[1]);
            assertFalse(ProfileActionBubbles.isRoundButton(new View(activity)));
        }
    }

    /** A long press on a profile shows only Clone and Test: Share lives in the profile editor (#115). */
    @Test
    public void profileBubblesAreOnlyCloneAndTest() {
        try (ActivityController<AppCompatActivity> c = Robolectric.buildActivity(AppCompatActivity.class)) {
            c.get().setTheme(R.style.Theme_DeskClock);
            c.setup();
            final AppCompatActivity activity = c.get();
            final View card = new View(activity);
            ((ViewGroup) activity.findViewById(android.R.id.content)).addView(card,
                new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 200));
            final View layer = ProfileActionBubbles.build(card, () -> { }, () -> { }, () -> { });
            final java.util.List<com.google.android.material.button.MaterialButton> buttons = new java.util.ArrayList<>();
            collectButtons(layer, buttons);
            org.junit.Assert.assertEquals(2, buttons.size());
            org.junit.Assert.assertEquals(activity.getString(R.string.calendar_alarm_clone_profile),
                buttons.get(0).getText().toString());
            org.junit.Assert.assertEquals(activity.getString(R.string.calendar_alarm_test_profile),
                buttons.get(1).getText().toString());
        }
    }

    private static void collectButtons(View view, java.util.List<com.google.android.material.button.MaterialButton> out) {
        if (view instanceof com.google.android.material.button.MaterialButton button) {
            out.add(button);
        } else if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                collectButtons(group.getChildAt(i), out);
            }
        }
    }

    private static void layout(View view, int w, int h) {
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, w, h);
    }
}
