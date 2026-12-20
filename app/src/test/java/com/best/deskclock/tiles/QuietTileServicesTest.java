// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.tiles;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.AlarmManager;
import android.content.Context;
import android.graphics.drawable.Icon;
import android.service.quicksettings.Tile;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.R;
import com.best.deskclock.base.AppExecutors;
import com.best.deskclock.mighty.calendar.CalendarAlarmSync;
import com.best.deskclock.mighty.mute.GlobalMuteController;
import com.best.deskclock.mighty.mute.GlobalMuteController.Mode;
import com.best.deskclock.widgets.QuietTimeAppWidgetProvider;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlarmManager;

import java.util.concurrent.TimeUnit;

/**
 * The MCA Alarms and MCA Mute Quick Settings tiles (#110): a tap switches Global off or Global
 * mute without an end and back; a tile is highlighted when it reads "On" (alarms ring, or muted);
 * the tile follows a change made elsewhere (top bar, Settings, an
 * "Off until"), also when its end time has passed.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33)
public class QuietTileServicesTest {

    private Context mContext;

    @Before
    public void setUp() {
        mContext = ApplicationProvider.getApplicationContext();
        reset();
    }

    @After
    public void tearDown() throws Exception {
        // A tap on MCA Alarms dismisses ringing alarms in the background (#109), and every change
        // plans the alarms again on the calendar thread. Left running, that work changed the
        // alarms of the next test class (#111).
        drain();
        reset();
        drain();
    }

    /** Waits until the background work of the tiles is done, also work that queued more work. */
    private static void drain() throws Exception {
        for (int i = 0; i < 3; i++) {
            CalendarAlarmSync.EXECUTOR.submit(() -> { }).get(10, TimeUnit.SECONDS);
            AppExecutors.getDiskIO().submit(() -> { }).get(10, TimeUnit.SECONDS);
        }
    }

    private void reset() {
        GlobalMuteController.disable(mContext);
        GlobalMuteController.disableOff(mContext);
    }

    @Test
    public void allAlarmsTapTurnsAllAlarmsOffWithoutEndAndOnAgain() {
        final AllAlarmsTileService service = Robolectric.setupService(AllAlarmsTileService.class);
        final Tile tile = service.getQsTile();

        // Alarms on: highlighted (blue), "MCA Alarms · On".
        service.onStartListening();
        assertEquals(Tile.STATE_ACTIVE, tile.getState());
        assertEquals(mContext.getString(R.string.quiet_tile_all_alarms), tile.getLabel().toString());
        assertEquals(mContext.getString(R.string.quiet_tile_on), tile.getSubtitle().toString());

        // Alarms off: grey, "MCA Alarms · Off".
        service.onClick();
        assertTrue(GlobalMuteController.isOffActive(mContext));
        assertEquals(GlobalMuteController.FOREVER, GlobalMuteController.getOffEndTime(mContext));
        assertFalse("off leaves mute alone", GlobalMuteController.isActive(mContext));
        assertEquals(Tile.STATE_INACTIVE, tile.getState());
        assertEquals(mContext.getString(R.string.quiet_tile_off), tile.getSubtitle().toString());

        service.onClick();
        assertFalse(GlobalMuteController.isOffActive(mContext));
        assertEquals(Tile.STATE_ACTIVE, tile.getState());
        assertEquals(mContext.getString(R.string.quiet_tile_on), tile.getSubtitle().toString());
    }

    /** #117: on a locked phone a tap asks to unlock first; the switch changes only then. */
    @Test
    public void onALockedPhoneTheTapUnlocksFirst() {
        final AllAlarmsTileService service = Robolectric.setupService(AllAlarmsTileService.class);
        Shadows.shadowOf(service).setLocked(true);

        service.onClick();

        // Robolectric unlocks at once and then runs what waited for it.
        assertFalse("unlocked through unlockAndRun", service.isLocked());
        assertTrue(GlobalMuteController.isOffActive(mContext));
    }

    @Test
    public void muteTapMutesWithoutEndInTheLastModeAndSoundsAgain() {
        GlobalMuteController.enableUntil(mContext, System.currentTimeMillis() + 60_000L, Mode.SILENT);
        GlobalMuteController.disable(mContext);
        final MuteTileService service = Robolectric.setupService(MuteTileService.class);
        final Tile tile = service.getQsTile();

        service.onStartListening();
        assertEquals(Tile.STATE_INACTIVE, tile.getState());
        assertEquals(mContext.getString(R.string.quiet_tile_mute), tile.getLabel().toString());
        // Sound on reads "Mute · Off".
        assertEquals(mContext.getString(R.string.quiet_tile_off), tile.getSubtitle().toString());

        service.onClick();
        assertTrue(GlobalMuteController.isActive(mContext));
        assertEquals(GlobalMuteController.FOREVER, GlobalMuteController.getEndTime(mContext));
        assertEquals(Mode.SILENT, GlobalMuteController.getMode(mContext));
        assertFalse("mute leaves off alone", GlobalMuteController.isOffActive(mContext));
        assertEquals(Tile.STATE_ACTIVE, tile.getState());
        // Muted reads "Mute · On".
        assertEquals(mContext.getString(R.string.quiet_tile_on), tile.getSubtitle().toString());

        service.onClick();
        assertFalse(GlobalMuteController.isActive(mContext));
        assertEquals(Tile.STATE_INACTIVE, tile.getState());
        assertEquals(mContext.getString(R.string.quiet_tile_off), tile.getSubtitle().toString());
    }

    /** A restored Global off or mute asks the tiles to show it, and plans the refresh at its end. */
    @Test
    public void aRestoreRefreshesTheTilesAndPlansTheEnd() throws Exception {
        final long end = System.currentTimeMillis() + 3_600_000L;
        final JSONObject backup = new JSONObject().put("off_end_time_millis", end);
        final ShadowAlarmManager shadow = Shadows.shadowOf(mContext.getSystemService(AlarmManager.class));

        GlobalMuteController.restoreFromBackup(mContext, backup);

        assertTrue("the restored off is not active; check the backup key", GlobalMuteController.isOffActive(mContext));
        // Look for the refresh at the restored end itself, not at the number of alarms: a refresh
        // planned by an earlier test uses the same PendingIntent and is replaced, not added.
        boolean planned = false;
        for (ShadowAlarmManager.ScheduledAlarm alarm : shadow.getScheduledAlarms()) {
            planned |= alarm.getTriggerAtMs() == end + 1000;
        }
        assertTrue("no refresh planned at the restored end", planned);
    }

    @Test
    public void tilesFollowAChangeMadeElsewhereWithItsEndTime() {
        final AllAlarmsTileService all = Robolectric.setupService(AllAlarmsTileService.class);
        final MuteTileService mute = Robolectric.setupService(MuteTileService.class);

        final long end = System.currentTimeMillis() + 3_600_000L;
        GlobalMuteController.offUntil(mContext, end);
        GlobalMuteController.enableUntil(mContext, end, Mode.VIBRATE);
        all.onStartListening();
        mute.onStartListening();

        final String endLabel = QuietTimeAppWidgetProvider.endLabel(mContext, end, System.currentTimeMillis());
        // Alarms off until: grey, "Off until …"; muted until: highlighted, "Until …".
        assertEquals(Tile.STATE_INACTIVE, all.getQsTile().getState());
        assertEquals(mContext.getString(R.string.quiet_tile_off_until, endLabel),
            all.getQsTile().getSubtitle().toString());
        assertEquals(Tile.STATE_ACTIVE, mute.getQsTile().getState());
        assertEquals(mContext.getString(R.string.quiet_tile_until, endLabel),
            mute.getQsTile().getSubtitle().toString());
    }

    @Test
    public void tilesTurnBackWhenTheEndTimeIsReached() {
        final AllAlarmsTileService all = Robolectric.setupService(AllAlarmsTileService.class);
        final MuteTileService mute = Robolectric.setupService(MuteTileService.class);
        GlobalMuteController.offUntil(mContext, System.currentTimeMillis() - 1000L);
        GlobalMuteController.enableUntil(mContext, System.currentTimeMillis() - 1000L, Mode.SILENT);

        all.onStartListening();
        mute.onStartListening();
        assertEquals(Tile.STATE_ACTIVE, all.getQsTile().getState());
        assertEquals(Tile.STATE_INACTIVE, mute.getQsTile().getState());
        assertEquals(mContext.getString(R.string.quiet_tile_on), all.getQsTile().getSubtitle().toString());
        assertEquals(mContext.getString(R.string.quiet_tile_off), mute.getQsTile().getSubtitle().toString());
    }

    /** The icon is a picture, so stale resources of an old version can't swap the bells. */
    @Test
    public void tileIconIsAPictureNotAResourceNumber() {
        final AllAlarmsTileService service = Robolectric.setupService(AllAlarmsTileService.class);
        service.onStartListening();
        assertEquals(Icon.TYPE_BITMAP, service.getQsTile().getIcon().getType());
    }

    @Test
    public void refreshingTilesThatWereNeverAddedDoesNotCrash() {
        QuietTileService.refreshAll(mContext);
        QuietTimeAppWidgetProvider.refresh(mContext);
    }
}
