// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.tiles;

import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.content.res.AppCompatResources;

import com.best.deskclock.R;
import com.best.deskclock.mighty.mute.GlobalMuteController;
import com.best.deskclock.utils.LogUtils;
import com.best.deskclock.utils.SdkUtils;
import com.best.deskclock.widgets.QuietTimeAppWidgetProvider;

/**
 * A quick-settings tile for one of the switches in the top bar of the Calendar tab (#110): "All
 * alarms" (Global off) or "Mute" (Global mute). A tap switches it off or on without an end; a long
 * press opens the "Off until" sheet (see {@code QuietTimeWidgetActivity}). A tile is highlighted
 * when it reads "On": MCA Alarms while the alarms ring, MCA Mute while muted; grey reads "Off". The
 * state is the one of Settings &gt; Quiet time, the top bar and the Quiet time widget;
 * {@link #refreshAll} keeps the tiles in step with them.
 */
public abstract class QuietTileService extends TileService {

    /** @return whether the Quiet time switch is on now: Global off (MCA Alarms) or Global mute */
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
     * @return {@code true} if the tile reads "On" while its switch is on (Mute: muted is "MCA Mute
     * · On"), {@code false} if it reads "Off" then (MCA Alarms: Global off is "MCA Alarms · Off")
     */
    protected abstract boolean onWhenSwitchedOff();

    @Override
    public void onTileAdded() {
        super.onTileAdded();
        updateTile(getQsTile());
    }

    @Override
    public void onClick() {
        super.onClick();
        if (isLocked()) {
            // Locked phone: unlock first, so a tap in a pocket or by someone else can't switch
            // all alarms off or mute them.
            unlockAndRun(this::switchOver);
            return;
        }
        switchOver();
    }

    /** Switches over and lets the widget, the other tile and the next alarm follow. */
    @VisibleForTesting
    void switchOver() {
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
        final boolean on = switchedOff == onWhenSwitchedOff();
        tile.setLabel(getString(label()));
        tile.setIcon(tileIcon(this, icon(switchedOff)));
        // Highlighted (the system's accent, blue) reads "On", grey reads "Off".
        tile.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        if (SdkUtils.isAtLeastAndroid10()) {
            final long end = switchedOff ? endTime(this) : GlobalMuteController.FOREVER;
            tile.setSubtitle(subtitle(this, on, end, System.currentTimeMillis()));
        }
        tile.updateTile();
    }

    /**
     * @return "On" or "Off", or with an end time "Until 18:00" (muted until) or "Off until 18:00"
     * (alarms off until): "MCA Alarms · On" and "MCA Mute · Off" are normal
     */
    @NonNull
    static String subtitle(@NonNull Context context, boolean on, long end, long now) {
        if (end == GlobalMuteController.FOREVER) {
            return context.getString(on ? R.string.quiet_tile_on : R.string.quiet_tile_off);
        }
        return context.getString(on ? R.string.quiet_tile_until : R.string.quiet_tile_off_until,
            QuietTimeAppWidgetProvider.endLabel(context, end, now));
    }

    /**
     * @return the symbol as a picture, not as a resource number: right after an update the system
     * can still hold the old version's resources, and since numbers moved when a new symbol was
     * added, a blue "On" tile showed the crossed-out bell
     */
    @NonNull
    static Icon tileIcon(@NonNull Context context, @DrawableRes int res) {
        final Drawable drawable = AppCompatResources.getDrawable(context, res);
        if (drawable == null) {
            return Icon.createWithResource(context, res);
        }
        final int size = Math.round(24 * context.getResources().getDisplayMetrics().density);
        final Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        drawable.setBounds(0, 0, size, size);
        drawable.draw(new Canvas(bitmap));
        return Icon.createWithBitmap(bitmap);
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
