// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.widgets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import android.content.Context;

import androidx.core.widget.RemoteViewsCompat;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.mighty.calendar.TodayAlarms;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.List;

/**
 * #54: the Today widget hands over all its rows with each update (RemoteCollectionItems),
 * instead of a service the launcher asks for each row.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class TodayWidgetCollectionTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();

    private static TodayAlarms.Item item(String title, int state) {
        return new TodayAlarms.Item(1000, title, "", "Work", state, 11, 0xFFE67C73, 7, 900, 1900);
    }

    @Test
    public void everyAlarmGetsItsRowWithTheRightLayout() {
        final List<TodayAlarms.Item> items = List.of(
            item("Stand-up", TodayAlarms.STATE_RINGS),
            item("Dentist", TodayAlarms.STATE_OFF),
            item("Train", TodayAlarms.STATE_RINGS));
        final RemoteViewsCompat.RemoteCollectionItems rows = TodayWidgetRows.collection(mContext, items);

        assertEquals(3, rows.getItemCount());
        assertEquals(TodayWidgetRows.VIEW_TYPE_COUNT, rows.getViewTypeCount());
        assertFalse(rows.hasStableIds());
        assertEquals(R.layout.appwidget_today_row, rows.getItemView(0).getLayoutId());
        assertEquals(R.layout.appwidget_today_row_off, rows.getItemView(1).getLayoutId());
        assertEquals(R.layout.appwidget_today_row, rows.getItemView(2).getLayoutId());
    }

    @Test
    public void noAlarmsMeansNoRows() {
        assertEquals(0, TodayWidgetRows.collection(mContext, List.of()).getItemCount());
    }

    @Test
    public void theWidgetBuildsWithItsRowsAndCount() {
        // Inflating the whole widget checks that the list, the empty view and the taps fit together.
        final android.view.View widget = TodayAppWidgetProvider.build(mContext, 1,
            List.of(item("Stand-up", TodayAlarms.STATE_RINGS)), 1).apply(mContext, null);
        assertEquals("1", ((android.widget.TextView) widget.findViewById(R.id.todayCount)).getText().toString());
    }
}
