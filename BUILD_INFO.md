# Build Information

## Project Information
  - **Project Name:** TicTacs
  - **Package Name:** com.rootminusone8004.tictacs
  - **Language:** Kotlin

## Build Environment
  - **Gradle Version:** 9.9.4 (wrapper)
  - **Java Version:** 17 or newer (CI uses Temurin 17; also builds on OpenJDK 25)

## SDK and tools
  - **compileSdk:** 37.2 (`platforms;android-37.2`)
  - **buildToolsVersion:** 37.0.0
  - **minSdkVersion:** 24
  - **targetSdkVersion:** 36

## Gradle
  - **AGP Version:** 9.5.3 (built-in Kotlin)
  - **Kotlin Version:** 2.4.21

## Dependencies
  - `androidx.compose:compose-bom:2026.12.00` (`material3`)
  - `androidx.activity:activity-compose:1.13.1`
  - `androidx.lifecycle:lifecycle-viewmodel-compose / lifecycle-runtime-compose:2.11.1`
  - `com.squareup.okhttp3:okhttp:4.12.0`: the WebSocket to the relay
  - `com.google.zxing:core:3.5.3` and `com.journeyapps:zxing-android-embedded:4.3.0`: drawing and scanning QR codes

Only for tests: JUnit, org.json, kotlinx-coroutines-test, Compose UI test, and Robolectric, which runs the UI tests without an emulator.

## Project structure

```
app/src/main/java/com/rootminusone8004/tictacs/
├── game/         Pure Kotlin rules and the computer player
├── net/          Online play: invites, encryption, messages and the relay connection
├── ui/           MainActivity, Compose screens and theme
└── viewmodel/    GameViewModel (this phone) and OnlineViewModel (two phones)
relay/            The relay (Python) and its Termux + ngrok start script
web/              The web version: plain HTML and JavaScript, no build step
```

## Online design

- Both phones connect to the relay with a WebSocket. It only sees a room name, which is a one-way hash of the game's secret key, and data encrypted with AES-GCM under another key made from the secret key.
- The host's phone has the real game. The guest asks to play a square, the host checks it and sends back the whole game. After a dropped connection that one message is enough to carry on.
- Leaving sends a goodbye, which gives up a game under way. If a player just vanishes, the relay reports it, and after 60 seconds the other can claim the win. A guest that claimed it tells the host when the host is back.
- Each move has 2 minutes. Each side times the other, and the host sends the guest its remaining time. The clock belongs to the turn: it keeps running while the player to move is away, and only stops while the side that is timing has no connection.
- The match is stored on the phone (`SavedMatch`), so killing the app does not end it.
- The QR code and the shared message hold a `tictacs://join` link with the secret key and the relay address. A link opened from outside the app only fills in the form, because any web page can contain one.
- `OnlineViewModelTest` plays through the real `relay/tictacs_relay.py`. It is skipped if Python 3 is not installed.
- `web/` has its own copy of the rules, the computer player and the protocol. A change to one side needs the same change on the other. Test it with `node --test web/`.

---

## Build Instructions

_Notice_: The commands given apply for *Arch Linux and its derivatives*.

1. **Install prerequisites**

    ```bash
    sudo pacman -S git jdk17-openjdk android-tools
    ```

    Install the Android SDK with the `platforms;android-37.2`, `build-tools;37.0.0` and `platform-tools` packages.

2. **Clone the repository**

    ```bash
    git clone "https://github.com/rootminusone8004/TicTacs"
    cd TicTacs
    ```

3. **Point Gradle at the SDK**

    Not needed if `ANDROID_HOME` is set.

    ```bash
    echo "sdk.dir=/opt/android-sdk" > local.properties
    ```

4. **Run the tests and build**

    ```bash
    ./gradlew testDebugUnitTest
    ./gradlew assembleRelease
    ```

    The APK is written to _./app/build/outputs/apk/release_. Without a keystore it is signed with the debug key, which is fine for testing but not for publishing.

5. **Install the app**

    ```bash
    adb install app/build/outputs/apk/release/app-release.apk
    ```

## Releases

### Version

The newest entry in `CHANGELOG.md` sets the version, so `## [1.0.0]` builds version name 1.0.0 with version code 10000 (major × 10000 + minor × 100 + patch). For each release:
  1. add an entry to `CHANGELOG.md`,
  2. add `fastlane/metadata/android/en-US/changelogs/<version code>.txt`,
  3. commit with the version as the message, such as `v1.0.0`. The git hook below then updates the release badge in `README.md`.

### Git hook

`.githooks/post-commit` sets the README release badge when a commit's message is a version, and folds that change into the same commit. Turn it on once per clone:

```bash
git config core.hooksPath .githooks
```

### Signing

Release builds use `keystore.properties` in the project root (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`), or `app/release.jks` with the environment variables `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`. A relative `storeFile` is resolved from `app/`. Never commit these files.

### GitHub Actions

`.github/workflows/release.yml` runs on pushes to `main`, `master` and `tmp`, on `v*` tags and on manual dispatch. It:
  1. decodes the keystore from the `RELEASE_KEYSTORE_BASE64` secret,
  2. reads the version from `CHANGELOG.md` (or the pushed tag),
  3. runs the unit tests and builds the release APK,
  4. uploads the APK as an artifact and publishes a GitHub release. Pushes to `tmp` are not published, and neither is anything built without the keystore.

Secrets used: `RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD` (the unprefixed names also work).
