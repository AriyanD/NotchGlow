# NotchGlow

NotchGlow is a notification-light app for Android phones with a punch-hole or display notch. It draws a configurable glowing ring around the front-camera cutout when a notification arrives while the display is off. It is designed with Xiaomi, HyperOS and MIUI devices in mind, but may work on other Android devices whose cutout and lock-screen behavior are compatible.

<p align="center">
  <img src="docs/media/poster-1-features-animated.webp" alt="NotchGlow animated feature overview" width="100%">
</p>

**Prepared release:** 1.3.1 (pending signed publication)  
**Android requirement:** Android 10 (API 29) or newer  
**Application ID:** `app.notchglow`

## 💜 Support NotchGlow

NotchGlow is free and built in spare time. If it is useful to you and you would like to support further development:

<div align="center" dir="ltr">

<table width="100%">
<tr>
<td width="33%" align="center" valign="top">

<b dir="ltr">USDT · TRC-20</b><br><sub dir="ltr">TRON network</sub><br>&nbsp;<br>
<img src="https://raw.githubusercontent.com/AriyanD/SpeakCoach/main/docs/QR/Tron.jpg" width="180" alt="TRON donation QR"><br>&nbsp;<br>
<sub>TA1Sy5jxd1EM6tMiuAV186ginYpVCdE6TP</sub>

</td>
<td width="33%" align="center" valign="top">

<b dir="ltr">BNB · BEP-20</b><br><sub dir="ltr">BNB Smart Chain</sub><br>&nbsp;<br>
<img src="https://raw.githubusercontent.com/AriyanD/SpeakCoach/main/docs/QR/BNB.jpg" width="180" alt="BNB Smart Chain donation QR"><br>&nbsp;<br>
<sub>0x8417CBbeafDB90Cd92105DEA44eEEb2434901b39</sub>

</td>
<td width="33%" align="center" valign="top">

<b dir="ltr">Rial · CoffeeBede</b><br><sub dir="ltr">Donate in rials</sub><br>&nbsp;<br>
<a href="https://www.coffeebede.com/ariyand"><img src="https://raw.githubusercontent.com/AriyanD/SpeakCoach/main/docs/QR/coffeebede.png" width="180" alt="CoffeeBede donation QR"></a><br>&nbsp;<br>
<a href="https://www.coffeebede.com/ariyand"><b dir="ltr">☕ Buy me a coffee</b></a>

</td>
</tr>
</table>

<sub dir="ltr">⚠️ Always choose the matching network in your wallet; a transfer on the wrong network can be lost.</sub>

</div>

Support is entirely optional. Starring the repository, reporting bugs and sharing the app with a friend help just as much. 💜

> NotchGlow relies on Android notification access and an Accessibility overlay service. The Accessibility service is used as the overlay host; it does not inspect screen content. Notification access is required to detect incoming notifications and apply your rules.


## Features

- Notification ring around the camera cutout, rather than a conventional full-screen notification light.
- Per-app color rules, with a default color for apps without a custom rule.
- Multiple visual styles, including LED, Neon, Soft, Tungsten, Electric, Crystal, Frosted and Liquid.
- Motion effects such as pulse and sweep, with appearance and motion settings that can be combined.
- Fine control over ring size, thickness, spacing, position and other appearance settings.
- Per-app appearance and ring configuration, including multi-color and nested-ring options where supported.
- Updated Pixel Art experience with a refreshed collection of built-in designs, a 25-colour palette and pan/pinch-to-zoom canvas navigation.
- Create your own custom animations with an AI chatbot: describe a scene, generate its animation JSON, then import it into NotchGlow.
- Three notification display modes with different screen-on and battery-use trade-offs.
- Refined LED glow rendering shared by the Pixel Art preview and notification ring.
- AI-assisted Pixel Art: describe an image in an AI chat and import the generated design.
- Preview and test actions to check the appearance before relying on live notifications.
- Background recovery support to help restore notification monitoring after device restarts or app updates.

<p align="center">
  <img src="docs/media/poster-2-contacts-animated.webp" alt="NotchGlow per-contact notification color settings" width="100%">
</p>


## AI-assisted Pixel Art

NotchGlow can turn a written idea into a design for its built-in Pixel Art matrix with the help of an AI chat assistant. You do not need to draw every pixel by hand:

1. Open **Pixel Art** in NotchGlow and find the **AI-assisted design** section.
2. Tap **Copy prompt**. The copied prompt explains the required JSON structure and asks the AI to create a downloadable file named `pixel-art.json`.
3. Paste the prompt into an AI chat that can create downloadable files. At the end of the prompt, replace the `Design request` placeholder with a description of the image you want. Be specific about the subject, pose, colors and visual style.
4. The default canvas is **20 × 20**. To use a custom size, enter the desired row count after `Length (rows):` and column count after `Width (columns):` in the human-user note inside the prompt. Each dimension must be between **3 and 60**; leave both blank to use 20 × 20.
5. Ask the AI to provide the result as the downloadable `pixel-art.json` file. Save that file to your device.
6. Return to NotchGlow, tap **Import pixel art**, and select the JSON file. The design is loaded onto the editor canvas; review it and tap **Save** to add it to your Saved gallery.

The prompt requests a compact grid, a color palette and a short design name in the format the app understands. The AI service is external to NotchGlow, so the quality of the result depends on the prompt and the AI model. If the AI chat cannot create file attachments, use an AI chat with file-generation support rather than pasting an ordinary text response into the import picker.

The exact appearance and availability of some effects depend on the phone's display cutout, Android version and device manufacturer's system modifications.

<p align="center">
  <img src="docs/media/poster-3-pixel-art-a.webp" alt="NotchGlow Pixel Art editor and AI-assisted pixel design" width="100%">
</p>

## How it works

1. Android's Notification Listener receives notification events.
2. NotchGlow resolves the ring configuration using the app-specific rule and the configured defaults.
3. The overlay service positions a custom view around the display cutout and renders the selected colors and effects.
4. When a notification arrives while the display is off, NotchGlow may wake the display with a black overlay so the ring can be visible.

## Play Protect and installation safety

NotchGlow uses Android's **Notification access** to detect incoming notifications and an **Accessibility service** to host its visual overlay. These are sensitive capabilities, but they are required for the app's core features; the Accessibility service is used to display the overlay and is not intended to inspect screen content.

Google Play Protect may show an **“App blocked to protect your device”** warning when an app is installed directly from an internet source (such as a browser or file manager) and requests sensitive permissions that are commonly abused by malicious apps, including notification access or Accessibility. This type of warning can be related to Android's sideloading protections and does **not, by itself, establish that NotchGlow contains malware**. However, it should not be ignored: only install an authentic build from this repository's official Releases page, and verify that the release is published by the NotchGlow project.

Google Play Protect may block installation of an APK downloaded outside Google Play. If Android blocks the installation and the only way your device offers to continue is to temporarily turn off Play Protect, understand that this reduces your device's protection and is not the safest option. Only consider doing this if you have downloaded the APK from this repository's official Releases page and trust the source. Turn Play Protect back on immediately after installation.

## Installation

1. Download the latest **NotchGlow-<version>.apk** from the [GitHub Releases](https://github.com/AriyanD/NotchGlow/releases) page.
2. Open the downloaded APK on your phone and approve installation from that source if Android asks.
3. Launch NotchGlow and follow the in-app setup guide.
4. Grant **Notification access** and enable the **NotchGlow Accessibility service**.
5. On Xiaomi/HyperOS/MIUI, allow Autostart, set battery usage to **No restrictions**, and permit background pop-ups / lock-screen display when those options are available on your software version.
6. Use the in-app preview or test action to check the ring position and appearance.

Only install APKs from this repository's official Releases page. A GitHub Actions artifact is a temporary build for testing and is not the recommended public download.

## Important device settings

Android manufacturers apply different background restrictions. If notifications stop appearing after some time, review the following settings:

- **Notification access:** must remain enabled for NotchGlow.
- **Accessibility:** keep the NotchGlow service enabled; it hosts the overlay.
- **Battery:** disable aggressive battery restrictions for NotchGlow if the device offers that option.
- **Autostart:** enable it on Xiaomi/HyperOS/MIUI devices when available.
- **Background pop-ups / lock screen:** allow these permissions if your ROM requires them for overlays.

Menu names vary by Android and HyperOS/MIUI version. Do not disable system security protections globally.

## Display and compatibility notes

- The black-background technique is most effective on **AMOLED/OLED** displays. On LCD screens, the backlight may illuminate the entire panel, so the effect will not look like a small isolated LED.
- Android does not allow an ordinary overlay to draw on a fully sleeping display. NotchGlow therefore uses a controlled screen-wake/black-overlay approach. Whether it appears above the lock screen depends on the device and ROM.
- Cutout geometry and camera placement differ between phones. Automatic cutout detection may need manual adjustment on some devices or when a manufacturer changes the cutout presentation.
- Some manufacturers may stop background services despite the recommended settings. Behavior must be validated on the actual device.
- NotchGlow requires Android 10 or later (API 29+).

## Build from source

Requirements: Android Studio with a compatible Android SDK, JDK 17, and Gradle 8.11.1 (the version used by repository workflows).

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

On Windows, use `gradlew.bat` instead of `./gradlew`.

The GitHub Actions build workflow also creates debug and release-variant APKs for CI validation. These are test artifacts, not the official public release.

## Official release and signing

Public releases are created from version tags such as `v1.3.1`. The release workflow verifies the persistent signing secrets, signs the APK with the project's dedicated release keystore, runs unit tests, builds the release APK, and attaches a versioned file such as **NotchGlow-v1.3.1.apk** to the GitHub Release.

Required repository Actions secrets:

- `RELEASE_KEYSTORE_BASE64`
- `RELEASE_KEYSTORE_PASSWORD`
- `RELEASE_KEY_ALIAS`
- `RELEASE_KEY_PASSWORD`

Keep the keystore and its passwords private. Never commit them to the repository or use a temporary/debug key for a public release. Keep a secure backup of the release keystore: future updates must be signed with the same key to install as updates over an existing release.

## Troubleshooting

- **No ring appears:** confirm Notification access and Accessibility are enabled, then run the in-app test.
- **Works in preview but not for notifications:** check notification access, app-specific notification rules and battery restrictions.
- **Stops after reboot:** enable Autostart where available and check that Android has not disabled the Accessibility service.
- **Ring is misplaced:** check the device's cutout settings and adjust the ring position/size controls.
- **Whole screen glows:** this is a limitation of LCD backlights; AMOLED/OLED is recommended.
- **APK cannot be installed:** download the APK again from the official Releases page and allow installation from the app used to open it. Do not permanently disable Play Protect or other security features.

## Custom animations and example scenes

To create an animation, open **Visual effects → Add new animations**, copy the prompt into an AI chat, then import the returned JSON with **Import animation**. The in-app prompt now explicitly distinguishes node types from geometric shape names, requires all motion fields to be nested inside `motion`, and defines keyframes as node-level properties. It also asks the AI to validate the complete hierarchy and animation before returning the JSON.

These ready-made JSON examples are available to download and import. They are documentation examples, not automatically installed app presets, and they do not use a personal-animation slot unless you import them:

- [Living Aquarium](https://raw.githubusercontent.com/AriyanD/NotchGlow/custom-scene-engine-next/docs/examples/living-aquarium-scene.json): a scene with a swimming fish and environmental details built from generic shapes and paths.
- [Moonlit Firefly](https://raw.githubusercontent.com/AriyanD/NotchGlow/custom-scene-engine-next/docs/examples/moonlit-firefly-scene.json): a firefly with moving wings, a glowing abdomen, a tangent-aligned flight path and individually authored glowing details.
- [Skyfire Dragon](https://raw.githubusercontent.com/AriyanD/NotchGlow/custom-scene-engine-next/docs/examples/ai-scene-showcase.json): a detailed dragon with articulated wings, a looping flight path, layered lighting and configurable ring/color assignments.

Download a JSON file and select it through **Import animation**. The examples use only generic groups, shapes, paths and motion. The engine has no built-in water, bubble or particle elements; the AI must author every detail using the general scene tools.

Orbiting subjects automatically face along their path tangent, and unsafe root-level orbit radii are increased using the subject bounds to keep artwork clear of the camera cutout. To connect scene elements to the app's appearance controls, use `ringIndex` (0-3) for nested-ring count/colors and `segmentIndex` (0-7) for multi-color sections. Group assignments are inherited by child shapes; untagged elements keep their authored colors.

## Project structure

| Path | Purpose |
| --- | --- |
| `app/src/main/java/app/notchglow/service/RingNotificationListener.kt` | Receives notification events and resolves notification colors |
| `app/src/main/java/app/notchglow/service/RingAccessibilityService.kt` | Hosts and manages the overlay |
| `app/src/main/java/app/notchglow/ring/RingView.kt` | Cutout positioning, ring drawing and animation |
| `app/src/main/java/app/notchglow/data/RingSettings.kt` | Persisted ring and per-app settings |
| `app/src/main/java/app/notchglow/ui/MainScreen.kt` | Settings, preview and Pixel Art interface |
| `.github/workflows/build-apk.yml` | CI tests and APK artifacts |
| `.github/workflows/release.yml` | Signed, versioned GitHub Releases |

## 💜 Support NotchGlow

NotchGlow is free and built in spare time. If it is useful to you and you would like to support further development:

<div align="center" dir="ltr">

<table width="100%">
<tr>
<td width="33%" align="center" valign="top">

<b dir="ltr">USDT · TRC-20</b><br><sub dir="ltr">TRON network</sub><br>&nbsp;<br>
<img src="https://raw.githubusercontent.com/AriyanD/SpeakCoach/main/docs/QR/Tron.jpg" width="180" alt="TRON donation QR"><br>&nbsp;<br>
<sub>TA1Sy5jxd1EM6tMiuAV186ginYpVCdE6TP</sub>

</td>
<td width="33%" align="center" valign="top">

<b dir="ltr">BNB · BEP-20</b><br><sub dir="ltr">BNB Smart Chain</sub><br>&nbsp;<br>
<img src="https://raw.githubusercontent.com/AriyanD/SpeakCoach/main/docs/QR/BNB.jpg" width="180" alt="BNB Smart Chain donation QR"><br>&nbsp;<br>
<sub>0x8417CBbeafDB90Cd92105DEA44eEEb2434901b39</sub>

</td>
<td width="33%" align="center" valign="top">

<b dir="ltr">Rial · CoffeeBede</b><br><sub dir="ltr">Donate in rials</sub><br>&nbsp;<br>
<a href="https://www.coffeebede.com/ariyand"><img src="https://raw.githubusercontent.com/AriyanD/SpeakCoach/main/docs/QR/coffeebede.png" width="180" alt="CoffeeBede donation QR"></a><br>&nbsp;<br>
<a href="https://www.coffeebede.com/ariyand"><b dir="ltr">☕ Buy me a coffee</b></a>

</td>
</tr>
</table>

<sub dir="ltr">⚠️ Always choose the matching network in your wallet; a transfer on the wrong network can be lost.</sub>

</div>

Support is entirely optional. Starring the repository, reporting bugs and sharing the app with a friend help just as much. 💜
