// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.service.quicksettings.TileService;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.tiles.AllAlarmsTileService;
import com.best.deskclock.tiles.MuteTileService;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

/** A long press on a Quick Settings tile opens the sheet of that tile (#110). */
@RunWith(RobolectricTestRunner.class)
public class QuietTimeWidgetActivityTileTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();

    private Intent longPress(Class<?> tile) {
        return new Intent(TileService.ACTION_QS_TILE_PREFERENCES)
            .putExtra(Intent.EXTRA_COMPONENT_NAME, new ComponentName(mContext, tile));
    }

    @Test
    public void theMuteTileOpensTheMuteSheet() {
        assertEquals(Boolean.TRUE, QuietTimeWidgetActivity.tileMute(longPress(MuteTileService.class)));
    }

    @Test
    public void theAllAlarmsTileOpensTheOffSheet() {
        assertEquals(Boolean.FALSE, QuietTimeWidgetActivity.tileMute(longPress(AllAlarmsTileService.class)));
    }

    @Test
    public void anythingElseIsNotATile() {
        assertNull(QuietTimeWidgetActivity.tileMute(new Intent()));
        assertNull(QuietTimeWidgetActivity.tileMute(new Intent(TileService.ACTION_QS_TILE_PREFERENCES)));
        assertNull(QuietTimeWidgetActivity.tileMute(longPress(QuietTimeWidgetActivity.class)));
    }
}
