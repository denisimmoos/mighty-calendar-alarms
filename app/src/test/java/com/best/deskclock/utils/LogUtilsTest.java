// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.utils;

import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLog;

import java.util.List;

/** A log line with text from outside, such as an address or a title, never crashes the app. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class LogUtilsTest {

    private static final String TAG = "LogUtilsTest";
    private final LogUtils.Logger mLogger = new LogUtils.Logger(TAG);

    @Before
    public void setUp() {
        ShadowLog.clear();
    }

    private static void assertLogged(String text) {
        final List<ShadowLog.LogItem> items = ShadowLog.getLogsForTag(TAG);
        assertTrue(items.toString(), items.stream().anyMatch(item -> item.msg.contains(text)));
    }

    @Test
    public void argumentsAreFilledIn() {
        mLogger.i("instance %d is %s", 7, "100%s");
        assertLogged("instance 7 is 100%s");
    }

    @Test
    public void aPercentSignWithoutArgumentsStaysAsItIs() {
        mLogger.i("content://media/a%20b%n%s");
        assertLogged("content://media/a%20b%n%s");
    }

    @Test
    public void aMessageThatDoesNotFitItsArgumentsIsStillLogged() {
        mLogger.w("50% done: %d", "text");
        assertLogged("50% done: %d [text]");
    }

    @Test
    public void aMessageWithAnErrorIsNeverAFormat() {
        mLogger.e("Can't play file%20name%s", new IllegalStateException("broken"));
        assertLogged("Can't play file%20name%s");
        assertLogged("broken");
    }
}
