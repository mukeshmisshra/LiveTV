# Live TV

A simple Android TV app made for parents and grandparents. Open it, tap a channel or say its name, and it plays. No login, no ads.

**बड़ों के लिए बना आसान लाइव टीवी ऐप।** चैनल दबाइए या बोलिए "आज तक चलाओ", और चैनल चल जाएगा।

<p>
  <img src="docs/categories.png" width="240" alt="Categories, with World, Gujarati and Maithili at the end">
  <img src="docs/listening.png" width="240" alt="Home screen while the microphone is listening">
  <img src="docs/settings.png" width="240" alt="Settings in Maithili">
</p>

## Download

Get the latest APK from [Releases](../../releases/latest) and open it on the phone. Android will ask once to allow installing from this source. Works on Android 7 and newer.

## What it does

- **Hindi channels by category**: news, religious, serials, movies, music, sports, kids and more.
- **World, Gujarati and Maithili** in categories of their own. World can be narrowed down to one country.
- **Voice search** in Hindi and English: "Play Aaj Tak", "भजन चलाओ", "न्यूज़ दिखाओ".
- **Made for older eyes and hands**: large letters and buttons, strong contrast, light and dark.
- **App language**: English, हिंदी, मैथिली.
- **Settings**: letter size, auto play, data saver, picture size, and a timer that stops the TV when nobody touches the screen.
- **Up to date by itself**: the channel lists are refreshed when the app is opened. Nothing runs in the background.
- What you watch stays on your phone. It is only used to choose the pictures on the home screen.

## Build it yourself

You need JDK 17 and the Android SDK (platform 35).

```bash
./gradlew testDebugUnitTest assembleRelease
```

The APK is written to `app/build/outputs/apk/release/`. It is signed with your own debug key, so it cannot be installed over the one from Releases.

Written in Kotlin with Jetpack Compose and Media3 (ExoPlayer).

## Where the channels come from

The channel lists are from [iptv-org/iptv](https://github.com/iptv-org/iptv), a public collection of links to streams. This app does not host, record or change any video. The channels, their names and logos belong to their owners, and this app is not connected with them. Some channels are off air at times or do not play in every country. To have a link removed, please ask iptv-org; the app follows their list.

## Created by

**Mukesh Mishra** · Instagram [mukeshmishrah](https://www.instagram.com/mukeshmishrah)
