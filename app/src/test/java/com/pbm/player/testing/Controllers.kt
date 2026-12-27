package com.pbm.player.testing

import android.content.Context
import android.os.Bundle
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import com.google.common.util.concurrent.ListenableFuture
import com.pbm.player.playback.PlaybackService
import org.robolectric.android.controller.ServiceController

/** The running service's session, asked for the way PBM's own screens do. */
internal fun ServiceController<PlaybackService>.ownSession(): MediaSession {
    val context: Context = get()
    val pbm = MediaSession.ControllerInfo.createTestOnlyControllerInfo(context.packageName, 0, 0, 0, 0, true, Bundle.EMPTY, true)
    return checkNotNull(get().onGetSession(pbm))
}

/** Connects a controller the way Media3's notification manager does. The test releases it. */
internal fun connectNotificationController(context: Context, session: MediaSession): ListenableFuture<MediaController> {
    val controller = MediaController.Builder(context, session.token)
        .setConnectionHints(Bundle().apply { putBoolean(MediaController.KEY_MEDIA_NOTIFICATION_CONTROLLER_FLAG, true) })
        .buildAsync()
    waitUntil(PLAYER_STEP) { controller.isDone }
    return controller
}
