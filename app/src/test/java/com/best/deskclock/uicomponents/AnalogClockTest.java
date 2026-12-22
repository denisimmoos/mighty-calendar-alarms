// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.uicomponents;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.widget.FrameLayout;

import com.best.deskclock.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;
import java.util.List;

/** #144: the analog clock has one timer for its second hand, and none while it is hidden. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class AnalogClockTest {

    /** Collects the waiting ticks instead of running them. */
    private static final class CountingClock extends AnalogClock {
        private final List<Runnable> mWaiting = new ArrayList<>();
        private int mShownTimes;

        CountingClock(Context context) {
            super(context);
        }

        private static boolean isTick(Runnable action) {
            return action != null && action.getClass().getName().startsWith(AnalogClock.class.getName());
        }

        @Override
        public boolean postDelayed(Runnable action, long delayMillis) {
            if (!isTick(action)) {
                return super.postDelayed(action, delayMillis);
            }
            assertTrue("at most a second: " + delayMillis, delayMillis <= 1000);
            return mWaiting.add(action);
        }

        @Override
        public boolean removeCallbacks(Runnable action) {
            if (isTick(action)) {
                mWaiting.removeIf(waiting -> waiting == action);
            }
            return super.removeCallbacks(action);
        }

        @Override
        public void setContentDescription(CharSequence contentDescription) {
            super.setContentDescription(contentDescription);
            mShownTimes++;
        }

        void tick() {
            mWaiting.remove(0).run();
        }
    }

    private FrameLayout mParent;

    private CountingClock show() {
        final ActivityController<Activity> controller = Robolectric.buildActivity(Activity.class);
        final Activity activity = controller.get();
        activity.setTheme(R.style.Theme_DeskClock);
        controller.create();
        mParent = new FrameLayout(activity);
        final CountingClock clock = new CountingClock(activity);
        // Set up before it is attached, as the screens do.
        clock.enableSeconds(true);
        mParent.addView(clock);
        activity.setContentView(mParent);
        controller.start().resume().visible();
        ShadowLooper.idleMainLooper();
        // Android tells every view that it is on screen; Robolectric's window doesn't.
        clock.onVisibilityAggregated(true);
        return clock;
    }

    @Test
    public void oneTimerHoweverOftenTheSecondsAreSwitchedOn() {
        final CountingClock clock = show();
        clock.enableSeconds(true);
        clock.enableSeconds(true);
        assertEquals(1, clock.mWaiting.size());
        clock.tick();
        assertEquals("a tick plans the next one", 1, clock.mWaiting.size());

        clock.enableSeconds(false);
        assertEquals(0, clock.mWaiting.size());
    }

    @Test
    public void noTimerWhileHiddenAndTheTimeAtOnceWhenShownAgain() {
        final CountingClock clock = show();
        assertEquals(1, clock.mWaiting.size());

        clock.onVisibilityAggregated(false);
        assertEquals(0, clock.mWaiting.size());
        clock.enableSeconds(true);
        assertEquals("still hidden", 0, clock.mWaiting.size());

        final int before = clock.mShownTimes;
        clock.onVisibilityAggregated(true);
        assertTrue(clock.mShownTimes > before);
        assertEquals(1, clock.mWaiting.size());

        mParent.removeView(clock);
        assertEquals(0, clock.mWaiting.size());
    }
}
