# PlainRDP for Android

Remote desktop for Android tablets. This is an early skeleton: it opens, but it
can't connect to anything yet.

See [DESIGN.md](DESIGN.md) for the plan. The Linux app is a separate project,
[plainrdp](https://github.com/jed-smallwood/plainrdp).

## Build

Open the folder in Android Studio, or with a JDK (21) and the Android SDK
installed:

```sh
./gradlew installDebug   # build and install on a tablet connected by USB
```
