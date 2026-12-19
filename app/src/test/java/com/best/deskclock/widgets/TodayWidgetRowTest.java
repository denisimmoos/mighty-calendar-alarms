// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.widgets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.RemoteViews;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.mighty.calendar.TodayAlarms;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;


/**
 * A row of the Today widget after its alarm is switched on again. The launcher reuses row views,
 * so a row must not keep the gray of the alarm that was off.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class TodayWidgetRowTest {

    private static TodayAlarms.Item item(int state) {
        return new TodayAlarms.Item(1000, "Stand-up", "", "Work", state, 11, 0xFFE67C73, 7, 900, 1900);
    }

    private static RemoteViews row(Context context, int state) {
        return TodayWidgetRows.row(context, item(state));
    }

    @Test
    public void alarmSwitchedOnAgainIsNoLongerGray() {
        final Context context = ApplicationProvider.getApplicationContext();
        final FrameLayout parent = new FrameLayout(context);
        final RemoteViews off = row(context, TodayAlarms.STATE_OFF);
        final RemoteViews on = row(context, TodayAlarms.STATE_RINGS);
        // Different layouts: the launcher never shows an alarm that is on in a gray row view.
        assertNotEquals(off.getLayoutId(), on.getLayoutId());
        assertEquals(5, TodayWidgetRows.VIEW_TYPE_COUNT); // two alarm rows + three statistics rows (#113)

        final int gray = ContextCompat.getColor(context, R.color.today_widget_off_color);
        final View offView = off.apply(context, parent);
        assertEquals(gray, ((TextView) offView.findViewById(R.id.todayRowTime)).getCurrentTextColor());

        // A row view of an alarm that is on, reused for the same alarm after the change.
        final View onView = on.apply(context, parent);
        row(context, TodayAlarms.STATE_RINGS).reapply(context, onView);
        final int normal = ContextCompat.getColor(context, R.color.widget_text_color);
        assertEquals(normal, ((TextView) onView.findViewById(R.id.todayRowTime)).getCurrentTextColor());
        assertEquals(normal, ((TextView) onView.findViewById(R.id.todayRowTitle)).getCurrentTextColor());
        assertEquals(0xFFE67C73, ((TextView) onView.findViewById(R.id.todayRowColor)).getCurrentTextColor());
    }

    @Test
    public void pastAlarmIsGrayWithItsStatusOnItsOwnLine() {
        final Context context = ApplicationProvider.getApplicationContext();
        final FrameLayout parent = new FrameLayout(context);
        final View past = TodayWidgetRows.row(context, item(TodayAlarms.STATE_RANG).withStatus(
            TodayAlarms.STATE_RANG, "Rang · 07:00")).apply(context, parent);
        final int gray = ContextCompat.getColor(context, R.color.today_widget_off_color);
        assertEquals(gray, ((TextView) past.findViewById(R.id.todayRowTitle)).getCurrentTextColor());
        final TextView status = past.findViewById(R.id.todayRowStatus);
        assertEquals(View.VISIBLE, status.getVisibility());
        assertEquals("Rang · 07:00", status.getText().toString());
        // Not struck through: only alarms that are off are.
        final CharSequence title = ((TextView) past.findViewById(R.id.todayRowTitle)).getText();
        assertEquals(0, title instanceof android.text.Spanned spanned
            ? spanned.getSpans(0, title.length(), android.text.style.StrikethroughSpan.class).length : 0);
        final View upcoming = row(context, TodayAlarms.STATE_RINGS).apply(context, parent);
        assertEquals(View.GONE, upcoming.findViewById(R.id.todayRowStatus).getVisibility());
    }
}
