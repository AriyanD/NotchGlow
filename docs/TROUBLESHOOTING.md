# Troubleshooting installation and notifications

## Which APK should I install?

For normal use, download the versioned **NotchGlow-<version>.apk** asset from the repository's [official GitHub Releases](https://github.com/AriyanD/NotchGlow/releases) page. Do not install the ZIP archive that GitHub may provide around an Actions artifact. Actions artifacts are temporary CI outputs for testing.

## HyperOS or Android blocks installation

1. Confirm that the APK came from the official repository Releases page.
2. Allow installation from the specific source app (browser or file manager) that opened the APK.
3. Review any Play Protect or Xiaomi security warning and verify the source. Do not permanently disable device security protections.
4. If Android still reports that the app cannot be installed, record the exact message and Android/HyperOS version.

## Notifications do not show the ring

- Confirm that Notification access is enabled for NotchGlow.
- Confirm that the NotchGlow Accessibility service is enabled.
- Use the in-app test to distinguish a rendering/overlay problem from a notification-listener problem.
- Review battery restrictions and enable Autostart where the device provides it.
- On Xiaomi/HyperOS/MIUI, check background pop-up and lock-screen permissions if present.

## The ring appears in the wrong position

Cutout geometry differs across devices. Check the phone's cutout/display settings and adjust the ring position, size and thickness controls in NotchGlow.

## The whole display lights up

The black-background technique is intended primarily for AMOLED/OLED panels. LCD backlights can illuminate the entire screen.

## Release signing

Public releases require these repository Actions secrets:

- `RELEASE_KEYSTORE_BASE64`: Base64-encoded keystore file
- `RELEASE_KEYSTORE_PASSWORD`: keystore password
- `RELEASE_KEY_ALIAS`: key alias
- `RELEASE_KEY_PASSWORD`: key password

Never commit the keystore or passwords. Keep a secure backup of the same keystore for future app updates; Android only accepts an in-place update when the signing identity matches.