// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.ContextThemeWrapper;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

/** The disk with a screen reader: a slider in steps of one minute, the time in words (#145). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rUS")
public class TimerDiskAccessibilityTest {

    private static final int FORWARD = AccessibilityNodeInfo.ACTION_SCROLL_FORWARD;
    private static final int BACKWARD = AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD;

    private TimerDiskView mDisk;
    private final List<Long> mSet = new ArrayList<>();

    @Before
    public void setUp() {
        mDisk = new TimerDiskView(new ContextThemeWrapper(ApplicationProvider.getApplicationContext(),
            R.style.Theme_DeskClock));
        mDisk.setOnTimeDragListener(new TimerDiskView.OnTimeDragListener() {
            @Override
            public void onTimeDragging(long millis) {
            }

            @Override
            public void onTimeDragged(long millis) {
                mSet.add(millis);
            }
        });
    }

    private String state() {
        return mDisk.createAccessibilityNodeInfo().getStateDescription().toString();
    }

    private boolean offers(AccessibilityAction action) {
        return mDisk.createAccessibilityNodeInfo().getActionList().contains(action);
    }

    @Test
    public void stepsOfOneMinuteAreSetAndSpoken() {
        mDisk.setRemainingTime(12 * 60_000L + 30_000L);
        assertEquals("12 minutes, 30 seconds", state());
        assertTrue(mDisk.performAccessibilityAction(FORWARD, null));
        assertEquals("13 minutes, 30 seconds", state());
        assertTrue(mDisk.performAccessibilityAction(BACKWARD, null));
        assertTrue(mDisk.performAccessibilityAction(BACKWARD, null));
        assertEquals(List.of(810_000L, 750_000L, 690_000L), mSet);
    }

    @Test
    public void itStaysOnTheFace() {
        mDisk.setRemainingTime(59 * 60_000L + 30_000L);
        assertTrue(mDisk.performAccessibilityAction(FORWARD, null));
        assertEquals("1 hour", state());
        assertFalse(offers(AccessibilityAction.ACTION_SCROLL_FORWARD));
        assertFalse(mDisk.performAccessibilityAction(FORWARD, null));
        mDisk.setRemainingTime(30_000L);
        assertTrue(mDisk.performAccessibilityAction(BACKWARD, null));
        assertEquals("1 second", state());
        assertFalse(offers(AccessibilityAction.ACTION_SCROLL_BACKWARD));
        assertEquals(List.of(3_600_000L, 1_000L), mSet);
    }

    @Test
    public void thePreviewOffersNothing() {
        mDisk.setRemainingTime(60_000L);
        mDisk.setDragEnabled(false);
        assertFalse(offers(AccessibilityAction.ACTION_SCROLL_FORWARD));
        assertFalse(mDisk.performAccessibilityAction(FORWARD, null));
        assertTrue(mSet.isEmpty());
    }
}
