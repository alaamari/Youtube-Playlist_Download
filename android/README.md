# MediaFlow for Android

This is a local Android app. It does not call a MediaFlow cloud service or require an access key. It reads public Spotify track, album, and playlist details from Spotify's embed page, then matches the tracks with YouTube audio and downloads one item at a time on the phone. Spotify audio itself is not decrypted or downloaded from Spotify. Spotify's embed page currently provides at most about 100 playlist tracks, and that undocumented page format may change.

The app asks Android for access to a folder you choose. Each finished audio file is copied into that folder before the next playlist item starts. Keep MediaFlow open while a download is running.

## Build

Requirements: JDK 17, Android SDK 35, Python 3.13, and Gradle 8.9.

```sh
cd android
gradle --no-daemon assembleDebug
```

The installable debug APK is created at `app/build/outputs/apk/debug/app-debug.apk`. The APK supports Android 7.0+ on 64-bit ARM phones and x86_64 emulators. It is not signed for Play Store publication.

The repository's **Build MediaFlow Android APK** workflow also builds the APK. Download the `MediaFlow-Android-1.0.0` artifact from the completed workflow run.

## Third-party components

The APK uses the GPL-3.0-licensed yt-dlp Android wrapper and its FFmpeg component, plus yt-dlp Python. Keep the applicable licenses and source notices with distributed builds. This debug APK is for sideloading and is not a Play Store release.
