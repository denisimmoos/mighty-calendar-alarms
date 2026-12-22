// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.ringtone;

/** Lets the test application wait for {@link SoundImport}. */
public final class SoundImportTestHooks {

    private SoundImportTestHooks() {
    }

    public static int running() {
        return SoundImport.runningForTest();
    }
}
