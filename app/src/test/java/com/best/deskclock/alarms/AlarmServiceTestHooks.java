// SPDX-License-Identifier: GPL-3.0-only
package com.best.deskclock.alarms;

import java.util.concurrent.TimeUnit;

/** Lets tests outside this package wait for the decisions before an alarm rings. */
public final class AlarmServiceTestHooks {

    private AlarmServiceTestHooks() {
    }

    /** Waits until every queued decision of {@link AlarmService} has run. */
    public static void awaitFireDecisions() throws Exception {
        AlarmService.FIRE_DECISIONS.submit(() -> { }).get(10, TimeUnit.SECONDS);
    }
}
