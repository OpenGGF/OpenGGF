# OpenGGF on Android

This early Android app opens a full-screen OpenGL ES test surface. The engine JAR
will be loaded from `target/android/openggf-engine-android.jar` when the packaging
tool is available. Until then, Gradle builds the standalone clear-screen shell.

Install the Android SDK command-line tools, platform 37, and build-tools 37.0.0.
Set `ANDROID_HOME` if the SDK is not at `$HOME/Android/Sdk`.

Build a debug APK with:

```sh
cd android
./gradlew assembleDebug
```

To run in an emulator window, start an API 34 or API 36 phone AVD in Android
Studio's Device Manager, or run `emulator -avd <name>` from the SDK's emulator
directory. Install and launch the APK with:

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.openggf.android.dev/com.openggf.android.MainActivity
```

Later, add your own game ROMs through the app's file picker. ROM files are not
included with OpenGGF or this APK.

The standalone [ART feasibility probe and results](../docs/architecture/validation/2026-12-04-android-art-feasibility.md)
exercise the packaged engine without a graphics context or an audio device.
