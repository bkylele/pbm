package com.pbm.player.testing

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import androidx.media3.session.MediaSessionService
import com.pbm.player.playback.PlaybackService
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController

/**
 * Starts the real [PlaybackService] and makes `bindService` calls for it (such as a Media3
 * MediaController connecting) receive its binder. Robolectric doesn't route binding on its own.
 */
fun startBindablePlaybackService(app: Application): ServiceController<PlaybackService> {
    val service = Robolectric.buildService(PlaybackService::class.java).create()
    val component = ComponentName(app, PlaybackService::class.java)
    val binder = service.get().onBind(Intent(MediaSessionService.SERVICE_INTERFACE).setComponent(component))
    shadowOf(app).setComponentNameAndServiceForBindService(component, binder)
    return service
}
