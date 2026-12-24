# Design

## Goal

PlainRDP for Android tablets: pleasant with touch, and as good with a keyboard
and trackpad. The first test device is a Fire Max 11 with Google Play installed.

## Decisions

- **Standard Android, released on Google Play.** No Amazon APIs, and no
  dependency on Google Play services at run time.
- **Separate from the Linux app.** Useful code is copied once and then diverges.
  Fixes that matter to both are carried across by hand. Connections move
  between the apps as `.rdp` files.
- **Kotlin, Jetpack Compose and a little C.** The C is a small layer over
  libfreerdp called through JNI. No Rust: it would add a third language and
  toolchain for little gain.
- **Android 11 (API 30) or newer.** That's what the Fire Max 11 is expected to
  run (check with `adb shell getprop ro.build.version.sdk`).
- **Application ID `io.github.jed_smallwood.plainrdp`.** It can't change after
  the first Play release.

## Parts

| Part | Where |
| --- | --- |
| FreeRDP and OpenSSL, as static libraries | `native/build-deps.sh` builds them into `native/deps` |
| One session over libfreerdp | `native/session.c`, adapted from the Linux app |
| JNI bridge | `native/jni.c` and `Native.kt` |
| A session's thread, prompts and arguments | `Session.kt` |
| What the screen shows | `SessionModel.kt`, which outlives the activity |
| Screens | `ConnectScreen.kt`, `Questions.kt`, `SessionScreen.kt`, `DesktopView.kt` |
| How a session ended, in words | `Ending.kt` |

How it fits together:

- Everything native links into one `libplainrdp.so`, for `arm64-v8a` (tablets)
  and `x86_64` (the emulator).
- FreeRDP draws into its own buffer. `jni.c` copies each changed area into a
  bitmap, which `DesktopView` scales to fit. If that's too slow on the tablet,
  draw to a `SurfaceView` instead.
- WinPR has a `JNI_OnLoad` of its own, which it needs for time zones and text.
  `build-deps.sh` renames it so the app's can call it.
- FreeRDP is built without H.264, so servers send its other codecs. The
  tablet's hardware decoder (MediaCodec) is the way to add it.
- Passwords are asked for each time and not stored yet. They will be encrypted
  with a key held in Android Keystore, never in `.rdp` files.

Still to carry over from the Linux app:

- Keys: `pr_key` takes evdev scan codes plus 8. Android's
  `KeyEvent.getScanCode()` should give the evdev codes for hardware keyboards.
- Clipboard. File copy and paste uses FUSE, which apps can't use, so leave it
  out. Pictures need `pr_dib_to_png` and `pr_png_to_dib`, which are in Rust.
- Pointer shapes, for trackpads and mice.

On Linux each session is its own process, so a crash ends only that session.
Here a native crash would end the app. Revisit if that happens in practice.

## Milestones

1. **Connect.** FreeRDP builds for Android; computer name, sign-in and
   certificate prompts; the desktop full screen at a readable scale.
2. **Control.** Tap, drag, right-click, scroll and pinch; on-screen keyboard
   with a Ctrl/Alt/Win row; hardware keyboard and trackpad.
3. **Keep.** Saved connections and passwords, `.rdp` import and export, text
   clipboard, reconnecting after Android suspends the app.
4. **PlainRDP.** Avatars, several sessions, the Overview.
5. **Release.** Final icon, privacy policy, Play listing and testing.

Milestones 1 and 2 decide whether the rest is worth building.

## Google Play

- New apps must target Android 16 (API 36) or higher; `targetSdk` is 36.
- To confirm before release: the 16 KB memory page rule for native libraries
  (FreeRDP and OpenSSL must be linked for it), and the closed testing
  requirement for new personal developer accounts.
- To check before targeting API 37: whether reaching computers on the local
  network needs a run-time permission.
