/*
 * Copyright (C) 2008 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package com.best.deskclock.base;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.PowerManager;

import java.util.EnumMap;
import java.util.Map;

/**
 * Utility class to hold wake lock in app.
 */
public class AlarmAlertWakeLock {

    private static final String TAG = "com.best.deskclock:AlarmAlertWakeLock";

    /** What rings. Each has its own lock, so one that stops leaves the other awake (#127). */
    public enum Owner {
        ALARM, TIMER
    }

    /** The locks held now; changed on the main thread only. */
    private static final Map<Owner, PowerManager.WakeLock> sCpuWakeLocks = new EnumMap<>(Owner.class);

    public static PowerManager.WakeLock createPartialWakeLock(Context context) {
        PowerManager pm = context.getApplicationContext().getSystemService(PowerManager.class);
        return pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, TAG);
    }

    @SuppressLint("WakelockTimeout")
    public static void acquireCpuWakeLock(Context context, Owner owner) {
        if (sCpuWakeLocks.containsKey(owner)) {
            return;
        }

        final PowerManager.WakeLock lock = createPartialWakeLock(context);
        lock.acquire();
        sCpuWakeLocks.put(owner, lock);
    }

    public static void releaseCpuLock(Owner owner) {
        final PowerManager.WakeLock lock = sCpuWakeLocks.remove(owner);
        if (lock != null && lock.isHeld()) {
            lock.release();
        }
    }
}
