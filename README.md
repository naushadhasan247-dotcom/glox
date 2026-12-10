# GALOX Native Android — Multi-Game Update

Native Kotlin + Jetpack Compose Android Studio project. This update is based on the uploaded GALOX project and retains its existing crowned G launcher artwork and floating Edge Sidebar service.

## Included in this source update
- Native Compose dashboard and navigation.
- Searchable installed-app picker with multi-select; selected package names persist locally.
- PLAY launches the selected app using its Android launch intent.
- User-controlled left/right compact floating Edge handle, small/medium sizing, overlay permission flow, foreground service notification, and stop action.
- Existing GALOX launcher icon resources retained.

## Presets (real actions on PLAY)
Balanced: none. Performance: clear background apps. Ultra: + Do Not Disturb. Max: + 30 min screen timeout. High Ultra: + brightness 70%. High Max: + brightness 50%. Use Tools > Restore to undo. Presets do not raise a game's FPS or CPU/GPU clocks. Aim values are saved notes shown over the game from the Edge panel.

## Real features added in this update (design unchanged)
- Voice tab (Voice Studio): real-time mic voice effects (Deep, Monster, High, Child, Robot, Echo) via pitch-shift DSP. Live mode (use headphones) plus record/play-back. Works inside GALOX only.
- Tools tab: live battery %, battery temperature, Android thermal state, free RAM and storage, real network ping test, Do Not Disturb switch, and Auto Do Not Disturb on PLAY.
- Edge panel: Quick stats + ping, Do Not Disturb toggle, Aim reference values, Return to game (last game launched from GALOX), Open GALOX. Panel sizes now use dp so it is readable.
- Screen recorder (Tools tab): real H.264 + AAC video with game audio (Android playback capture) mixed with your microphone, saved to Movies/GALOX. Other players are recorded only if their voice reaches the mic (speaker mode) or the game allows capture. Stop from the Edge panel or the notification.
- Home: live device card. PLAY remembers the last game.

## Important limitations
- The presets save GALOX-side preferences. A normal Android app cannot force another game's CPU/GPU clocks, FPS, graphics quality, ping, or server. They do not promise more FPS or zero lag.
- Installed-app picker lists launchable apps; user selects which are games.
- Live streaming and an in-game voice changer are not implemented.
- Android MediaProjection recording needs per-session user consent and a foreground service. Playback audio capture is restricted by Android and the source game's capture policy.
- Android does not provide a general API for a third-party app to replace the microphone signal used by an unrelated game's voice chat (including Free Fire). Real-time voice effects can be built into GALOX-owned voice/recording features, but cannot be promised inside arbitrary game chat without OEM/game support.
- Thermal APIs can report device thermal state; software cannot physically cool a phone.

## Build
1. Extract this ZIP.
2. Open `GALOX-Native-Android` in Android Studio.
3. Sync Gradle.
4. Build > Build APK(s).
5. Test overlay permission, game selection and launch on the target phone.

This source package has not been built or device-tested in this environment. Treat it as an updated source project, not a verified production APK.
