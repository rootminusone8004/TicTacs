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

Only for tests: JUnit, kotlinx-coroutines-test, Compose UI test, and Robolectric, which runs the UI tests without an emulator.

## Project structure

```
app/src/main/java/com/rootminusone8004/tictacs/
├── game/         Pure Kotlin rules and the computer player
├── ui/           MainActivity, Compose screens and theme
└── viewmodel/    GameViewModel: current game, settings and score
```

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
