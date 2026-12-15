// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.ringtone;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.net.Uri;
import android.os.Looper;

import androidx.media3.common.PlaybackException;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.utils.RingtoneUtils;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileOutputStream;

/**
 * #100: a sound that opens but can't be decoded plays the fallback sound instead of silence,
 * once: if the fallback fails too, it isn't tried again and again.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class RingtonePlayerErrorTest {

    private final Context mContext = ApplicationProvider.getApplicationContext();
    private RingtonePlayer mPlayer;

    @After
    public void tearDown() {
        if (mPlayer != null) {
            mPlayer.stop();
            mPlayer.stopListeningToPreferences();
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private static PlaybackException decodingError() {
        return new PlaybackException("can't decode", null, PlaybackException.ERROR_CODE_DECODING_FAILED);
    }

    @Test
    public void anUnplayableSoundFallsBackOnceToTheDefaultSound() throws Exception {
        // Readable, so play() takes it, but no audio inside.
        final File broken = new File(mContext.getCacheDir(), "broken.mp3");
        try (FileOutputStream out = new FileOutputStream(broken)) {
            out.write(new byte[] {1, 2, 3, 4});
        }
        final Uri brokenUri = Uri.fromFile(broken);
        final Uri fallback = RingtoneUtils.getFallbackRingtoneUri(mContext);

        mPlayer = new RingtonePlayer(mContext);
        mPlayer.play(brokenUri, 0);
        assertEquals(brokenUri, mPlayer.getPlayingUri());

        assertTrue(mPlayer.onPlaybackError(decodingError()));
        assertEquals(fallback, mPlayer.getPlayingUri());

        // The fallback fails too: no loop.
        assertFalse(mPlayer.onPlaybackError(decodingError()));
        assertEquals(fallback, mPlayer.getPlayingUri());
    }

    @Test
    public void anErrorAfterStopDoesNothing() {
        mPlayer = new RingtonePlayer(mContext);
        assertFalse(mPlayer.onPlaybackError(decodingError()));
    }
}
