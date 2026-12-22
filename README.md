<p align="center">
  <img src=".github/ymusic.png" alt="YMusic logo" width="112" height="112">
</p>

A music player for Android phones, tablets, Android TV and Android Auto. Stream from YouTube and YouTube Music, play local files, and download music for offline listening.

This is a personal, Android-only fork of [YMusic V4](https://github.com/ymusic-io/YMusicV4), last synced with upstream 4.0.29. The desktop and iOS apps, ymix rooms, ymusic accounts, the in-app updater and crash reporting are not part of this fork.

## Features

- Browse YouTube Music, playlists, and your signed-in library.
- Like or unlike tracks from the phone or Android Auto.
- Listen to live radio stations, managed on your own sync server.
- Control playback through Android Auto and cast audio to Google Cast speakers.
- Skip sponsored segments with SponsorBlock.
- Adjust audio buffering and manage offline downloads.
- Open a reorganized YouTube Music Home with favorites and mixes first.

Automatic crash reporting and anonymous usage statistics are removed.

Download builds from [Releases](https://github.com/peixotorms/app-ymusic/releases).

See the [changelog](CHANGELOG.md) for dated changes, [build instructions](BUILDING.md) for development, and the [fork maintenance guide](UPSTREAM_MERGING.md) before merging upstream updates.

</details>

## License

[GPL-3.0](LICENSE), except `kmpCommon/` and `kmpHttp/`, which use [Apache-2.0](kmpCommon/LICENSE) ([HTTP library license](kmpHttp/LICENSE)).
