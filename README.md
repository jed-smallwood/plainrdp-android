<h1 align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/branding/PlainRDP-Dark.svg">
    <img src="docs/branding/PlainRDP-Light.svg" width="360" alt="PlainRDP">
  </picture>
</h1>

<p align="center">
  <b>Remote desktop for Android tablets, made for touch.</b><br>
  Save the computers you use, open several at once,<br>
  and see them all live in the Overview.
</p>

<p align="center">
  <img src="docs/screenshots/overview.png" width="900" alt="The Overview: four live remote desktops in a grid over a background picture, with saved connections in the sidebar">
</p>

PlainRDP connects to Windows PCs, GNOME Remote Desktop and other RDP servers.
[FreeRDP](https://www.freerdp.com/) does the hard part; this puts a plain,
friendly app around it. There's a
[Linux app](https://github.com/jed-smallwood/plainrdp) too.

> [!NOTE]
> This is early work. It isn't on Google Play yet, so for now you
> [build it yourself](#build).

## What it does

- **See everything at once.** The Overview shows every open session, live. Tap
  one to jump in, put your own picture behind it all, and let it show through
  the tiles if you like.
- **Made for fingers.** Slide to scroll, pinch to zoom, touch and hold to drag.
- **Works with a real keyboard, too.** And with mice and trackpads.
- **The keys tablets leave out.** Esc, Ctrl, Alt, Win, the arrows and F1 to F12
  sit in a row above the on-screen keyboard.
- **Copy and paste works.** Copy text or a picture on one side, and paste it on
  the other.
- **Sound and smooth video.** You hear the computer on the tablet, and the
  tablet's own video decoder does the work if it can handle the desktop's size.
- **Comes back by itself.** If the connection drops, or you've been in another
  app, PlainRDP connects again and shows you the same desktop.
- **Types the second login for you.** If the remote desktop has a login screen of
  its own, such as GNOME's, Desktop Login types a saved login into it. Set it up
  in the connection's settings.
- **Every computer has a face.** Pick a colour or your own picture for each. It
  follows a connection from the sidebar to the Overview.
- **Just type a name.** Quick Connect takes a name or address. No form to fill
  in first.
- **Passwords stay safe.** They're saved only if you ask, encrypted with a key
  held in Android Keystore. Or be asked each time.
- **Errors in plain words.** "Computer Not Found", not an error code, with
  Reconnect right there.

<p align="center">
  <img src="docs/screenshots/session.png" width="445" alt="A remote desktop full screen, with a menu open at the right edge: Overview, Keyboard and Desktop Login">
  <img src="docs/screenshots/keyboard.png" width="445" alt="The same desktop moved up above the on-screen keyboard and a row of extra keys">
</p>

## In a session

| To | Do this |
| --- | --- |
| Click, double-click | Tap, tap twice |
| Scroll | Slide one or two fingers |
| Drag, select text | Touch and hold, then drag |
| Right-click | Touch and hold, then let go, or tap with two fingers |
| Zoom | Pinch; then slide to move around |
| Type | Open the menu at the edge and tap Keyboard |
| Press Ctrl+C and the like | Tap Ctrl, then C. Touch and hold Ctrl to keep it down |
| Go to the Overview | Open the menu and tap Overview, or go back. The session stays open; close it there |
| Sign in to a login screen on the remote desktop | Open the menu and tap Desktop Login |

The menu button slides along the edge, to get out of the way.

## Build

PlainRDP needs Android 11 or newer. To build it on Linux, you need a JDK (21)
and the Android SDK with NDK 30.0.16248370 and CMake 4.4.5. Build FreeRDP and
OpenSSL once first; it takes a few minutes:

```sh
git clone https://github.com/jed-smallwood/plainrdp-android.git
cd plainrdp-android
native/build-deps.sh
```

Then open the folder in Android Studio, or:

```sh
./gradlew installDebug       # build and install on a connected tablet or emulator
./gradlew installRelease     # the same, but faster and smaller
./gradlew testDebugUnitTest  # run the tests
```

[DESIGN.md](DESIGN.md) explains how it's put together and what's planned.

## License

[MIT](LICENSE). The app also contains FreeRDP and OpenSSL, which are under the
Apache License 2.0.
