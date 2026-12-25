# PlainRDP for Android

Remote desktop for Android tablets. Save the computers you use, open several at
once, and see them all live in the Overview. This is early work: there's no
sound or clipboard.

In a session:

| To | Do this |
| --- | --- |
| Click, double-click | Tap, tap twice |
| Scroll | Drag with one or two fingers |
| Drag, select text | Touch and hold, then drag |
| Right-click | Touch and hold, then let go, or tap with two fingers |
| Zoom | Pinch; then drag to move around |
| Type | Tap the keyboard button. It and the Overview button slide along the edge |
| Press Ctrl+C and the like | Tap Ctrl, then C. Touch and hold Ctrl to keep it down |
| Go to the Overview | Tap the Overview button, or go back. The session stays open; close it there |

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
