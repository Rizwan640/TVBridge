# TVBridge

TVBridge is a new Android mobile + Android TV file-sharing project.

## Current scaffold (v0.1.0)
- One Android app entry point for phone and Android TV launchers.
- Responsive Compose layout for narrow and wide screens.
- Android Keystore-backed EC P-256 identity key (non-exportable private key).
- Human-readable device address derived from the SHA-256 public-key fingerprint (`TVB-XXXX-XXXX-XXXX`).
- Challenge-signing helper for future authenticated server registration.
- Receiver address input with format validation.
- Dark, minimal interface with warm gold accent.

## Important status
This is an early UI/identity scaffold, **not a working transfer application yet**. The Connect button currently validates the address format only. No online registry, signalling server, STUN/TURN, pairing, or file transfer is connected yet.

## Planned architecture
1. Device identity: Android Keystore-backed keypair; server stores public key and device presence.
2. Registry/API: register and resolve permanent TVBridge IDs.
3. Signalling: authenticated connection requests and receiver approval.
4. Connectivity: WebRTC ICE with STUN; TURN relay fallback when direct P2P is unavailable.
5. Transfer: encrypted chunked streaming, checksums, resumable transfer manifests, bounded disk buffering.
6. Storage: Android Photo Picker / SAF on sender; app-selected destination on receiver.
7. UX: transfer queue, pause/resume/cancel, retry, storage checks, TV remote navigation.

## Identity caveat
The current address is derived from a non-exportable EC P-256 key stored in Android Keystore. It remains stable across normal launches and app updates as long as the Keystore key remains available. Clearing app data or uninstalling the app can remove the app-scoped key on typical Android devices, which changes the address if a new key is generated. This is not yet cross-device or reinstall recovery. That requires a secure account/recovery mechanism and server-side registration. The 60-bit readable fingerprint is an identifier, not an authentication secret; future server registration must verify a signed one-time challenge and enforce uniqueness.

## Build
Open this folder in Android Studio with JDK 17 and Android SDK 35, then sync Gradle and build the `app` module.
