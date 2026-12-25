# Design

## Goal

PlainRDP for Android tablets: pleasant with touch, and as good with a keyboard
and trackpad. The first test device is a Fire Max 11 with Google Play installed.

## Decisions

- **Standard Android, released on Google Play.** No Amazon APIs, and no
  dependency on Google Play services at run time.
- **Separate from the Linux app.** Useful code is copied once and then diverges.
  Fixes that matter to both are carried across by hand.
- **No `.rdp` files for now.** The Linux app keeps its connections in them; here
  they're in one JSON file of the app's own. Import and export can come later
  if someone needs to move connections between devices.
- **Looks like PlainRDP.** Logo, icon and colours come from the brand kit
  (`PlainRDP-Assets`). Text is in the tablet's own font, as the kit asks.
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
| Saved connections and passwords | `Connection.kt`, `PasswordStore.kt` |
| What the app shows | `AppModel.kt`, which outlives the activity, and `OpenSession.kt` |
| The Overview | `Overview.kt`, `Sidebar.kt`, `Avatar.kt`, `AvatarFiles.kt`, `BackgroundFile.kt` |
| A session's screen | `SessionScreen.kt`, `DesktopView.kt` |
| Copy and paste | `SessionClipboard.kt`, `ClipboardPicture.kt` |
| Dialogs | `Questions.kt`, `ConnectionDialogs.kt` |
| What the user does, as RDP input | `RemoteInput.kt`, `Keys.kt` |
| Fingers; mouse and trackpad | `TouchInput.kt`, `MouseInput.kt` |
| Zooming and panning | `Viewport.kt` |
| On-screen keyboard and the keys it lacks | `TypingConnection.kt`, `KeyBar.kt` |
| When to connect again | `Retries.kt` |
| How a session ended, in words | `Ending.kt` |

How it fits together:

- Everything native links into one `libplainrdp.so`, for `arm64-v8a` (tablets)
  and `x86_64` (the emulator).
- FreeRDP draws into its own buffer. `jni.c` copies each changed area into a
  bitmap, which `DesktopView` scales to fit. If that's too slow on the tablet,
  draw to a `SurfaceView` instead.
- WinPR has a `JNI_OnLoad` of its own, which it needs for time zones and text.
  `build-deps.sh` renames it so the app's can call it.
- Input goes into a queue in `session.c`, and the session's thread sends it.
- Hardware keys go by position (Linux key codes), so the remote computer's
  layout applies. The on-screen keyboard sends characters, except while Ctrl,
  Alt or Win is held: then it presses the keys of a US layout.
- `DesktopView` takes keys before the on-screen keyboard sees them, since that
  can swallow some and leave them stuck in the session.
- Android keeps some shortcuts for itself, such as Win, Alt+Tab and Ctrl+Space.
  The key bar is the way to send those.
- Servers may send H.264, which FreeRDP gives to the tablet's decoder
  (MediaCodec). `freerdp.patch` configures that for the desktop's
  real size. Some decoders hold pictures back, which would leave the desktop a
  step behind. If one does, or fails, the session connects again without H.264.
  Desktops larger than the decoder takes don't use H.264 at all: on the Fire
  Max 11 that's GNOME's at full width, 2016 pixels for a limit of 2000.
- Sound plays through AAudio, in FreeRDP. The tablet's volume keys set how loud.
- A session that loses its connection connects again by itself, with growing
  pauses (`Retries.kt`), unless the computer ended it. There's no service to
  keep sessions alive while the app is out of sight: they come back when it
  does. If Android ended the app meanwhile, it opens them again.
- Several sessions run at once, each on its own thread. Back goes to the
  Overview, which redraws their pictures four times a second.
- Copy and paste is for text and pictures, and only with the session in front,
  as Android allows. The computer is told what there is, but gets it only when
  it pastes, so passwords copied for other apps stay on the tablet. What's
  copied on the computer is fetched at once, since Android can't ask for it
  later. If a copy has both text and a picture, only its text is.
  Files are left out: the Linux app uses FUSE for them, which apps can't.
- A picture from the computer becomes a PNG in the app's cache, which a
  `FileProvider` gives to the app it's pasted into. It's deleted at the next
  copy.
- Passwords are saved only if the user asks, and only once they have worked or
  were typed into the connection's settings. They're encrypted with a key held
  in Android Keystore, in a file apart from the connections. A saved password
  that is refused isn't tried again; the user is asked instead.
- A desktop login is typed into a login screen inside the remote desktop, such
  as GNOME's: the name, Enter, a pause for the next screen, the password, Enter.
  If the computer can't be sent some character, nothing is typed. Its password
  is saved like the others.
- The menu in a session isn't a popup, and nothing in it takes the focus. A
  popup is a window of its own: opening it would let go of held keys and stop
  the clipboard.

On Linux each session is its own process, so a crash ends only that session.
Here a native crash would end the app. Revisit if that happens in practice.

## Milestones

1. **Connect.** FreeRDP builds for Android; computer name, sign-in and
   certificate prompts; the desktop full screen at a readable scale.
2. **Control.** Tap, drag, right-click, scroll and pinch; on-screen keyboard
   with a Ctrl/Alt/Win row; hardware keyboard and trackpad.
3. **Keep.** Saved connections and passwords, text clipboard, reconnecting after
   Android suspends the app.
4. **PlainRDP.** Avatars, several sessions, the Overview, the brand kit.
5. **Release.** Privacy policy, Play listing and testing.

Milestones 1 and 2 decide whether the rest is worth building.

## Google Play

- New apps must target Android 16 (API 36) or higher; `targetSdk` is 36.
- To confirm before release: the 16 KB memory page rule for native libraries
  (FreeRDP and OpenSSL must be linked for it), and the closed testing
  requirement for new personal developer accounts.
- To check before targeting API 37: whether reaching computers on the local
  network needs a run-time permission.
