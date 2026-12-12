// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.tasklist;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;

import org.robolectric.Shadows;
import org.robolectric.shadows.ShadowPackageManager;

/** Installs a stand-in app that opens an intent, so the pop-up's buttons for it show. */
final class FakeApps {

    private FakeApps() {
    }

    static void canOpen(Context context, Intent intent, String pkg) {
        final ComponentName app = new ComponentName(pkg, pkg + ".Main");
        final ShadowPackageManager pm = Shadows.shadowOf(context.getPackageManager());
        pm.addActivityIfNotPresent(app);
        final IntentFilter filter = new IntentFilter(intent.getAction());
        filter.addCategory(Intent.CATEGORY_DEFAULT);
        if (intent.getType() != null) {
            try {
                filter.addDataType(intent.getType());
            } catch (IntentFilter.MalformedMimeTypeException e) {
                throw new IllegalArgumentException(e);
            }
        }
        if (intent.getData() != null && intent.getData().getScheme() != null) {
            filter.addDataScheme(intent.getData().getScheme());
        }
        pm.addIntentFilterForActivity(app, filter);
    }
}
