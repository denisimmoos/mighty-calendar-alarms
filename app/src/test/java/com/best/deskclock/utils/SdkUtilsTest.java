// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.utils;

import static org.junit.Assert.assertEquals;

import android.os.Build;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/**
 * The version checks agree with {@code Build.VERSION.SDK_INT} on every Android the app runs on,
 * so raw checks can be replaced by them without a change (#95).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {26, 30, 31, 32, 33, 34, 35, 36, 37})
public class SdkUtilsTest {

    @Test
    public void checksMatchTheRunningVersion() {
        final int sdk = Build.VERSION.SDK_INT;
        assertEquals(sdk < Build.VERSION_CODES.S, SdkUtils.isBeforeAndroid12());
        assertEquals(sdk >= Build.VERSION_CODES.S, SdkUtils.isAtLeastAndroid12());
        assertEquals(sdk >= Build.VERSION_CODES.TIRAMISU, SdkUtils.isAtLeastAndroid13());
        assertEquals(sdk >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE, SdkUtils.isAtLeastAndroid14());
        assertEquals(sdk >= Build.VERSION_CODES.VANILLA_ICE_CREAM, SdkUtils.isAtLeastAndroid15());
        assertEquals(sdk >= SdkUtils.ANDROID_17, SdkUtils.isAtLeastAndroid17());
        assertEquals(sdk == 31 || sdk == 32, SdkUtils.isAndroid12Only());
    }
}
