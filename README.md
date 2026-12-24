# PlainRDP for Android

Remote desktop for Android tablets. Save the computers you use, open several at
once, and see them all live in the Overview. This is early work: there's no
sound or clipboard, and passwords aren't saved.

In a session:

| To | Do this |
| --- | --- |
| Click, double-click, drag | Tap, tap twice, drag with one finger |
| Right-click | Touch and hold, or tap with two fingers |
| Scroll | Drag with two fingers |
| Zoom | Pinch; then drag with two fingers to move around |
| Type | Tap the keyboard button, which slides along the edge |
| Press Ctrl+C and the like | Tap Ctrl, then C. Touch and hold Ctrl to keep it down |
| Go to the Overview | Go back. The session stays open; close it there |

Hardware keyboards, mice and trackpads work too.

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
