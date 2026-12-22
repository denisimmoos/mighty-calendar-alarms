// SPDX-License-Identifier: GPL-3.0-only

package com.best.deskclock.timer;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.VibrationAttributes;
import android.os.Vibrator;

import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.test.core.app.ApplicationProvider;

import com.best.deskclock.DeskClockApplication;
import com.best.deskclock.data.DataModel;
import com.best.deskclock.settings.PreferencesKeys;
import com.best.deskclock.utils.RingtoneUtils;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowMediaPlayer;
import org.robolectric.shadows.ShadowVibrator;
import org.robolectric.shadows.util.DataSource;
import org.robolectric.util.ReflectionHelpers;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;

/**
 * The sound and the vibration of an expired timer: the chosen sound loops as an alarm until the
 * timer is stopped, a silent timer may still vibrate, and stopping ends both, with either player.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class TimerKlaxonTest {

    private static final Uri SOUND = Uri.parse("content://media/internal/audio/media/12");

    private final Application mContext = ApplicationProvider.getApplicationContext();
    private final SharedPreferences mPrefs = DeskClockApplication.getDefaultSharedPreferences(mContext);
    private final List<MediaPlayer> mPlayers = new CopyOnWriteArrayList<>();
    private final ShadowVibrator mVibrator = Shadows.shadowOf(mContext.getSystemService(Vibrator.class));
    private Uri mSoundBefore;

    @Before
    public void setUp() {
        mSoundBefore = DataModel.getDataModel().getTimerRingtoneUri();
        ShadowMediaPlayer.addMediaInfo(DataSource.toDataSource(mContext, SOUND),
            new ShadowMediaPlayer.MediaInfo(1000, 0));
        ShadowMediaPlayer.setCreateListener((player, shadow) -> mPlayers.add(player));
        DataModel.getDataModel().setTimerRingtoneUri(SOUND);
        mPrefs.edit().putBoolean(PreferencesKeys.KEY_TIMER_VIBRATE, true).commit();
    }

    @After
    public void tearDown() throws Exception {
        TimerKlaxon.stop();
        awaitPlayer();
        TimerKlaxon.deactivateRingtonePlayback();
        ShadowMediaPlayer.setCreateListener(null);
        DataModel.getDataModel().setTimerRingtoneUri(mSoundBefore);
    }

    private static Object field(String name) {
        final Object klaxon = ReflectionHelpers.getStaticField(TimerKlaxon.class, "sInstance");
        return klaxon == null ? null : ReflectionHelpers.getField(klaxon, name);
    }

    /** The normal player works on its own thread. */
    private static void awaitPlayer() throws Exception {
        final Object player = field("mAsyncRingtonePlayer");
        if (player != null) {
            final ExecutorService executor = ReflectionHelpers.getField(player, "mExecutor");
            executor.submit(() -> { }).get();
        }
    }

    @Test
    public void theChosenSoundLoopsAsAnAlarmUntilStopped() throws Exception {
        TimerKlaxon.start();
        awaitPlayer();
        assertEquals(1, mPlayers.size());
        final MediaPlayer player = mPlayers.get(0);
        assertEquals(SOUND, Shadows.shadowOf(player).getSourceUri());
        assertTrue(player.isPlaying());
        assertTrue(player.isLooping());
        assertEquals("not heard as an alarm", AudioAttributes.USAGE_ALARM,
            Shadows.shadowOf(mContext.getSystemService(AudioManager.class)).getLastAudioFocusRequest()
                .audioFocusRequest.getAudioAttributes().getUsage());

        TimerKlaxon.stop();
        awaitPlayer();
        assertEquals(ShadowMediaPlayer.State.END, Shadows.shadowOf(player).getState());
    }

    @Test
    public void theVibrationRepeatsAsAnAlarmUntilStopped() {
        TimerKlaxon.start();
        assertTrue(mVibrator.isVibrating());
        assertArrayEquals(new long[]{500, 500}, mVibrator.getPattern());
        assertEquals("does not repeat", 0, mVibrator.getRepeat());
        assertEquals(VibrationAttributes.USAGE_ALARM,
            ((VibrationAttributes) mVibrator.getVibrationAttributesFromLastVibration()).getUsage());

        TimerKlaxon.stop();
        assertTrue(mVibrator.isCancelled());
        assertFalse(mVibrator.isVibrating());
    }

    @Test
    public void vibrationOffLeavesOnlyTheSound() throws Exception {
        mPrefs.edit().putBoolean(PreferencesKeys.KEY_TIMER_VIBRATE, false).commit();
        TimerKlaxon.start();
        awaitPlayer();
        assertFalse(mVibrator.isVibrating());
        assertTrue(mPlayers.get(0).isPlaying());
    }

    @Test
    public void aSilentTimerOnlyVibrates() throws Exception {
        DataModel.getDataModel().setTimerRingtoneUri(RingtoneUtils.RINGTONE_SILENT);
        TimerKlaxon.start();
        awaitPlayer();
        assertTrue(mPlayers.isEmpty());
        assertTrue(mVibrator.isVibrating());
    }

    /** A second expired timer starts the sound again; the first player must not go on forever. */
    @Test
    public void startingTwiceLeavesOnePlayer() throws Exception {
        TimerKlaxon.start();
        TimerKlaxon.start();
        awaitPlayer();
        assertEquals(2, mPlayers.size());
        assertEquals(ShadowMediaPlayer.State.END, Shadows.shadowOf(mPlayers.get(0)).getState());
        assertTrue(mPlayers.get(1).isPlaying());
    }

    @Test
    public void advancedPlaybackLoopsAsAnAlarmUntilStopped() {
        mPrefs.edit().putBoolean(PreferencesKeys.KEY_ADVANCED_AUDIO_PLAYBACK, true).commit();
        TimerKlaxon.start();
        assertTrue("both players ring", mPlayers.isEmpty());
        final Object ringtonePlayer = field("mRingtonePlayer");
        final ExoPlayer exoPlayer = ReflectionHelpers.getField(ringtonePlayer, "mExoPlayer");
        assertNotNull(exoPlayer);
        assertEquals(C.USAGE_ALARM, exoPlayer.getAudioAttributes().usage);
        assertEquals(Player.REPEAT_MODE_ONE, exoPlayer.getRepeatMode());
        assertEquals(1, exoPlayer.getMediaItemCount());

        TimerKlaxon.stop();
        assertNull(ReflectionHelpers.getField(ringtonePlayer, "mExoPlayer"));
    }
}
