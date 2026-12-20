// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.mighty.calendar;

import android.content.ContentResolver;
import android.net.Uri;
import android.os.Bundle;

import androidx.annotation.VisibleForTesting;
import androidx.appcompat.app.AppCompatActivity;

import com.best.deskclock.R;
import com.best.deskclock.uicomponents.toast.CustomToast;

/**
 * Opens a .mca profile file tapped in a file manager (#116), or an attachment whose name ends in
 * .mca (#123: files of unknown type don't offer MCA any more): asks
 * "Import profile …?", then imports it as Settings > Backup, Restore & Import does. Shows
 * only its dialogs over the app that opened the file, and closes when they are done.
 *
 * <p>It has no label of its own, so "Open with" shows the app's name: "MCA", or "MCA Debug" for
 * the debug build, when both are installed.</p>
 */
public final class ProfileImportActivity extends AppCompatActivity {

    private final ProfileShareUi mImport = new ProfileShareUi(this);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            // Recreated: the dialogs are gone, the file was handled or left alone.
            finish();
            return;
        }
        final Uri uri = getIntent().getData();
        if (!isReadable(uri)) {
            CustomToast.show(this, getString(R.string.profile_import_unreadable));
            finish();
            return;
        }
        mImport.importFromOutside(uri, this::finish);
    }

    /**
     * @return {@code true} for a file handed over by another app; raw file paths are not read, so
     * no other app can point MCA at one of its own files
     */
    @VisibleForTesting
    static boolean isReadable(Uri uri) {
        return uri != null && ContentResolver.SCHEME_CONTENT.equals(uri.getScheme());
    }
}
