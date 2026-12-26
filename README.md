# TVBridge

TVBridge is a new Android mobile + Android TV file-sharing project.

## Current scaffold (v0.1.0)
- One Android app entry point for phone and Android TV launchers.
- Responsive Compose layout for narrow and wide screens.
- Locally persisted human-readable device ID (`TVB-XXXX-XXXX`).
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
The current ID is persisted in app-private preferences and survives normal launches and app updates. Clearing app data or reinstalling can remove it. A recoverable permanent identity requires a secure account/recovery mechanism and server-side registration.

## Build
Open this folder in Android Studio with JDK 17 and Android SDK 35, then sync Gradle and build the `app` module.
