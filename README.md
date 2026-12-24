# PlainRDP for Android

Remote desktop for Android tablets. This is early work: it connects and shows
the desktop, but you can't control it yet.

See [DESIGN.md](DESIGN.md) for the plan. The Linux app is a separate project,
[plainrdp](https://github.com/jed-smallwood/plainrdp).

## Build

You need a JDK (21) and the Android SDK with NDK 29.0.14206865 and CMake 3.31.6.
Build FreeRDP and OpenSSL once first; it takes a few minutes:

```sh
native/build-deps.sh
```

Then open the folder in Android Studio, or:

```sh
./gradlew installDebug       # build and install on a connected tablet or emulator
./gradlew testDebugUnitTest  # run the tests
```
