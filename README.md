# Live TV

A simple Android TV app made for parents and grandparents. Open it, tap a channel or say its name, and it plays. The same app runs on phones and, with the remote, on Android TV. No login, no ads.

**बड़ों के लिए बना आसान लाइव टीवी ऐप।** चैनल दबाइए या बोलिए "आज तक चलाओ", और चैनल चल जाएगा।

<p>
  <img src="docs/categories.png" width="240" alt="Categories, with World, Gujarati and Maithili at the end">
  <img src="docs/listening.png" width="240" alt="Home screen while the microphone is listening">
  <img src="docs/settings.png" width="240" alt="Settings in Maithili">
</p>

## Download

Get the latest APK from [Releases](../../releases/latest) and open it on the phone or television. Android will ask once to allow installing from this source. Works on Android 7 and newer.

## What it does

- **Hindi channels by category**: news, religious, serials, movies, music, sports, kids and more.
- **World, Gujarati and Maithili** in categories of their own. World can be narrowed down to one country.
- **Voice search** in Hindi and English: "Play Aaj Tak", "भजन चलाओ", "न्यूज़ दिखाओ".
- **Made for older eyes and hands**: large letters and buttons, strong contrast, light and dark.
- **Player**: large glass buttons over the running picture for pause, full screen, and the previous and next channel by name (clear glass from Android 13 on, plain see-through buttons before).
- **App language**: English, हिंदी, मैथिली, বাংলা, मराठी, తెలుగు, தமிழ், ગુજરાતી, اردو, ಕನ್ನಡ.
- **Settings** in four short parts: letter size, auto play, data saver, video quality, picture size, and a timer that stops the TV when nobody touches the screen or the remote.
- **Your own home screen and channels**: choose which rows the home screen shows and in which order, keep your own channels in a row of their own, hide others, and add any M3U list by its link. What you add comes below the categories until you move it up. The link stays on your device.
- **Profiles**: up to 5 people on one phone or television, each with a name, a short number and an emoji or a photo. Each has their own channels, home screen, Watch Again, language and letter size. Without an account: they stay on that device.
- **Small window and only sound** (phones, Android 8 and newer): the channel goes on in a corner while you use another app, and, if you turn it on in Settings, its sound goes on when the screen is off.
- **Up to date by itself**: the channel lists are refreshed when the app is opened. Nothing runs in the background, except the sound of a channel you left on.
- **New versions of the app**: when there is one, it is downloaded as soon as the app is opened, and the app does nothing else until it is installed. The screen says what is new; Android asks once before it installs it over the old one, and settings stay. (From version 3.7 on. 3.5 and 3.6 only show a notice and have the Update button in Settings.)
- What you watch stays on your phone. It is only used to choose the pictures on the home screen, and it is not part of Google's backup.
- When you speak, the phone's own speech service (usually Google's) turns your voice into text. The app does not record or keep it.

## Build it yourself

You need JDK 17 and the Android SDK (platform 35).

```bash
./gradlew testDebugUnitTest assembleRelease
```

The APK is written to `app/build/outputs/apk/release/`. It is signed with your own debug key, so it cannot be installed over the one from Releases.

To publish an update, raise `versionCode` and `versionName`, build with the same signing key and make a release tagged `v3.7` that carries the file `LiveTV-3.7.apk` (with your number). Write what is new into `app/src/main/assets/news.txt` first, in every language: people see it on the update screen. The app looks for exactly these names at this address, so the repository has to keep its name.

Written in Kotlin with Jetpack Compose and Media3 (ExoPlayer).

## Where the channels come from

The channel lists are from [iptv-org/iptv](https://github.com/iptv-org/iptv), a public collection of links to streams. This app does not host, record or change any video. The channels, their names and logos belong to their owners, and this app is not connected with them. Some channels are off air at times or do not play in every country. To have a link removed, please ask iptv-org; the app follows their list.

## Created by

**Mukesh Mishra** · Instagram [mukeshmishrah](https://www.instagram.com/mukeshmishrah)
