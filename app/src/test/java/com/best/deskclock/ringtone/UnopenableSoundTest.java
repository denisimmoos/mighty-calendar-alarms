// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.ringtone;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.content.Context;
import android.media.MediaPlayer;
import android.net.Uri;

import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.utils.RingtoneUtils;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowMediaPlayer;
import org.robolectric.shadows.util.DataSource;

/**
 * Issue #141: a sound without an address (system alarm sound "None") or one that can't be opened,
 * whatever the error, is skipped, and the replacement sound plays.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class UnopenableSoundTest {

    private static final Uri BROKEN = Uri.parse("content://media/external/audio/media/1");

    private final Context mContext = ApplicationProvider.getApplicationContext();
    private final Uri mFallback = RingtoneUtils.getFallbackRingtoneUri(mContext);

    @Before
    public void setUp() {
        ShadowMediaPlayer.addMediaInfo(DataSource.toDataSource(mContext, mFallback),
            new ShadowMediaPlayer.MediaInfo(4000, 0));
    }

    private void assertPlaysTheFallback(Uri sound) {
        final MediaPlayer player = RingtoneUtils.createPreparedMediaPlayer(mContext, sound, mFallback);
        assertNotNull(player);
        assertEquals(mFallback, Shadows.shadowOf(player).getSourceUri());
        player.release();
    }

    @Test
    public void aSoundWithoutAnAddressIsSkipped() {
        assertPlaysTheFallback(null);
    }

    @Test
    public void aSoundThatMayNotBeReadIsSkipped() {
        ShadowMediaPlayer.addException(DataSource.toDataSource(mContext, BROKEN),
            new SecurityException("no permission"));
        assertPlaysTheFallback(BROKEN);
    }

    @Test
    public void aSoundWithABrokenAddressIsSkipped() {
        ShadowMediaPlayer.addException(DataSource.toDataSource(mContext, BROKEN),
            new IllegalArgumentException("broken"));
        assertPlaysTheFallback(BROKEN);
    }

    /** "Stop at the end of the sound" counts the replacement sound, not 0 seconds. */
    @Test
    public void theLengthOfAnUnopenableSoundIsThatOfTheFallback() {
        assertEquals(4000, RingtoneUtils.getRingtoneDuration(mContext, null));
    }
}
