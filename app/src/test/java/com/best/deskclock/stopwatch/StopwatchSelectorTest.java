// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.stopwatch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.data.Stopwatch;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** The list of stopwatches: what a screen reader says, and the size of the add button (#145). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "en-rUS-w320dp-h640dp")
public class StopwatchSelectorTest {

    private Context mContext;
    private Stopwatch mStopwatch;

    @Before
    public void setUp() {
        mContext = new ContextThemeWrapper(ApplicationProvider.getApplicationContext(), R.style.Theme_DeskClock);
        mStopwatch = DataModel.getDataModel().addStopwatch("Run");
    }

    @After
    public void tearDown() {
        DataModel.getDataModel().removeStopwatch(current());
    }

    private Stopwatch current() {
        return DataModel.getDataModel().getStopwatch(mStopwatch.getId());
    }

    private CharSequence spoken() {
        final StopwatchSelectorAdapter adapter = new StopwatchSelectorAdapter(mContext, null);
        final StopwatchSelectorAdapter.ViewHolder holder = adapter.onCreateViewHolder(new FrameLayout(mContext), 0);
        for (int i = 0; i < adapter.getItemCount(); i++) {
            if (adapter.getItemId(i) == mStopwatch.getId()) {
                adapter.onBindViewHolder(holder, i);
            }
        }
        return holder.itemView.getContentDescription();
    }

    @Test
    public void runningAndPausedAreSpoken() {
        assertNull("the text says it all", spoken());
        DataModel.getDataModel().startStopwatch(current());
        assertEquals("Run, running", spoken().toString());
        DataModel.getDataModel().pauseStopwatch(current());
        assertEquals("Run, paused", spoken().toString());
    }

    /** The button is 48 dp; the list beside it is as wide as with the smaller one. */
    @Test
    public void theAddButtonIsLargeEnough() {
        final View bar = LayoutInflater.from(mContext).inflate(R.layout.stopwatch_selector, null);
        final float dp = mContext.getResources().getDisplayMetrics().density;
        bar.measure(View.MeasureSpec.makeMeasureSpec(Math.round(320 * dp), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        final View add = bar.findViewById(R.id.add_stopwatch_button);
        assertTrue(add.getMeasuredWidth() >= 48 * dp);
        assertTrue(add.getMeasuredHeight() >= 48 * dp);
        assertEquals(320 - 10 - 4 - 40 - 10, bar.findViewById(R.id.stopwatch_list).getMeasuredWidth() / dp, 0.5f);
    }
}
