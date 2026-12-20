# Building YMusic

This fork builds the Android app only. You need **JDK 17+** (CI uses 21), **Node.js** (CI uses 22),
**CMake 3.20+**, and the Android SDK with NDK r28 (`28.2.13676358`).

### FFmpeg

FFmpeg comes from [ffmpeg-build](https://github.com/ymusic-io/ffmpeg-build), checked out next to this
repository (`../ffmpeg-build`) and built locally — nothing is downloaded. Check out the commit CI builds
against (`FFMPEG_BUILD_REF` in [`release.yml`](.github/workflows/release.yml)), then build the Android
pack. A missing build fails with the command that produces it.

```sh
git clone --recursive --shallow-submodules https://github.com/ymusic-io/ffmpeg-build ../ffmpeg-build
git -C ../ffmpeg-build checkout "$(sed -n 's/^ *FFMPEG_BUILD_REF: //p' .github/workflows/release.yml)"

cd ../ffmpeg-build
scripts/build-android.sh arm64-v8a  # needs ANDROID_NDK_ROOT, nasm, the autotools and patchelf
scripts/build-desktop.sh            # only for the JVM unit tests that use ffmpeg on the build machine
```

On Debian/Ubuntu the build machine also needs `build-essential cmake` for the JVM tests' native
library (QuickJS), and `nasm automake autoconf libtool pkg-config meson ninja-build patchelf zlib1g-dev`
for ffmpeg-build.

### Run and check

```sh
./gradlew :androidApp:installDebug          # install on a connected device, TV or emulator
./gradlew :androidApp:compileDebugKotlin    # compile check, no ffmpeg or device needed
./gradlew :commonUi:jvmTest :player:jvmTest # unit tests of the shared UI and player, on the JVM
```

The shared modules have an Android target and a JVM target. The JVM target is only where the unit
tests run; there is no desktop or iOS app, and no iOS or native code, in this fork.


## Personal releases

The release workflow builds one Android ARM64 APK. It does not publish desktop installers, separate JavaScript bundles, checksums, or other architectures.
It runs for a `release-v…` tag and publishes the APK in this repository's GitHub Releases after the required checks pass.

Android uses the fork's `io.github.peixotorms.ymusic` application ID and the launcher name **YMusic**, allowing installation alongside upstream. Preserve this identity and the signing key when merging upstream; see [Android fork identity](androidApp/README.md#fork-identity-and-upstream-merges) for the settings and storage behavior.

Android uses a separate signing identity. Set these repository Actions secrets before
running the workflow: `ANDROID_KEYSTORE_BASE64`, `ANDROID_STORE_PASSWORD`,
`ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD`. Keep the same key for future updates.
For local release builds, the matching environment variables are
`YMUSIC_ANDROID_STORE_FILE`, `YMUSIC_ANDROID_STORE_PASSWORD`,
`YMUSIC_ANDROID_KEY_ALIAS`, and `YMUSIC_ANDROID_KEY_PASSWORD`.

Build from a disposable checkout and keep generated files and caches outside the source
checkout. No app updater configuration is generated; install releases manually.

For reusable build caches, run the workflow from `master` and fill in its `tag` input
with the release tag. App sources are checked out at that exact tag. GitHub isolates
caches between tags, while tagged builds can reuse caches saved on the default branch:
[cache scope documentation](https://docs.github.com/en/actions/reference/workflows-and-actions/dependency-caching#restrictions-for-accessing-a-cache).

Android defaults to `arm64-v8a` throughout the APK, QuickJS, MSE, and FFmpeg stages. For a development emulator, override all of them together with `-Pymusic.androidAbis=x86_64`. Release builds retain ARM64 only.
