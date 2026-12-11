# NotchGlow

A notification "LED" for punch-hole / notch phones (primarily **Xiaomi / HyperOS / MIUI**).
Instead of waking the whole screen, a colored ring lights up **around the front camera cutout**.
The color can be set **per app**.

> Status: v1.0.0 candidate on `New4`. UI polish, ring-effect fixes and preview responsiveness are being validated by CI; real-device testing is still required.

## How it works

```
NotificationListenerService ──► resolves color (per-app rule → notification accent → default)
            │
            ▼
AccessibilityService (overlay host) ──► RingView (TYPE_ACCESSIBILITY_OVERLAY)
            │                              • reads DisplayCutout bounds (or manual calibration)
            │                              • animates a ring: pulse / sweep / solid
            └─ screen off? → wake lock + black background ⇒ on AMOLED only the ring emits light
```

| Part | File |
|---|---|
| Receives notifications, picks color | `service/RingNotificationListener.kt` |
| Shows/hides the overlay, wakes screen | `service/RingAccessibilityService.kt` |
| Ring drawing + cutout detection | `ring/RingView.kt` |
| Settings & per-app rules | `data/RingSettings.kt` |
| Settings UI (Compose) | `ui/MainScreen.kt` |
| Permission + Xiaomi settings shortcuts | `util/Permissions.kt` |

## Behavior notes

- The light is for a **dark, sleeping display only**. If the screen is already on and showing the lock screen when a notification arrives, NotchGlow stays out of the way. The display state is captured by the listener at the moment the notification is posted (`RingRequest.screenOffAtPost`), and the overlay service only makes an exception for a session it started itself (e.g. a second notification arriving during a ring).
- Visual effects: LED, Neon, Soft, Tungsten, Electric, **Crystal** (quartz-like cluster of hexagonal prisms growing outward from the camera; their height follows the *Cutout radius* slider), **Frosted** (frosted-glass band with grain and a moving sheen) and **Liquid** (a flowing, sloshing liquid ring with droplets). Frosted and Liquid animate continuously while visible.

## Build

Open the folder in Android Studio (Ladybug or newer), or:

```bash
gradle wrapper --gradle-version 8.11.1   # once, generates ./gradlew
./gradlew assembleDebug
```

CI (`.github/workflows/build-apk.yml`) runs unit tests and builds debug and release APK artifacts. Public releases are published from `v*` tags by `.github/workflows/release.yml`.

## Setup on the phone

1. Install the APK, open NotchGlow.
2. Enable **Notification access** and the **Accessibility service** (used only to host the overlay; it reads nothing).
3. Xiaomi: allow **Autostart**, set battery to **No restrictions**, and in app permissions allow **"Display pop-up windows while running in the background"** / **"Show on lock screen"**.
4. Use **Test now** and **Test in 5 s** (then lock the screen) to try it.

## Known limitations / open questions

- **Black-background trick only works well on AMOLED.** On LCD phones the backlight will light the whole panel.
- **Screen-off behavior is the hard part.** An overlay window can't draw on a sleeping display, so we wake the screen with a black overlay. Whether the overlay is visible *above the lock screen* varies by OS version/ROM — needs on-device testing. Alternatives to explore: a `showWhenLocked` + `turnScreenOn` Activity, full-screen-intent notification, AOD integration.
- Cutout detection relies on `DisplayCutout`; some Xiaomi ROMs with "hide cutout" enabled report odd bounds → use manual calibration (settings exist in `RingSettings`, UI still TODO).
- Not Play-Store friendly (AccessibilityService used for a non-accessibility purpose). Target: GitHub Releases. The app's update link opens the latest official GitHub release.

## Roadmap

- [ ] Manual calibration screen (drag/resize ring over the cutout)
- [ ] Hex color picker, per-contact / per-channel / per-keyword rules
- [ ] Respect Do Not Disturb, quiet hours, importance level
- [ ] Persian (fa) translation + RTL polish
- [ ] Lock-screen / AOD strategy experiments (see above)
- [ ] Landscape support, multiple/odd cutout shapes
- [ ] Ring brightness control, more animations
- [ ] Unit tests for color resolution; instrumented tests for overlay
- [ ] Migrate settings to DataStore; export/import settings

## License

MIT
