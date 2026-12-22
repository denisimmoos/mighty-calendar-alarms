// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.widgets;

import static org.junit.Assert.assertTrue;

import android.app.AlarmManager;
import android.content.Context;
import android.content.Intent;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.alarms.AlarmInitReceiver;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.base.PackageReplacedReceiver;
import com.best.deskclock.mighty.mute.GlobalMuteController;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlarmManager;
import org.robolectric.shadows.ShadowLooper;

import java.util.concurrent.TimeUnit;

/**
 * #110: after an app update the Quick Settings tiles and the Quiet time widget are redrawn, so a
 * tile doesn't keep the look of the old version until it is tapped.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class QuietTimeRefreshAfterUpdateTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();

    @After
    public void tearDown() {
        GlobalMuteController.disableOff(mContext);
    }

    @Test
    public void anUpdateRefreshesTheTilesAndTheWidget() throws Exception {
        checkRefreshed(new Intent(Intent.ACTION_MY_PACKAGE_REPLACED).setClass(mContext, PackageReplacedReceiver.class));
    }

    /** Issue #148: the widget shows its texts in the new language at once. */
    @Test
    public void aNewLanguageRefreshesTheTilesAndTheWidget() throws Exception {
        checkRefreshed(new Intent(Intent.ACTION_LOCALE_CHANGED).setClass(mContext, AlarmInitReceiver.class));
    }

    private void checkRefreshed(Intent broadcast) throws Exception {
        final long end = System.currentTimeMillis() + 3_600_000L;
        GlobalMuteController.offUntil(mContext, end);
        final AlarmManager am = mContext.getSystemService(AlarmManager.class);
        // The planned refresh shows that refresh() ran; take it away first.
        am.cancel(QuietTimeAppWidgetProvider.refreshIntent(mContext));

        mContext.sendBroadcast(broadcast);
        ShadowLooper.idleMainLooper();
        AppExecutors.getDiskIO().submit(() -> { }).get(10, TimeUnit.SECONDS);

        boolean planned = false;
        for (ShadowAlarmManager.ScheduledAlarm alarm : Shadows.shadowOf(am).getScheduledAlarms()) {
            planned |= alarm.getTriggerAtMs() == end + 1000;
        }
        assertTrue("the broadcast did not refresh the tiles and the widget", planned);
    }
}
