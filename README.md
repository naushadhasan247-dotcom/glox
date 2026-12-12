# GALOX Native Android — Edge Panel update

Native Kotlin + Jetpack Compose Android Studio source project.

## Included
- Native Compose dashboard and installed-app game picker.
- Per-game saved profiles and global presets: Balanced, Performance, Ultra, Ultra Max, Max, High Ultra, High Max.
- Compact, plain edge marker with no letter/logo; configurable left/right placement.
- Tap/swipe interaction opens a floating gaming panel; close returns to the small edge marker.
- Floating panel shows selected saved profile and real device-wide RAM availability.
- Persistent notification is status-only: “GALOX · Gaming Active”; it has no FPS, RAM, controls, or action buttons.
- Manual aim/sensitivity reference values; users apply them inside the game.

## Important technical limits / not included
- Presets save GALOX preferences only. A normal Android app cannot force another game's CPU/GPU clocks, FPS, graphics quality, ping, or guarantee zero lag or headshots.
- Android does not expose a universal live FPS value for another app/game. The panel therefore does not invent FPS values.
- Device RAM shown is device-wide memory, not per-game RAM. No false CPU/GPU/ping readings are shown.
- Screen recording is implemented with Android MediaProjection + MediaRecorder: screen video (up to 1080p/30fps where supported) and microphone commentary are saved to `Movies/GALOX` on Android 10+ (older versions use the app's Movies folder).
- This recorder does NOT yet mix internal game playback audio with microphone audio. Android AudioPlaybackCapture only captures eligible playback usages and games can opt out; voice-chat streams commonly use communication usages and may be excluded. Remote teammate voice is therefore not guaranteed and must not be advertised as captured. Test each game/device before relying on it.
- Android does not provide a general API for a third-party app to replace the microphone input of an unrelated game's voice chat.
- No aimbot, auto-fire, recoil injection, macros, or touch injection are included.

## Build
1. Extract the ZIP and open `GALOX-Native-Android` in Android Studio.
2. Sync Gradle.
3. Build > Build APK(s).
4. Grant “Display over other apps” permission and enable the Edge Sidebar in GALOX.

This is a source update, not a verified production APK. It has not been device-tested here.

## Edge panel interaction update
- The edge affordance is a thin 7dp handle with no logo or text.
- Tap the handle or swipe inward from the edge to open the panel.
- Tap anywhere outside the open panel to dismiss it; the thin handle returns immediately.
- The panel is height-limited and scrollable, with a short slide/fade entrance.
- Notification remains status-only: `GALOX · Gaming Active`.
- The selected performance profile is a saved preference, not a hardware overclock or a guarantee of FPS/latency/headshots.

## Recording status
The current source does not yet implement a complete screen recorder or simultaneous game-audio + microphone mixing. Android MediaProjection consent is required, and internal/game voice capture depends on Android version and the game's audio-capture policy. Do not advertise dual-audio recording as working until that path is implemented and tested on-device.


## Screen recording implementation and limits
- Tools page has Start Screen Recording and Stop Recording actions. Start asks for microphone permission (if needed) and Android's system screen-capture consent.
- Recording runs in a foreground service with an ongoing GALOX recording notification and Stop action. Files are saved under Movies/GALOX on Android 10+.
- Captures screen video plus microphone commentary. It does not capture the game's internal audio or a teammate's in-game voice as separate/mixed tracks in this version. Android restricts playback capture by usage and by the source game's capture policy; a normal app cannot bypass those restrictions.
- No zero-lag, guaranteed FPS, hardware overclock, auto-aim, or guaranteed headshots are claimed. Saved performance profiles are preference labels only.
