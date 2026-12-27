package com.pbm.player.ui.settings

import androidx.annotation.StringRes
import com.pbm.player.R
import com.pbm.player.ui.player.GesturePlace
import com.pbm.player.ui.player.PlayerGestureAction
import com.pbm.player.ui.player.PlayerGestures

/** One gesture that can be set: the name it is saved under, its [title] on the settings page, and its field. */
internal class GestureSetting(
    val key: String,
    @StringRes val title: Int,
    val place: GesturePlace,
    val get: (PlayerGestures) -> PlayerGestureAction,
    val set: (PlayerGestures, PlayerGestureAction) -> PlayerGestures,
)

/** Every gesture, in the order of the settings page. Saving, loading and the page all go by this list. */
internal val GestureSettings = listOf(
    GestureSetting("artwork_tap", R.string.gesture_artwork_tap, GesturePlace.NowPlaying,
        { it.artworkTap }, { g, a -> g.copy(artworkTap = a) }),
    GestureSetting("artwork_double_tap", R.string.gesture_artwork_double_tap, GesturePlace.NowPlaying,
        { it.artworkDoubleTap }, { g, a -> g.copy(artworkDoubleTap = a) }),
    GestureSetting("artwork_long_press", R.string.gesture_artwork_long_press, GesturePlace.NowPlaying,
        { it.artworkLongPress }, { g, a -> g.copy(artworkLongPress = a) }),
    GestureSetting("artwork_swipe_left", R.string.gesture_artwork_swipe_left, GesturePlace.NowPlaying,
        { it.artworkSwipeLeft }, { g, a -> g.copy(artworkSwipeLeft = a) }),
    GestureSetting("artwork_swipe_right", R.string.gesture_artwork_swipe_right, GesturePlace.NowPlaying,
        { it.artworkSwipeRight }, { g, a -> g.copy(artworkSwipeRight = a) }),
    GestureSetting("now_playing_swipe_down", R.string.gesture_now_playing_swipe_down, GesturePlace.NowPlaying,
        { it.nowPlayingSwipeDown }, { g, a -> g.copy(nowPlayingSwipeDown = a) }),
    GestureSetting("mini_swipe_left", R.string.gesture_mini_swipe_left, GesturePlace.MiniPlayer,
        { it.miniPlayerSwipeLeft }, { g, a -> g.copy(miniPlayerSwipeLeft = a) }),
    GestureSetting("mini_swipe_right", R.string.gesture_mini_swipe_right, GesturePlace.MiniPlayer,
        { it.miniPlayerSwipeRight }, { g, a -> g.copy(miniPlayerSwipeRight = a) }),
    GestureSetting("mini_swipe_up", R.string.gesture_mini_swipe_up, GesturePlace.MiniPlayer,
        { it.miniPlayerSwipeUp }, { g, a -> g.copy(miniPlayerSwipeUp = a) }),
    GestureSetting("list_swipe_left", R.string.gesture_list_swipe_left, GesturePlace.SongRow,
        { it.listSwipeLeft }, { g, a -> g.copy(listSwipeLeft = a) }),
    GestureSetting("list_swipe_right", R.string.gesture_list_swipe_right, GesturePlace.SongRow,
        { it.listSwipeRight }, { g, a -> g.copy(listSwipeRight = a) }),
    GestureSetting("queue_swipe_left", R.string.gesture_queue_swipe_left, GesturePlace.QueueRow,
        { it.queueSwipeLeft }, { g, a -> g.copy(queueSwipeLeft = a) }),
    GestureSetting("queue_swipe_right", R.string.gesture_queue_swipe_right, GesturePlace.QueueRow,
        { it.queueSwipeRight }, { g, a -> g.copy(queueSwipeRight = a) }),
)
