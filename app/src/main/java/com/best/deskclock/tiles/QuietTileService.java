// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.tiles;

import android.content.ComponentName;
import android.content.Context;
import android.graphics.drawable.Icon;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;

import com.best.deskclock.R;
import com.best.deskclock.mighty.mute.GlobalMuteController;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.widgets.QuietTimeAppWidgetProvider;

/**
 * A quick-settings tile for one of the switches in the top bar of the Calendar tab (#110): "All
 * alarms" (Global off) or "Mute" (Global mute). A tap switches it off or on without an end; a long
 * press opens the "Off until" sheet (see {@code QuietTimeWidgetActivity}). Grey is normal,
 * highlighted means something is off. The state is the one of Settings &gt; Quiet time, the top
 * bar and the Quiet time widget; {@link #refreshAll} keeps the tiles in step with them.
 */
public abstract class QuietTileService extends TileService {

    /** @return whether the alarms are off (or muted) now, so the tile is highlighted */
    protected abstract boolean isSwitchedOff(@NonNull Context context);

    /** @return the end of the switch, {@link GlobalMuteController#FOREVER} if none */
    protected abstract long endTime(@NonNull Context context);

    /** A plain tap: off without an end, or on again. */
    protected abstract void toggle(@NonNull Context context);

    @StringRes
    protected abstract int label();

    @DrawableRes
    protected abstract int icon(boolean switchedOff);

    /**
     * @return {@code true} if the highlighted state is the tile's "On" (Mute: muted is "Mute ·
     * On"), {@code false} if it is its "Off" (All alarms: off is "All alarms · Off")
     */
    protected abstract boolean highlightedIsOn();

    @Override
    public void onTileAdded() {
        super.onTileAdded();
        updateTile(getQsTile());
    }

    @Override
    public void onClick() {
        super.onClick();
        toggle(this);
        // The same follow-up as the widget: the other tile, the widget and the next alarm follow.
        QuietTimeAppWidgetProvider.refreshAfterChange(this);
        updateTile(getQsTile());
    }

    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTile(getQsTile());
    }

    @Override
    public void onStopListening() {
        super.onStopListening();
        updateTile(getQsTile());
    }

    private void updateTile(Tile tile) {
        if (tile == null) {
            return;
        }
        final boolean switchedOff = isSwitchedOff(this);
        tile.setLabel(getString(label()));
        tile.setIcon(Icon.createWithResource(this, icon(switchedOff)));
        tile.setState(switchedOff ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        if (SdkUtils.isAtLeastAndroid10()) {
            tile.setSubtitle(subtitle(this, switchedOff, highlightedIsOn(), endTime(this),
                System.currentTimeMillis()));
        }
        tile.updateTile();
    }

    /**
     * @return "On" or "Off" as the tile's label reads it, or "Until 18:00" while an end time is
     * set: "All alarms · On" is normal, "Mute · Off" is normal
     */
    @NonNull
    static String subtitle(@NonNull Context context, boolean switchedOff, boolean highlightedIsOn,
            long end, long now) {
        if (!switchedOff) {
            return context.getString(highlightedIsOn ? R.string.quiet_tile_off : R.string.quiet_tile_on);
        }
        if (end == GlobalMuteController.FOREVER) {
            return context.getString(highlightedIsOn ? R.string.quiet_tile_on : R.string.quiet_tile_off);
        }
        return context.getString(R.string.quiet_tile_until,
            QuietTimeAppWidgetProvider.endLabel(context, end, now));
    }

    /**
     * Asks the system to show the state as it is now on both tiles, after a change in Settings, the
     * top bar or the widget and at the end of an "Off until". Does nothing for a tile the user
     * has not added.
     */
    public static void refreshAll(@NonNull Context context) {
        for (Class<?> tile : new Class<?>[]{AllAlarmsTileService.class, MuteTileService.class}) {
            try {
                TileService.requestListeningState(context, new ComponentName(context, tile));
            } catch (RuntimeException e) {
                LogUtils.e("QuietTileService: could not refresh " + tile.getSimpleName(), e);
            }
        }
    }
}
