# UPnP Player (`UpnpTvPlayer`)

## 1. Project Overview

**UPnP Player** (`com.personal.upnpplayer`) is a lightweight Android TV media player built with Kotlin and Jetpack Compose for TV. It discovers UPnP/DLNA media servers on the local network via SSDP, browses `ContentDirectory` folders over SOAP/DIDL-Lite, and streams video over HTTP/HTTPS using AndroidX Media3 (`ExoPlayer`) with Jellyfin's Media3 FFmpeg audio decoder (`DD+` / `E-AC-3`, `AC-3`, `DTS`).

Key capabilities implemented in the codebase:
- **UPnP/DLNA Discovery & Browsing:** SSDP `M-SEARCH` (`239.255.255.250:1900` with `WifiManager.MulticastLock`), device description XML parsing, and `ContentDirectory:1#Browse` SOAP requests.
- **Media3 Playback & Audio:** `ExoPlayer` (`1.5.1`) with `media3-ffmpeg-decoder` (`1.5.0+1`, `EXTENSION_RENDERER_MODE_PREFER`) and `C.WAKE_MODE_NETWORK`.
- **Subtitles:** Embedded subtitle tracks, DLNA-advertised external subtitles (`<res>`, `CaptionInfoEx`, `CaptionInfo`, `subtitlefile`, and matching sibling subtitle items), local SAF `.srt`/`.ass`/`.vtt` file picker, and live subtitle size/background styling.
- **10-Foot TV UI:** D-pad-focused server list, folder browser, and VLC-style OSD (play/pause, `±10s`/`±30s` seek, volume/mute, speed `0.5x`–`2.0x`, audio track selector, subtitle selector, and `Fit`/`Fill`/`Zoom` aspect ratio).

---

## 2. Architecture / Directory Layout

```text
.
├── build.gradle.kts                  # AGP 8.7.3, Kotlin 2.0.21, Compose plugin
├── settings.gradle.kts               # rootProject.name = "UpnpTvPlayer", :app
├── gradle.properties                 # JVM args, AndroidX, non-transitive R
├── gradlew / gradlew.bat             # Gradle 8.11.1 wrapper
├── gradle/wrapper/
│   ├── gradle-wrapper.jar
│   └── gradle-wrapper.properties
└── app/
    ├── build.gradle.kts              # compileSdk 35, minSdk 26, targetSdk 35
    ├── proguard-rules.pro
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml   # Leanback launcher, cleartext HTTP, WAKE_LOCK
        │   ├── java/com/personal/upnpplayer/
        │   │   ├── MainActivity.kt
        │   │   ├── model/
        │   │   │   └── UpnpModels.kt
        │   │   ├── player/
        │   │   │   ├── Media3PlayerController.kt
        │   │   │   └── SubtitleUtils.kt
        │   │   ├── upnp/
        │   │   │   ├── SsdpClient.kt
        │   │   │   ├── DeviceDescriptionParser.kt
        │   │   │   ├── ContentDirectoryClient.kt
        │   │   │   └── DidlLiteParser.kt
        │   │   └── ui/
        │   │       ├── theme/Theme.kt
        │   │       ├── browser/
        │   │       │   ├── ServerListScreen.kt
        │   │       │   └── FolderBrowserScreen.kt
        │   │       └── player/
        │   │           ├── PlayerScreen.kt
        │   │           ├── PlayerOsd.kt
        │   │           └── SubtitleDialog.kt
        │   └── res/
        │       ├── drawable/         # ic_launcher.xml, tv_banner.xml
        │       └── values/           # strings.xml, themes.xml
        └── test/java/com/personal/upnpplayer/
            ├── player/SubtitleUtilsTest.kt
            └── upnp/
                ├── DidlLiteParserTest.kt
                └── SsdpParserTest.kt
```

---

## 3. Prerequisites

- **JDK:** Java 17+ (`compileOptions` / `kotlinOptions` target JVM `17` in `app/build.gradle.kts`).
- **Android SDK:** Platform `android-35` (`compileSdk = 35`, `minSdk = 26`).
- **Gradle:** Wrapper configured for `gradle-8.11.1-bin.zip` (`gradle/wrapper/gradle-wrapper.properties`).
- **Target Device:** Android TV (API 26+, `armeabi-v7a` or `arm64-v8a`) on the same LAN as your UPnP/DLNA media server, with `adb` for sideloading.

---

## 4. Setup & Environment Variables

No `.env` or `.env.example` files are present in this repository, and the app does not require API keys or backend secrets.

Configure your local Android SDK path in `local.properties` (gitignored) if not already set via `ANDROID_HOME` / `ANDROID_SDK_ROOT`:

```properties
sdk.dir=<PATH_TO_YOUR_ANDROID_SDK>
```

Optional JVM/Gradle environment variable if Java IPv6 or system proxy settings affect Gradle wrapper/dependency downloads:

```powershell
$env:GRADLE_OPTS = "-Djava.net.preferIPv4Stack=true -Djava.net.useSystemProxies=true"
```

---

## 5. Running Locally

1. Connect to your Android TV over ADB (or start an Android TV emulator):

```powershell
adb connect <TV_IP>:5555
adb devices
```

2. Build and install the debug APK:

```powershell
.\gradlew.bat installDebug
```

Or install a signed release APK after building `assembleRelease`:

```powershell
adb install -r "app\build\outputs\apk\release\app-release-signed.apk"
```

> **Note:** Signing config is not defined in `app/build.gradle.kts`; `assembleRelease` outputs `app\build\outputs\apk\release\app-release-unsigned.apk`, which must be aligned/signed with `zipalign` and `apksigner` using your own keystore (`<KEYSTORE_PATH>`, `<KEY_ALIAS>`).

---

## 6. Build / Test Commands

Run from the repository root:

```powershell
# Build debug APK
.\gradlew.bat assembleDebug

# Build minified release APK (outputs unsigned APK)
.\gradlew.bat assembleRelease

# Run JVM unit tests (SsdpParserTest, DidlLiteParserTest, SubtitleUtilsTest)
.\gradlew.bat testDebugUnitTest
```

---

## 7. License

This project is licensed under the **GNU General Public License v3.0 (GPL-3.0)** — see the [LICENSE](LICENSE) file for details.
