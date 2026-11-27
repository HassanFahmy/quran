# QTrack for Android

Native Android port of the SwiftUI app in `../QTrack`. Same three tabs (Today, Calendar, Settings), same tracking rules (ported 1:1 from `TrackingStore.swift`) and the same saved JSON shape, stored in SharedPreferences.

- Package `personal.qtrack`, min SDK 26 (Android 8), target SDK 34
- Plain Java + Android framework views, no dependencies
- Hijri month view uses `android.icu.util.IslamicCalendar` (civil), matching `Calendar(identifier: .islamicCivil)`

## Build

Needs a JDK (11+) and the Android SDK with `platforms;android-34` and `build-tools;34.0.0`.

```
ANDROID_SDK_ROOT=/path/to/sdk ./build.sh
```

Output: `out/QTrack.apk`, signed with a local debug key (`debug.keystore`, generated on first build, git-ignored).
