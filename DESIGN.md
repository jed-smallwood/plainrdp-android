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

| Part | Approach |
| --- | --- |
| RDP | libfreerdp 3, cross-compiled with OpenSSL for `arm64-v8a` |
| C layer | Adapted from the Linux app's `native/session.c` |
| Threads | One native thread per session; input is queued to it, as on Linux |
| Picture | Changed areas copied to a bitmap, drawn in a view that can zoom and pan |
| Passwords | Encrypted with a key held in Android Keystore; never in `.rdp` files |
| Connections | `.rdp` files, with the parser and its tests ported to Kotlin |

Changes `session.c` needs:

- `pr_key` takes XKB keycodes, so Android key codes need their own mapping.
- File copy and paste uses FUSE, which apps can't use. Leave it out at first.
- It tells the server it is a Wayland client; say Android instead.
- Clipboard pictures call `pr_dib_to_png` and `pr_png_to_dib`, which are in Rust.

On Linux each session is its own process, so a crash ends only that session.
Here a native crash would end the app. Start in-process and revisit if needed.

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
