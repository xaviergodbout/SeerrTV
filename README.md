[![x-g logo](https://github.com/user-attachments/assets/747c69e5-1165-48f2-b535-44608a8b7de1)](https://x-g.ca/)

# SeerrTV

> An Android TV app for browsing [Seerr](https://github.com/seerr-team/seerr) and requesting movies and series with the remote.

[![Download the latest APK](https://img.shields.io/badge/Download-latest_APK-222?style=for-the-badge)](../../releases/latest)

<img src="./docs/logo.png" alt="SeerrTV logo" width="200">

![SeerrTV home screen showing a featured series above a row of trending posters](./docs/screenshot.jpg)

## Browse and request

- Home follows the rows and order set up in Seerr. Sort **Movies** and **Series** or filter them by genre, and search for titles, people, and collections.
- Request a movie or only the seasons you want, in 4K where your server allows it.
- Look through a show's seasons before you request anything. Open an episode to read its full description and see its rating, air date, and length.
- Watch trailers without leaving the app. If one can't play there, you can open it in TizenTube or YouTube.
- Show all anime, only the big hits, or none while browsing, under **Settings**.
- Update from the TV: SeerrTV tells you when a new release is out, and can install it by itself.
- Follow your requests, and approve or decline them if you manage the server.
- Sign in with Plex, Jellyfin, Emby, a Seerr account, or an API key.

| | |
| --- | --- |
| ![Series page with Request more seasons, Seasons, and Trailer buttons](./docs/title.jpg) | ![Seasons of a series next to its episodes and their air dates](./docs/seasons.jpg) |
| ![Episode window with a picture, rating, air date, length, and description](./docs/episode.jpg) | ![Movie page with Request, Request in 4K, and Trailer buttons](./docs/movie.jpg) |
| ![Choosing which seasons of a series to request](./docs/request.jpg) | ![Search results next to the on-screen keyboard](./docs/search.jpg) |
| ![Movies grid with sorting and genre filters](./docs/movies.jpg) | ![List of requests with their status](./docs/requests.jpg) |

The titles and artwork in these screenshots are made up.

## Install

You need a running Seerr server and a TV or box with Android TV or Google TV (Android 7 or later).

### On the TV

1. Install **Downloader** from the Play Store on the TV.
2. In the TV's settings, allow Downloader to install unknown apps.
3. In Downloader, enter the address of the APK from the [latest release](../../releases/latest), then choose **Install**.

You can also send the APK from a phone or computer with **Send Files to TV**, then open it with a file manager on the TV.

### With ADB

Turn on ADB debugging on the TV, then run these commands from the folder with the APK:

```sh
adb connect <TV address>
adb install -r <apk>
adb shell cmd package compile -m speed -f app.seerrtv
```

The last command is optional, but makes navigation smoother right away.

### First start

Open SeerrTV, pick your server or type its address, and sign in.

### Updates

From version 1.5.0 on, SeerrTV finds new releases on this page itself. In **Settings**, choose **Update to** the new version, or turn on **Automatic updates**. The first time, the TV asks you to allow SeerrTV to install unknown apps.

- **Android 12 and later:** automatic updates install after you leave the app, normally without asking.
- **Older versions:** the TV asks you to confirm each update, so SeerrTV tells you when there is one.

SeerrTV asks GitHub for the newest release when it starts, and again after a few hours of use. It sends nothing about your account or your server.

If you publish your own fork, change the address in `Releases.kt`. The app offers a release when its tag is a higher version number than the app's, such as `v1.6.0`, and an APK is attached. Drafts and pre-releases are skipped.

## Open a title from another app

Send `ACTION_VIEW` with `seerrtv://movie/<TMDB id>` or `seerrtv://tv/<TMDB id>`. **Back** returns to the app that sent it.

## Build

You need JDK 17 or later and the Android SDK.

```sh
sh gradlew testDebugUnitTest assembleRelease
```

On Windows, use `gradlew.bat` instead of `sh gradlew`. The APK is written to `app/build/outputs/apk/release/`.

Without a `keystore.properties` file, the APK is signed with your debug key. To use your own key, create that file next to `settings.gradle.kts` with `storeFile`, `storePassword`, `keyAlias`, and `keyPassword`. Git ignores both the file and the key. Android only installs an update signed with the same key as the installed app.

## Credits

Episode lengths come from [TVmaze](https://www.tvmaze.com), licensed under [CC BY-SA](https://creativecommons.org/licenses/by-sa/4.0/). When you open an episode, SeerrTV sends TVmaze the show's public TheTVDB number and the season and episode numbers. It sends nothing about your account or your server.

## License

[The Unlicense](./LICENSE)

The bundled fonts (Google Sans and Figtree) and the Lucide icons keep their own [licenses](./licenses).

SeerrTV is a personal project and is not affiliated with Seerr.
