<p align="center"><img src="screens/spyfind-icon.svg" width="96" height="96" alt="SpyFind icon"></p>

<h1 align="center">SpyFind</h1>

<p align="center"><b>Finds hidden cameras, trackers and spyware.</b><br>A free Android app. No adverts, no tracking.</p>

<p align="center"><a href="https://torusapps.com/spyfind/"><b>Download SpyFind APK</b></a> &nbsp;·&nbsp; <a href="https://torusapps.com/apps/">All Torus apps</a> &nbsp;·&nbsp; <a href="https://torusapps.com/spyfind/privacy/">Privacy policy</a></p>

<p align="center"><img src="screens/spyfind-1.webp" width="220" alt="SpyFind screen 1"> <img src="screens/spyfind-2.webp" width="220" alt="SpyFind screen 2"> <img src="screens/spyfind-3.webp" width="220" alt="SpyFind screen 3"></p>

## Open source

SpyFind is free and open source under the [GNU GPL version 3](LICENSE), with the additional terms in [NOTICE](NOTICE). Anyone can read the code, check what it does and build it themselves.

- **Source code:** the [`SpyFind/`](SpyFind/) folder.
- **How it is secured:** [SECURITY.md](SECURITY.md) explains what it protects against and how.
- **Every release is checked:** the [Verify release](../../actions/workflows/verify.yml) workflow builds SpyFind from this code and confirms the published APK matches it file for file (apart from its signature).
- **Forks are welcome,** but they must keep the credit "Based on SpyFind by Jonathan Jackson – torusapps.com" in their About screen, use their own name and icon, and stay under GPL-3.0.
- **Questions and ideas:** [Torus Apps community](https://github.com/CustomGPTer/torus-community/discussions).

### Build it yourself

JDK 21 and the Android SDK:

```
cd SpyFind
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew :app:assembleRelease
python3 ../.github/verify_apk.py SpyFind.apk app/build/outputs/apk/release/app-release-unsigned.apk
```

Without the signing files the build is left unsigned. The last line compares your build with an APK downloaded from torusapps.com or the Releases page.

## About SpyFind

SpyFind sweeps a room for hidden cameras over Bluetooth and Wi-Fi, names AirTags and other trackers and warns you if one is travelling with you, and checks your phone for stalkerware. Nothing it finds leaves your phone.

### Hidden cameras

- **Wi-Fi camera scan:** Finds every device on the Wi-Fi, asks each one what it is, and marks cameras: those that answer camera searches, stream live video or match known camera makers.
- **Camera set-up hotspots:** Lists nearby Wi-Fi names that new cameras broadcast while they wait to be set up, with how close each one is.
- **Lens finder:** Uses the torch and the camera to pick out the tiny glint of a lens, with a strobe and colour filters to tell a lens from a sequin.
- **Infrared finder and magnetic scanner:** See the night-vision lights some cameras use, and find the magnets and coils inside chargers, clocks and smoke alarms.

### Trackers

- **Know what is near you:** AirTags and other Find My items, Samsung SmartTags, Tile, Chipolo and Google Find Hub tags are named, and SpyFind shows when one is away from its owner.
- **Tracker Watch:** Off until you switch it on. Every five minutes it listens briefly and warns you if the same tracker has been with you at several different places.
- **Find it and make it ring:** A hot and cold dial with Geiger clicks and vibration, and a button to make an AirTag or Find Hub tag play its sound.

### Your phone

- **Spyware app scan:** Checks every app against a published list of known stalkerware, by name and by signing certificate, then scores every other app for risky access.
- **Camera and mic alert:** Off until you switch it on. Tells you the moment any app turns the camera or microphone on.
- **Safety first:** Before anything is removed, SpyFind explains that removing spyware can alert the person who put it there, and points you to help.

### Everyday

- **Room Sweep:** Bedroom, bathroom, hotel room, rental, living room, changing room, office or car: a checklist of the places cameras are hidden and the tool to use for each.
- **Reports and history:** Every scan and sweep is kept on the phone and can be shared as a PDF report.
- **Trusted devices:** Mark your own earbuds, watch and router once, and they are never flagged again.
- **App lock, widget and tile:** A PIN or fingerprint lock, a home screen widget and a Quick Settings tile for Tracker Watch.

## Download the SpyFind APK

- **Official download:** [torusapps.com/spyfind](https://torusapps.com/spyfind/), with the app's screens, release notes and privacy X-ray.
- **From GitHub:** the APK is attached to each release on the [Releases page](https://github.com/CustomGPTer/spyfind/releases).
- **Needs:** Android 10 or later. **Works on:** phones, tablets, foldables.
- **Updates:** the free [Torus Apps](https://torusapps.com/torusapps/) app installs every Torus app and keeps them up to date.

## Privacy

| Adverts | Trackers | Internet access |
| :---: | :---: | :---: |
| None | None | Yes |

Full details: [privacy policy](https://torusapps.com/spyfind/privacy/) and [terms of use](https://torusapps.com/spyfind/terms/).

---

SpyFind is developed by Jonathan Jackson and is one of the free Android apps at [Torus Apps](https://torusapps.com/), all with no adverts and no tracking. Questions: [hello@torusapps.com](mailto:hello@torusapps.com).

If it's useful to you, you can [buy me a coffee](https://torusapps.com/coffee?from=github). Even one helps, and nothing is ever locked.
