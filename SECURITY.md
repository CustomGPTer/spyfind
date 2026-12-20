# SpyFind security

This page explains how SpyFind looks for spyware and hidden cameras, in plain terms, with pointers to the code so anyone can check it.

## What SpyFind does

- **Stalkerware check.** Compares the apps on your phone with the Echap stalkerware indicators list (CC BY 4.0), on the phone (`scan/SpywareScanner.kt`).
- **Network and Bluetooth scans.** Lists devices on your own Wi-Fi and nearby Bluetooth devices that might be cameras or trackers.
- **Lens finder.** Uses the camera, on the phone, to help spot reflections from hidden camera lenses.

## What goes online

Only devices on your own network during a scan, and torusapps.com when you ask for updates or a newer stalkerware list. Nothing about you is sent.

## What SpyFind keeps

Results stay on the phone. An optional fingerprint or screen-lock check guards the app, and Android backup is switched off.

## Permissions

Location (Android needs it for Wi-Fi and Bluetooth scans), Wi-Fi and Bluetooth, camera (lens finder), the list of installed apps (stalkerware check), notifications, a foreground service for longer scans, and fingerprint (optional). No adverts, trackers or analytics.

## Check the APK matches this code

Every release is checked automatically: the **Verify release** workflow builds SpyFind from this source and compares every file inside the published APK with its own build. The only files allowed to differ are the signature files, which only the original signing key can make, and Android's start-up speed hints in `assets/dexopt/`, which the build tools write slightly differently on each machine. You can run the same check yourself with `.github/verify_apk.py`.

## Reporting a problem

If you find a security problem, please email **hello@torusapps.com** with "SpyFind security" in the subject, rather than opening a public issue. Reports are read by the developer, and confirmed issues are fixed and credited (with your permission) on torusapps.com.
