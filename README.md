> [!IMPORTANT]
> **This is the Lattice fork of element-call-android** (Lattice was called InterCom until November 2026, and the
> names in the code still say so), the native call component of
> [Lattice for Android](https://github.com/c4g7-dev/InterCom#android). It is not an Element product and is not
> affiliated with, endorsed by or supported by Element. Please report problems with this fork at
> <https://github.com/c4g7-dev/InterCom/issues>, not upstream. Below the "InterCom changes" section is the upstream
> README, kept for reference.

## InterCom changes

Branch `intercom`, based on the upstream tag `v0.1.2`; versions are `<upstream version>-intercom.<n>`. The artifacts
are not on Maven Central: `./gradlew publishToMavenLocal` puts `io.element.android:element-call-*:0.1.2-intercom.16`
into `~/.m2`, where the InterCom fork of Element X Android resolves them.

The matrix-rust-rtc core is InterCom's own build as well, `io.element.android:matrix-rtc-android:0.5.0-intercom.7`
from the fork [c4g7-dev/lattice-matrix-rust-rtc](https://github.com/c4g7-dev/lattice-matrix-rust-rtc) (branch
`intercom`, on `v0.5.0`). It is resolved from `~/.m2` too: build and publish it first with that repository's
`scripts/build-intercom-android.sh` (arm64-v8a only). What it changes is under "The core" below.

- **Alone in a DM call, the call goes on for a while.** With `ElementCallOptions.aloneTimeout` set (the app sets
  five minutes), a DM call is joined with the core's `stayWhenAlone`, and when the other person has left it the
  call stays up: `ElementCallSnapshot.aloneDeadlineElapsedMs` says when it will be left, the screen counts down to
  it ("You're alone in this call · disconnecting in 4:59") with *Stay*, which starts the time over
  (`ElementCallController.stayInCall`), and *Leave now*. Somebody coming back ends the wait. When it runs out the
  call is left and the host is told `ElementCallEndReason.ALONE`. Alone is being the only member of a connected
  call, or sharing it only with other devices of one's own; a call that still rings is not alone, and a room's
  call is never left this way. Without the option nothing changes: the core ends the call as before. The user can
  choose the time in the call's Preferences, 3, 5 or 10 minutes or never (`ElementCallPreferences.aloneTimeout`,
  kept by the preferences store); the option's time holds until they do, and a change restarts a running wait.
- **The camera's button has four states.** On and off as before; *blocked* when the permission was refused in this
  call, and *no device* on a phone without a camera, both drawn as the camera with a small red no-entry badge
  (`ElementCallCameraState`). A blocked camera's tap asks again, and where Android no longer asks the existing
  dialog leads to the settings; back from the settings with the permission, the button is off again at once
  (`refreshCameraPermission`).
- **A refused or missing microphone no longer ends the call.** The call joins to listen, as the desktop's does, and the
  microphone's button has the same four states as the camera's: on, muted, *blocked* and *no device*
  (`ElementCallMicrophoneState`, `ElementCallSnapshot.isMicrophonePermissionRefused` and `hasMicrophone`). A blocked
  microphone's tap asks again, and leads to the settings where Android no longer asks; a grant during the call
  publishes it. Without the permission the foreground service runs as `mediaPlayback` instead of `microphone`, which
  Android 14 would refuse; the library declares the type and its permission, and a host that declares the service
  itself adds `mediaPlayback` to its types.
- **Lattice's animations** (`LatticeMotion.kt`): the icon's ring of dots while a call connects, above "Connecting…",
  and three moving bars in a name tag in place of the microphone while that person speaks. Both stand still with
  Android's animations turned off.
- **Deafen.** A deafen button beside the microphone: nothing of the call is played on this phone, neither voices nor
  the audio of shared screens, and the microphone is muted. Undeafening brings the sound back and puts the microphone
  back to what it was before; unmuting while deafened undeafens too, as on the desktop.
- **Mute and deafen are kept from call to call.** A call joins with the microphone and deafen as the last one left
  them (`ElementCallPreferencesStore.voiceState`), from the first screen on, before the microphone permission.
- **InterCom's own cues.** The join and leave chimes are InterCom's (the desktop's files, in place of Element
  Call's), so is the ringback of an outgoing call, and muting, unmuting, deafening and undeafening have a short cue
  each. Joins and leaves of others keep
  the library's rules (one per kind in half a second, none above the host's participant cap); while deafened only the
  user's own cues play: no chimes, no raised hand, no reaction sounds. Leaving a call, or a call
  ending, plays the leave chime once: not again within two seconds of the other side's leave that ended it, and
  nobody else's leave is heard while the call is taken down. The files are not recordings, see
  [docs/sounds.md](docs/sounds.md).
- **Phone audio in a screen share, at music quality.** While the screen is shared, what the phone plays (media, games,
  untagged playback) is captured with Android 10's playback capture on the same projection and published as a LiveKit
  `ScreenShareAudio` stream: 48 kHz stereo PCM into the core, no echo canceller, noise suppressor or gain control,
  encoded as stereo Opus at 160 kbit/s (128 and 192 can be chosen), with neither DTX nor RED. The microphone is
  published as before. It stops with the share. Apps that opt out of capture, and call audio, are silent by design;
  the app's own sounds are left out.
- **A shared screen's audio is played.** The audio of somebody else's screen share (`ScreenShareAudio`) is now
  opened and played beside their voice, in stereo where it was sent so, as a call stream: it follows the call's route
  (earpiece, speaker, wired or Bluetooth headset) and volume keys. Over a Bluetooth headset's call profile it is
  therefore mono and narrow, as the voices are.
- **A volume for every tile.** A long press on somebody's tile opens its volume: 0 to 200 % and a mute, for a
  person's voice and separately for the audio of their shared screen. Only this phone hears the difference, and the
  choice is kept per user and source for later calls. The curve is the desktop's: the square of the slider up to
  100 %, then 0 to +12 dB. The gain is applied to the decoded samples on their way to the `AudioTrack`, with a
  limiter above 100 % (down at once, back over 150 ms, both channels alike) so that a boosted voice is held back
  rather than clipped. `AudioTrack.setVolume` stops at 100 %, and the platform's `LoudnessEnhancer` is per audio
  session and differs between devices; the samples are in our hands anyway.
- **Sharper screen share.** The screen is sent at its own resolution up to 1440p on the long edge (1080p and 720p can
  be chosen), at 30 or 15 frames a second, as one layer without simulcast, capped by picture size at up to 10 Mbit/s
  (about 8 for 1080 by 2400). The core keeps the resolution and drops frames when the uplink runs short.
- **A share sheet.** The share button opens a sheet with "Share phone audio" (on by default), its quality, the
  resolution and the frame rate, kept for the next share, before the system's capture dialog.
- **The core's log reaches the host's.** `MatrixRtcLoggingConfiguration.writesToHostLog` hands every record the core
  keeps to Timber, tagged `matrix-rtc` and prefixed with its Rust module path, so that a release build has the core's
  account of a call in its log files; before, the core logged to logcat or nowhere.
- **Equal grid.** A second stage layout, chosen in Preferences and kept: every tile the same size, shared screens
  included and shown whole, as large as the stage allows for their number and its orientation; nothing is spotlit.
  A double tap still fills the stage with a tile.
- **The server's budget for calls.** A host can pass the homeserver's budget (`ElementCallOptions.serverBudget`; the
  app reads `io.lattice.media.server_egress_budget_mbps` from the client well-known, as the desktop does). The screen
  share and the camera's top layer are then held to `round(min(chosen, max(budget / max(1, viewers), floor)))`, where
  viewers are everybody in the call but us and the floor is 1.5 Mbit/s at 1080p, in proportion to the pixels: never
  raised, the frame rate left alone. The connection card says so, "Screen share limited by the server to 2.5 Mbit/s".
  From `0.1.2-intercom.16` the camera, the share and the share's sound divide the budget as the desktop does, and it is
  applied again while they run (below).
- **The camera and the share on the minimised bar.** Beside mute and deafen, the bar has the camera, in its four
  states, and the screen share: a share stops at once, and one is started as from the call screen's button.
- **Mute and deafen without a call.** `ElementCallController.voiceSettings` is the microphone and deafen as the running
  call has them, or as the next call will join with them; `setMicrophoneMuted` and `setDeafened` change the kept state
  when there is no call, as the desktop's user panel does.
- **The camera at 720p or 1080p.** Chosen in Preferences and kept (`ElementCallPreferences.cameraResolution`), read at
  the next join: 1080 on the short edge at up to 6 Mbit/s, as the desktop sends its camera, where the camera reaches
  it, held to the server's budget like any other. 720p stays the default on a phone, which runs warm at 1080p.
- **The share sheet's presets, the server's line, and sharing at once.** "Optimise for" Text / sharp (up to 1440p at
  30 fps), Motion / smooth (1080p at 60 fps, half as much bitrate again, up to 15 Mbit/s) or Low bandwidth (720p at
  15 fps), as the desktop's dialog has them, with the resolution and the frame rate still chosen one by one. The sheet
  says "Limited by the server to 2.5 Mbps" where the server's budget would hold the share lower
  (`ElementCallSnapshot.screenShareServerLimitBps`). Once a share has been started from the sheet
  (`ElementCallPreferences.hasChosenScreenShare`), the share button, the More sheet's row and the minimised bar's
  button go to the system's capture dialog at once with the kept choices; a long press on the button, or the settings
  button beside the More sheet's row, opens the sheet. The system's dialog is asked every time, as before.
- **Nothing under the control bar in landscape, and a wide stage centred.** Sideways, the side column, the grid, the
  small call's rows and the equal grid fit above the bar's place, shown or not, so the lowest tile's name and mute icon
  are never under it; the spotlight's picture still runs under the bar, its name, count and buttons sit above it. On a
  stage wider than a 16:9 spotlight by a column's width or more (a tablet, split screen), the spotlight keeps 16:9, the
  column takes more columns while there is room, and the two are centred together with the usual gap, as on the
  desktop. The chrome fades in and out instead of sliding, and nothing on the stage moves when it does.
- **Opt-in watching of screen shares, and who is watching.** Another person's share is not received until Watch stream:
  its tile shows the sharer's avatar, "{name} is streaming" and the button, and the share's picture and sound are set to
  released from before it starts, so the SFU forwards nothing of it. A watched share has Stop watching on its tile and
  in its long-press sheet. One to one, and with Watch streams automatically on (the Preferences sheet, off by default), a
  share is watched as it starts. Each share carries an eye and the number of people who see it, our own in the "You're
  sharing your screen" banner; a tap lists them, older apps that receive every share marked as such. What each device
  watches is told to the call's other devices in an encrypted to-device message, `io.intercom.watching`, the same as the
  desktop's (InterCom spec-watching). A share whose sharer has no device anything vouches for (an MSC membership that did
  not come encrypted) cannot be named in it, so it is received as before unless stopped, and counts nobody.
- **Voice activity or push to talk, and noise suppression.** The desktop's voice gate to the number (`VoiceGate`, from its
  `src/voice/gate.ts`): each 10 ms frame is let through while its level reaches the threshold and for 220 ms after,
  faded in over 2 ms and out over 40 ms, and is digital silence otherwise, so the server's speaking detection, and the
  ring round our tile, follow the gate. The threshold is automatic (14 dB over the room's noise, within -70 to -26 dB)
  or set on a level meter, -100 to 0 dB, default -50. Push to talk holds the microphone open while Talk is held on the
  call screen, or a volume key chosen for it while the call screen is in front, and for the release delay after (200 ms,
  up to a second), never while muted or deafened, with the desktop's two sounds. Noise suppression is Off or Standard,
  the phone's own for calls (`NoiseSuppressor` on the capture); echo cancellation and gain control are in Developer
  options. The desktop's Strong (RNNoise) is not offered, as the desktop does where it cannot run. All in the
  Preferences sheet, and in the host's settings through the controller.
- **Several screens of one person, each a tile of its own.** The desktop can share up to three screens or windows at
  once (InterCom spec-multistream). The core reads a second and third share apart from the first by their track names
  (`screen:2`, `screen:3`, see "The core"), and each is a tile after its sharer's first: `MatrixRtcTileKind.SCREEN_SHARE_2`
  and `SCREEN_SHARE_3`, drawing `MatrixRtcStreamKind.SCREEN_SHARE_2` / `_3`, whose sound is `SCREEN_SHARE_AUDIO_2` / `_3`.
  While a person sends more than one, each share's name says which ("Ada: screen 2"); one share is named as before.
  Each is watched, stopped, counted and heard on its own, with a volume of its own (the first keeps the key it had).
  Where shares are keyed by one string (`ElementCallSnapshot.watchedShares` and `shareViewers`,
  `ElementCallController.setWatching`, `MatrixRtcMediaSession.setWatchedShares`) a first share is still its sharer's
  member id, and a further one `<member id>#2` or `#3` (`MatrixRtcTileId.shareKey`, `screenShareKey`,
  `screenShareTileOf`). The watching message gains `shares`, every share watched by number, beside `watching`, which
  names a device only for its first running share, what an older app shows of it; a message without `shares`, from an
  older app, is read that way. A device on no version that speaks it counts for every share, as before.
- **The server's budget follows the call while it runs.** As the desktop's `serverMemberBudget`: what one viewer gets of
  us, the budget divided by the viewers, goes first to the share's sound, and the camera and the share divide the rest
  in proportion to what each would be sent at, neither below its floor nor above what was chosen. The viewers are
  everybody in the call but us, for the share as for the camera, as the desktop and spec-multistream §5 count them,
  watching or not. It is applied again on the running publications, which go on being received, whenever people come
  or go, the camera is turned on or off, or the share or its sound starts, stops or changes (the core's
  `FfiLocalTrack.setVideoEncoding`, from `0.5.0-intercom.7`). The share sheet's line says what the share would be held
  to. Counting only the people who see the share (`MatrixRtcServerBudget.shareViewers`: watching it, and older apps) is
  built and tested but off (`DefaultElementCallController`'s `budgetCountsShareWatchers`), to be turned on together
  with the desktop's.
- **A running share's quality, changed while it runs.** The share sheet of a running share is its Edit stream ("Viewers
  keep watching"), opened from Edit on the sharing banner, a long press on the share button, or beside the share in the
  More sheet: the presets, the resolution, the frame rate and the phone's audio apply at once
  (`MatrixRtcMediaSession.changeScreenShare`). The capture is resized on the same projection, the encoder changed on the
  same publication, so viewers keep watching; only the phone's audio, a publication of its own, is published, retracted
  or published again at another bitrate. Its button stops the share.
- **A sound when somebody starts sharing.** Element Call's `screen_share_started`, as the desktop plays it, when the
  number of other people's shares rises; not for our own share, not while deafened, at the call's sound level, and once
  for shares that start together (see `docs/sounds.md`). Neither plays anything when a share stops.
- **Held sideways, the column beside a share is never under the control bar.** The stage is told where the bar is
  across it (`CallStage`'s `controlsWidth`). Where the bar is beside the column, as on most phones and tablets, the
  column runs to the bottom as before. Where the bar would reach under it (a small phone, push to talk beside the bar),
  a column with more tiles than it shows takes slightly smaller tiles, the top of the next one showing above the bar;
  if the bar still reaches under those, the column is drawn and touched only above the bar's place, shown or not
  (`CallStageLayout.gridBottom`). The top bar, floating over the stage, ends beside the column where its settings button
  would be on the column's first tile, and a share's own buttons at its top-left corner (the eye, Stop watching, a
  hand) sit beside the minimise button rather than under it.

### The core

`0.5.0-intercom.7` is matrix-rust-rtc `v0.5.0` with these differences, and no others:

- `FfiPublishOptions` gains `audioEncoding` (bitrate cap, stereo, DTX, RED), `null` by default. A track published
  without it, the microphone included, is published exactly as 0.5.0 does: LiveKit's defaults.
- The `livekit` crate 0.9.7 is replaced by a patched copy that can announce an audio track as stereo. The flag is
  off unless asked for.
- A received `ScreenShareAudio` stream is handed over in two channels instead of one. Voices stay mono.
- For every call: the answer to the SFU's offer repeats `stereo=1` on the audio sections where the offer has it, so
  that a stereo track is decoded in stereo. An answer to an offer without one is unchanged.
- A room-state join publishes on the first advertised `livekit` transport that names a `livekit_service_url`
  (token from `/sfu/get`), and on the first at all only when none does. Synapse lists an `m.livekit` SFU `url` first,
  which the Rust SDK's bindings hand over as `livekit`, and its token needs MSC4195 `get_token`, which the bindings
  lack: every call was given up as soon as its media connected (from `0.5.0-intercom.4`).
- A DM call whose own media connection is given up ends as `ConnectionClosed` with its reason, which the call screen
  shows. Before, the leave the loss issues ended the DM lifecycle as `Left` first, and the screen closed without a
  word half a second after it opened (from `0.5.0-intercom.3`).
- A DM call can outlive the other person's leave: `FfiCallKind.Direct` gains `stayWhenAlone` (from `0.5.0-intercom.5`).
- A member's second and third screen share are streams and tiles of their own: a publication with source `ScreenShare`
  named `screen:2` or `screen:3` is `FfiStreamKind.SCREEN_SHARE2` or `SCREEN_SHARE3`, its sound (`screen_audio:2`,
  `screen_audio:3`) `SCREEN_SHARE_AUDIO2` or `SCREEN_SHARE_AUDIO3`, each subscribed, constrained and removed on its
  own, and drawn as `FfiTileKind.SCREEN_SHARE2` or `SCREEN_SHARE3` after the member's first share. Any other name is the
  first share, as before; the new kinds come last in each enum. As the desktop does, a share numbered above 3 is ignored,
  and of two publications of one member under one share number only the first is kept: the other is not subscribed and
  has no tile and no sound (from `0.5.0-intercom.6`).
- A published video track's encoding can be changed while it runs: `FfiLocalTrack.setVideoEncoding` sets the top
  layer's bitrate and frame rate on the same publication, which goes on being received, and keeps them through the
  LiveKit SDK's own re-encodings (dynacast, a renegotiation); the patched `livekit` crate gains
  `LocalVideoTrack::set_top_layer_limits` for it (from `0.5.0-intercom.7`).
- Built for arm64-v8a only, on a developer's machine with Rust 1.100 (stable), not by upstream's release workflow.
  From `0.5.0-intercom.2` the library has a soname and names no directory of that machine; the code is the same.
  Its exported symbols are those of the 0.5.0 library plus the metadata of the one new record.

API additions a host sees: `MatrixRtcScreenShareOptions` (with `audioBitrate`), `ElementCallStageLayout`,
`MatrixRtcPlaybackSource`, `MatrixRtcPlaybackVolume`, `ElementCallPreferences.screenShare` / `.stageLayout` /
`.playbackVolumes` (and the same three on `ElementCallPreferencesStore`), `ElementCallController.setScreenShareOptions`
/ `setStageLayout` / `setPlaybackVolume`, `MatrixRtcMediaSession.setPlaybackVolumes`, and an `options` parameter on
`MatrixRtcMediaSession.setScreenShareEnabled`. A host that keeps the default preferences store has nothing to change.

None of this has been run on a device or in a call: it compiles, and the unit tests and the quality checks pass. What
the encoder is asked for is covered by tests on both sides of the FFI; what an SFU and a receiver make of it is not.

---

# Element Call Android

A native [MatrixRTC](https://github.com/matrix-org/matrix-spec-proposals/blob/main/proposals/4143-matrix-rtc.md)
call implementation for android: media, session, user interface and the Matrix side, built on
[matrix-rust-rtc](https://github.com/element-hq/matrix-rust-rtc).

<p align="center">
  <img src="docs/call_screen.gif" width="320" alt="A group call: a shared screen spotlighted above a grid of members, scrolled, a hand raised, then the screen share opened full screen.">
</p>


**Status: release candidates.** Versions are `0.x` and every one of them may change the API; releases are published
to Maven Central, see [Consuming a release](#consuming-a-release).

<!--- TOC -->

* [Modules](#modules)
* [Consuming a release](#consuming-a-release)
* [Building](#building)
* [The sample app](#the-sample-app)
* [Host requirements](#host-requirements)
* [Documentation](#documentation)
* [Copyright & License](#copyright-license)

<!--- END -->

## Modules

Four published artifacts under `io.element.android`, one version, plus `element-call-bom` to pin them together:

| Artifact | Project | What it is |
| :--- | :--- | :--- |
| `element-call-api` | `call/api` | the contract: controller, ports, state types, options |
| `element-call` | `call/impl` | the stack, the controller, the foreground service, the Rust core wrapper; no Compose |
| `element-call-ui` | `call/ui` | the call screen (`ElementCallActivity`), the minimized bar, picture-in-picture, style port |
| `element-call-test` | `call/test` | fakes and fixtures for hosts' tests, and the colour-bar test pattern |
| not published | `sample` | the harness: a Compose app over the fakes, a host Activity and the instrumented tests |

See [AGENTS.md](AGENTS.md) for the boundaries between them.

## Consuming a release

The artifacts are on Maven Central, and so is the `matrix-rust-rtc` core they depend on,
`io.element.android:matrix-rtc-android`. With `mavenCentral()` among the repositories, through the BOM so one
version pins the four:

```kotlin
implementation(platform("io.element.android:element-call-bom:<version>"))
implementation("io.element.android:element-call-ui")
implementation("io.element.android:element-call")
testImplementation("io.element.android:element-call-test")
```

The core's version is fixed by the library's metadata; a host never names it. An unreleased build is consumed
from the local Maven repository instead ([docs/local_stack.md](docs/local_stack.md), layer 3).

**From a GitHub release instead.** Each [release](https://github.com/element-hq/element-call-android/releases) also
carries the artifacts as assets, with their module metadata, POMs and sources, and a `SHA256SUMS`, so that a build
can resolve them straight from the release, a fork's included. The core still comes from Maven Central:

```kotlin
dependencyResolutionManagement {
    repositories {
        ivy {
            url = uri("https://github.com/element-hq/element-call-android/releases/download")
            patternLayout { artifact("v[revision]/[artifact]-[revision](-[classifier]).[ext]") }
            metadataSources { gradleMetadata() }
            content {
                includeModule("io.element.android", "element-call-bom")
                includeModule("io.element.android", "element-call-api")
                includeModule("io.element.android", "element-call")
                includeModule("io.element.android", "element-call-ui")
                includeModule("io.element.android", "element-call-test")
            }
        }
        google()
        mavenCentral()
    }
}
```

## Building

```
./gradlew assemble test runQualityChecks
```

The `matrix-rust-rtc` core comes from Maven Central, at the version in `gradle/libs.versions.toml`.
[docs/local_stack.md](docs/local_stack.md) explains how to build against a local core, and how to work on the core,
this library and Element X at once.

## The sample app

`sample/` is how the UI is developed without Element X: a Compose app over the fakes, with no server, no login and
no camera. Every row of its picker opens a call - one to one, a group with a spotlight, nine people with a paging
strip, a shared screen, the minimized bar, and the connecting, failed and permission states - with colour bars where
a camera would be, drawn through the real renderer. Its controls do what they say (mute mutes, minimize minimizes,
into picture-in-picture for a video call), a switch overrides the style with a deliberately loud one, and "Answer on
the lock screen" opens a call over the keyguard five seconds later, through a full-screen notification.

```
./gradlew :sample:installDebug
adb shell am start -n io.element.android.call.sample/.SampleActivity --es fixture group   # or any SampleFixture key
./gradlew :sample:connectedDebugAndroidTest                                                # the gesture and pixel tests
```

## Host requirements

Numbered so an integration can be checked against them. Items marked *pending* are settled when the corresponding
code lands.

1. `minSdk` 24 or higher.
2. ABIs `armeabi-v7a`, `arm64-v8a`, `x86_64`. There is no `x86` build of the core; a host that ships `x86` must
   exclude it or accept that the call is unavailable there.
3. A `MatrixBackend` over the host's own Matrix client, handed to `ElementCallStack.Builder`. The sample's
   `SdkMatrixBackend` is one over the Rust SDK ([docs/INTEGRATION.md](docs/INTEGRATION.md), §3).
4. The call screen is the library's `ElementCallActivity`, on top of the host's Activity. It is shown over the lock
   screen while a call is live, so a call answered on a locked phone never shows the host's Activity. The host:
   - implements `ElementCallActivity.Host` on its `Application`: the controller; `leaveCallScreenIntent`, the
     Activity the call screen leaves for; `onCallActivityCreated`, which calls
     `ElementCallPictureInPicture.attach(activity, controller)` and applies anything every Activity of the host
     gets, such as `FLAG_SECURE`; and `CallScreenContent`, for the style;
   - wraps its content in `ElementCallOverlay`, which draws the minimized bar and opens the call screen whenever the
     call is maximized while the host is in front;
   - calls `ElementCallActivity.start(context)` where nothing of the host is in front (answering from a ringing
     screen), and sets `ElementCallNotificationConfig.contentIntent` to `ElementCallActivity::pendingIntent`.

   Minimizing asks the keyguard first. A video call then shrinks into picture-in-picture over the host's Activity;
   an audio call, or one refused picture-in-picture, leaves for the host's Activity with the bar. The host's own
   app lock applies at that Activity, never to a live call. The host Activity needs no picture-in-picture
   attribute.
5. Screen sharing is off by default. A host turns it on with `ElementCallOptions(isScreenSharingEnabled = true)`
   and, in the same change, adds `FOREGROUND_SERVICE_MEDIA_PROJECTION` and the `mediaProjection` type to
   `ElementCallForegroundService` in its own manifest, with `tools:node="merge"`; the library's service declares
   only `microphone|camera|mediaPlayback`. That type is Play-reviewed, so the library does not declare it, and without it the
   first share is a `SecurityException` on Android 14+.
   `ElementCallOptions(isSfuFallbackEnabled = true)`, also off, lets a call whose own media server is down borrow another
   member's; turn it on only where those servers accept users from other homeservers.
6. Optional, and worth it if the host's client can tell: `controller.reportConnectivity(isOnline)`, `false` when its
   Matrix client goes offline and `true` once a request has succeeded again, not when sync merely starts. The call then
   says "your server is unreachable" at once and retries its sends the moment the server is back; without it, it
   notices at its next send.

## Documentation

- [AGENTS.md](AGENTS.md): boundaries, commands, conventions.
- [docs/local_stack.md](docs/local_stack.md): the local development stack.
- [docs/screenshot_testing.md](docs/screenshot_testing.md): the Paparazzi screenshot tests.
- [RELEASING.md](RELEASING.md): versioning, cutting a release, and what must never be published.
- [CHANGES.md](CHANGES.md): the changelog.
- [CONTRIBUTING.md](CONTRIBUTING.md): how to submit a change.

## Copyright & License

Copyright (c) 2026 Element Creations Ltd.

This software is dual licensed by Element Creations Ltd (Element). It can be used either:

(1) for free under the terms of the GNU Affero General Public License (as published by the Free
Software Foundation, either version 3 of the License, or (at your option) any later version); OR

(2) under the terms of a paid-for Element Commercial License agreement between you and Element (the
terms of which may vary depending on what you and Element have agreed to).

Unless required by applicable law or agreed to in writing, software distributed under the Licenses is
distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or
implied. See the Licenses for the specific language governing permissions and limitations under the
Licenses.
