# TVBridge

TVBridge is an Android phone + Android TV file-sharing app.

## Current implementation (v0.2.0 LAN preview)
- Android Keystore-backed EC P-256 installation identity and readable TVB address.
- Same-Wi-Fi device discovery and service advertisement using Android NSD.
- Direct TCP transfer between discovered TVBridge devices.
- Receiver-side Accept / Reject prompt (60-second request window).
- Single-file transfer using Android's document picker.
- Live byte and percentage progress on sender and receiver.
- SHA-256 file-integrity verification.
- Android 10+ receiver saves to the public `Downloads/TVBridge` folder.
- Android 6–9 fallback saves in the app-specific external Downloads/TVBridge folder.

## Current limitations — not a finished release
- This is the first LAN-transfer milestone. Both devices must have TVBridge open, remain on the same Wi-Fi network, and be reachable from each other. Some guest Wi-Fi networks/router client-isolation settings block device-to-device traffic.
- Only one file is sent per request. Queue, multi-select, pause/resume, retry, transfer history, and background receiving are not implemented yet.
- The LAN protocol currently uses a direct TCP socket and SHA-256 integrity checking; payload encryption and peer authentication are not yet implemented. Use trusted Wi-Fi only until the secure transport stage is complete.
- Internet/remote transfer, signalling, STUN/TURN, and permanent online presence are not implemented. Supabase integration is intentionally postponed.
- Android TV remote navigation and TV-specific testing still need validation.
- Progress is based on acknowledged chunks; speed and remaining-time display are planned for a later UI pass.

## Planned next stages
1. Test and harden LAN discovery/transfer across phone and Android TV.
2. Add authenticated/encrypted transport, multi-file queue, pause/resume/cancel/retry, and transfer history.
3. Add foreground/background receiving and robust notification handling.
4. Add Internet transfer with signalling and TURN relay configuration.
5. Complete Android TV remote-focused UI and release validation.

## Identity caveat
The device address is derived from a non-exportable EC P-256 key in Android Keystore. It remains stable across normal launches and app updates while the key remains available. Clearing app data or uninstalling may remove the key and change the address. The address is an identifier, not a secret or proof of identity.

## Build
The GitHub Actions workflow builds a debug APK using JDK 17 and Android SDK 35. Debug APKs are available as the `TVBridge-debug` artifact in the Actions run.
