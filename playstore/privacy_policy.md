# Memory Lights — Privacy Policy

**Effective date:** [insert launch date]

**Last updated:** [insert launch date]

---

## Summary

Memory Lights does not collect, store, or transmit any personal data. The app makes no network calls. All game data — high scores, settings, statistics — is stored locally on your device only.

## Data we collect

**None.** We do not collect:

- Personal information (name, email, phone, address)
- Device identifiers (advertising ID, IMEI, MAC, IP)
- Usage analytics or telemetry
- Crash reports
- Location data
- Photos, contacts, calendar, or camera access
- Any other data of any kind

## Data we share

**None.** We share nothing because we collect nothing.

## Data stored on your device

The app stores the following locally using Android's DataStore (a private app-only preferences mechanism):

- Your high scores (Standard mode and Memory Lights+ mode)
- Your settings (sound pack choice, vibration on/off, sound on/off, difficulty on/off, Memory Lights+ on/off, player timeout, practice mode, reverse mode)
- Your gameplay statistics (games played, average score, total score, best streak, current streak)
- Your optional custom sound recordings (if you use the "My Custom Sounds" feature), stored strictly as local audio files in app-private storage (`filesDir/custom_sounds/`)

This data never leaves your device. Custom sound recordings are explicitly excluded from Android cloud backup and device transfer. None of this data is backed up to our servers (we do not have servers). You can delete your custom recordings any time via the in-app **Reset All** button in **My Custom Sounds**, wipe scores via **Reset Score & Statistics**, or remove all app data by uninstalling the app or clearing app data in Android system settings.

## Permissions

Memory Lights requests two Android permissions:

- **`android.permission.VIBRATE`** - used to provide tactile feedback when you press a button. You can disable vibration in the app's top-bar toggle.
- **`android.permission.RECORD_AUDIO`** (optional) - requested only if and when you tap **Record** inside **My Custom Sounds** to record your own pad or error sound clips. Microphone access is never requested at app launch, and the app works normally without it. Recordings are processed and stored strictly on your device, excluded from cloud backup, and deleted when you clear them or uninstall the app.

The app does not request internet, location, storage, camera, contacts, or any other permission.

## Network use

The app makes no network calls. There is no connection to any server, no analytics endpoint, no remote configuration, no crash reporting service.

The only outbound action is the optional **Share** button on the game-over screen, which uses the Android share sheet to let you send a score image to other apps you choose. We do not see what you share or where you share it — that is entirely between you, the Android share sheet, and the destination app you pick.

## Children's privacy

Memory Lights is suitable for all ages and does not knowingly collect data from anyone, including children. The app is COPPA and GDPR-K compliant by virtue of collecting nothing.

## Third-party SDKs

**None.** The app's only third-party dependencies are open-source libraries used for game functionality (Jetpack Compose for UI, Koin for dependency injection, Kotlin coroutines for concurrency, Material 3 for design components). None of these libraries make network calls or collect data on the user's behalf.

## Changes to this policy

If a future version of Memory Lights adds any data collection (for example, optional Google Play Games leaderboards), this policy will be updated and the changes will be highlighted in the app's release notes before the change ships. By that point this policy will be revised to describe the new data flows in detail and obtain consent where required.

## Contact

Questions about this privacy policy? Email **[your email here]**.

---

## Hosting note (delete before publishing)

The Play Console requires a publicly accessible privacy policy URL. The simplest free option is GitHub Pages on this repo:

1. Move this file (rendered as HTML) to `docs/privacy.html` or use `.md` with Pages Markdown rendering.
2. Enable Pages: **Settings → Pages → Source: main branch → / (root) or /docs**.
3. URL becomes `https://guyguy2.github.io/MemoryLights/privacy.html`.
4. Paste that URL into Play Console → Store listing → Privacy policy.

Alternatives: Notion public page, your own domain, gist.github.com (rendered URL).
