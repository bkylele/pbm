package com.pbm.player.playback.sound

import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect

/** Tells the phone's (or another app's) equalizer about PBM's sound, so that it can change it. */
internal fun Context.announceAudioSession(sessionId: Int, isOpen: Boolean) {
    val action = if (isOpen) AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION else AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION
    sendBroadcast(effectsIntent(action, sessionId))
}

/** Opens the phone's own equalizer. It has to be started for a result, or it won't know for whom. */
internal fun Context.systemEffectsPanel(sessionId: Int): Intent? =
    effectsIntent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL, sessionId)
        .takeIf { it.resolveActivity(packageManager) != null }

private fun Context.effectsIntent(action: String, sessionId: Int) = Intent(action)
    .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
    .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
    .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
