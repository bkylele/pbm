> [!IMPORTANT]
> **This project is completely AI generated.** AI agents wrote all of its code, tests and documents,
> following a person's instructions. Keep that in mind before you rely on it or learn from it.

<p align="center">
<img src="docs/icon.svg" width="160" alt="PBM's icon: a round pink creature with cat ears, wearing headphones">
</p>

<h1 align="center">PBM</h1>

A music player for the songs on your Android phone. Pick a folder and play it: no account, no
ads, and no permission to use the internet.

Its design takes ideas from Spotify, YouTube Music, Booming Music, RiPlay and
[other apps](#design-references).

<p>
<img src="docs/screenshots/library.png" width="200" alt="Songs">
<img src="docs/screenshots/library_albums.png" width="200" alt="Albums">
<img src="docs/screenshots/now_playing.png" width="200" alt="Now Playing">
<img src="docs/screenshots/queue.png" width="200" alt="The queue">
</p>

## Features

**Your library**
- Songs, albums, artists and favorites from any folder, found again in seconds after a change.
- Search that takes no notice of accents, sorting in every direction, and an alphabet to jump by.
- Covers from the folder or from the files, artist pages with everything someone appears on, and
  selecting songs to play, queue or favorite them together.

**Playback**
- Crossfade, volume leveling (ReplayGain), a ten-band equalizer, and gapless albums.
- A queue you can see and rearrange, with what you have heard and what comes next.
- Lyrics from `.lrc` files and tags, in time with the music.
- Your place, the queue and shuffle are still there when you come back.

**Look and feel**
- [Player styles](docs/screenshots/player_styles.png): spinning records, cassettes, card decks,
  waveforms and more, each picked separately with a live preview.
- Gestures for everything, and you choose what each one does.
- Layouts for landscape, foldables half open on a table, and unfolded screens with the queue
  beside the player.
- Colors from your wallpaper and from the cover, light and dark.

**Everywhere else**
- Android Auto and voice requests ("play Parachutes on PBM").
- A home-screen widget from two cells up to most of the screen.
- Notification, lock screen, headset and Bluetooth controls.
- Backup of settings and favorites to a file.

The [user guide](docs/guide.md) describes all of it.

<p>
<img src="docs/screenshots/now_playing_split.png" width="300" alt="Player and queue side by side on an unfolded phone">
<img src="docs/screenshots/now_playing_lyrics.png" width="160" alt="Lyrics">
<img src="docs/screenshots/player_style_settings.png" width="160" alt="Choosing a player style">
<img src="docs/screenshots/artist.png" width="160" alt="An artist's page">
</p>

## Install

PBM runs on Android 8.0 and newer.

1. On your phone, download the APK of the [latest release](https://github.com/bkylele/pbm/releases/latest)
   and open it. Android asks once whether your browser or files app may install apps.
2. Open PBM and choose your music folder. It reads MP3, FLAC, Ogg, Opus, M4A and what else
   your phone can play.

New releases install over the old one and keep your settings, queue and favorites.

## Build it yourself

You need JDK 17 or newer and the Android SDK (Android Studio brings both), or
[Nix](https://nixos.org): `nix develop` opens a shell with everything in it.

```sh
./gradlew installDebug           # build PBM and install it on a connected phone
./gradlew testDebugUnitTest      # run the tests, no phone needed
```

More about [builds, versions and releases](docs/releasing.md).

## Contributing

[todo.md](todo.md) lists what is planned and where in the code to start.
[AGENTS.md](AGENTS.md) explains how the code is built up, its rules and its tests, for people as
much as for coding agents.

## Design references

PBM's design borrows from other music apps. Only the ideas: no code or artwork of theirs is in it, and
none of them has anything to do with this project.

| App | What PBM took from it |
| --- | --- |
| **Spotify** | The floating mini player, the layout of Now Playing, the crossfade settings, and that Previous goes back to what you heard |
| **YouTube Music** | The shuffle and play buttons above a list, the background in the cover's color, and player and queue side by side on unfolded phones |
| **YouTube** | The player split at the fold when a phone stands half open |
| **Booming Music** | Material You colors, and different styles for the player |
| **Retro Music Player** | More of those styles: squiggly and waveform seek bars, the carousel |
| **RiPlay** | The overall look, as one of the first references |
| **Vinylage** | The turntable, with a tonearm that follows the song |
| **SoundCloud** | The waveform as a seek bar |
| **Apple's Cover Flow** | The skip animation of the same name |

The wavy and changing cover shapes follow Google's Material 3 Expressive.

## Built with

[Jetpack Compose](https://developer.android.com/compose),
[Media3](https://developer.android.com/media/media3) and [Coil](https://coil-kt.github.io/coil/).
