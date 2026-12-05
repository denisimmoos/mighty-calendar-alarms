// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;

import androidx.test.core.app.ApplicationProvider;

import org.junit.Test;

import java.io.File;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * The launcher shows the adaptive icon on every screen density. With minSdk 26 the build drops
 * the "-v26" from mipmap-anydpi-v26, and a density PNG then wins over it: the launcher showed a
 * tiny placeholder (issue #20 regression in v0.10.3-beta).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class LauncherIconTest {

    private static void assertAdaptive(int id) {
        final Context context = ApplicationProvider.getApplicationContext();
        final Drawable icon = context.getDrawable(id);
        assertTrue("not the adaptive icon: " + icon, icon instanceof AdaptiveIconDrawable);
    }

    @Test
    @Config(qualifiers = "mdpi")
    public void launcherIconIsAdaptiveOnMdpi() {
        assertAdaptive(R.mipmap.ic_launcher);
        assertAdaptive(R.mipmap.ic_launcher_round);
    }

    @Test
    @Config(qualifiers = "xxhdpi")
    public void launcherIconIsAdaptiveOnXxhdpi() {
        assertAdaptive(R.mipmap.ic_launcher);
        assertAdaptive(R.mipmap.ic_launcher_round);
    }

    @Test
    @Config(qualifiers = "xxxhdpi")
    public void launcherIconIsAdaptiveOnXxxhdpi() {
        assertAdaptive(R.mipmap.ic_launcher);
        assertAdaptive(R.mipmap.ic_launcher_round);
    }

    /**
     * Robolectric picks the adaptive icon even when a phone doesn't, so the build must not have
     * anything else to pick: no density images of the launcher icon in any source set.
     */
    @Test
    public void noDensityImagesOfTheLauncherIcon() {
        File src = new File("src");
        if (!src.isDirectory()) {
            src = new File("app/src");
        }
        assertTrue("source folder not found", src.isDirectory());
        final StringBuilder found = new StringBuilder();
        for (File sourceSet : src.listFiles()) {
            final File[] folders = new File(sourceSet, "res").listFiles((dir, name) -> name.startsWith("mipmap"));
            if (folders == null) {
                continue;
            }
            for (File folder : folders) {
                final File[] icons = folder.listFiles((dir, name) -> name.startsWith("ic_launcher")
                    && !name.endsWith(".xml"));
                if (icons != null) {
                    for (File icon : icons) {
                        found.append(icon.getPath()).append(' ');
                    }
                }
            }
        }
        assertTrue("density images hide the adaptive launcher icon: " + found, found.length() == 0);
    }

    @Test
    public void manifestUsesTheLauncherIcon() {
        final Context context = ApplicationProvider.getApplicationContext();
        assertTrue(context.getApplicationInfo().icon == R.mipmap.ic_launcher);
    }
}
