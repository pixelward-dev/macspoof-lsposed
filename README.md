# MacSpoof LSPosed

An LSPosed module that automatically assigns a new Wi-Fi MAC address when reconnecting.

Latest version: v0.1.3

## Changes in v0.1.3

- Fixed a crash when tapping Random.
- Added a Refresh button.
- Automatically generates a new MAC address on reconnect.
- Includes a 5-second guard to avoid repeated changes during reconnect.
- Runs with the **System Framework** scope.
- Requires a soft reboot after enabling the module.

## Installation

1. Install the APK from the latest release.
2. Give the app root access.
3. Enable the module in LSPosed (Vector).
4. Set the scope to **System Framework**.
5. Soft reboot the device.
6. Reconnect to Wi-Fi to apply a new MAC address.

## Tested on

- Pixel 9 Pro
- Vector LSPosed

## Notes

- Behavior may vary by device, ROM, and LSPosed implementation.
- Disable the module and soft reboot to return to the previous behavior.
- Note: Android 16 Developer options already includes a "Wi-Fi non-persistent MAC randomization" option, which may make this module unnecessary on devices that have it. This module differs mainly by providing a manual button to generate a new MAC on demand and a log of changes.
- Source is now included in this repository. Building with build.sh requires the libxposed API dependency (libs/libxposed-api-101.0.1.aar), which is not included in the repo.

