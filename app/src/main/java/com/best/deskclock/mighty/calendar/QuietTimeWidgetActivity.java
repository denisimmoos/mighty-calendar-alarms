// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.service.quicksettings.TileService;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.IntentCompat;

import com.best.deskclock.R;
import com.best.deskclock.tiles.AllAlarmsTileService;
import com.best.deskclock.tiles.MuteTileService;
import com.best.deskclock.widgets.QuietTimeAppWidgetProvider;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * The "Off until" sheet of the Quiet time widget, over the home screen. From a button's time
 * line it opens for that button; from the launcher's long-press menu ("Widget settings", Android
 * 12+) it first asks which one. A long press on the All alarms or Mute Quick Settings tile opens
 * the sheet for that tile (#110).
 */
public class QuietTimeWidgetActivity extends AppCompatActivity {

    /** {@code true}: Global mute, {@code false}: Global off. Missing: ask. */
    @VisibleForTesting
    static final String EXTRA_MUTE = "mute";

    private CalendarPauseSheet mSheet;
    /** "Global mute or Global off?" when the launcher's "Widget settings" opens the activity. */
    private androidx.appcompat.app.AlertDialog mChooser;

    /** @return opens the sheet for Global mute or Global off */
    public static PendingIntent pendingIntent(Context context, boolean mute) {
        final Intent intent = new Intent(context, QuietTimeWidgetActivity.class)
            .putExtra(EXTRA_MUTE, mute)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        return PendingIntent.getActivity(context, mute ? 1 : 2, intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final Intent intent = getIntent();
        if (AppWidgetManager.ACTION_APPWIDGET_CONFIGURE.equals(intent.getAction())) {
            // Reconfiguring keeps the widget whatever is chosen.
            setResult(RESULT_OK, new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)));
        }
        if (savedInstanceState != null) {
            // The sheet doesn't survive a rotation; close instead of showing nothing.
            finish();
            return;
        }
        final Boolean tileMute = tileMute(intent);
        if (intent.hasExtra(EXTRA_MUTE)) {
            showSheet(intent.getBooleanExtra(EXTRA_MUTE, true));
        } else if (tileMute != null) {
            showSheet(tileMute);
        } else {
            mChooser = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.quiet_time_title)
                .setItems(new CharSequence[]{getString(R.string.mighty_global_mute_title),
                    getString(R.string.global_off_title)}, (d, which) -> showSheet(which == 0))
                .setOnCancelListener(d -> finish())
                .show();
        }
    }

    /**
     * A long press on a Quick Settings tile opens this activity (#110) with the tile's component.
     *
     * @return {@code true} for the Mute tile, {@code false} for the All alarms tile, {@code null}
     * if the intent is not from a tile
     */
    @VisibleForTesting
    @Nullable
    static Boolean tileMute(Intent intent) {
        if (!TileService.ACTION_QS_TILE_PREFERENCES.equals(intent.getAction())) {
            return null;
        }
        final ComponentName tile = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_COMPONENT_NAME,
            ComponentName.class);
        if (tile == null) {
            return null;
        }
        if (MuteTileService.class.getName().equals(tile.getClassName())) {
            return true;
        }
        return AllAlarmsTileService.class.getName().equals(tile.getClassName()) ? false : null;
    }

    private void showSheet(boolean mute) {
        mSheet = CalendarPauseSheet.showGlobal(this, getSupportFragmentManager(), mute,
            () -> QuietTimeAppWidgetProvider.refreshAfterChange(this));
        mSheet.getDialog().setOnDismissListener(d -> finish());
    }

    @Override
    protected void onDestroy() {
        // A rotation destroys the activity with its windows: close them, as NextAlarmMenuActivity
        // does, instead of leaking them.
        if (mChooser != null) {
            mChooser.setOnCancelListener(null);
            mChooser.dismiss();
        }
        if (mSheet != null) {
            mSheet.getDialog().setOnDismissListener(null);
            mSheet.getDialog().dismiss();
        }
        super.onDestroy();
    }

    @VisibleForTesting
    CalendarPauseSheet getSheet() {
        return mSheet;
    }
}
