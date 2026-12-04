<p align="center">
  <img src="playstore/icon_512.png" alt="Memory Lights app icon" width="128" height="128">
</p>

<h1 align="center">Memory Lights</h1>

<p align="center">
  A memory game for Android. Watch the lights flash a pattern, then repeat it.<br>
  Built with Kotlin, Jetpack Compose and Material 3.
</p>

<p align="center">
  <a href="https://play.google.com/store/apps/details?id=com.happypuppy.memorylights"><img alt="Get it on Google Play" src="https://img.shields.io/badge/Google%20Play-Download-414141.svg?logo=google-play&logoColor=white"></a>
  <a href="LICENSE"><img alt="License: MIT" src="https://img.shields.io/badge/license-MIT-blue.svg"></a>
  <img alt="Min SDK 31" src="https://img.shields.io/badge/minSdk-31-3DDC84.svg">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-7F52FF.svg">
  <img alt="Jetpack Compose" src="https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4.svg">
</p>

<p align="center">
  <img src="playstore/screenshots/01_player_repeating.png" alt="Gameplay" width="200">
  <img src="playstore/screenshots/02_six_button_gameplay.png" alt="Six-button mode" width="200">
  <img src="playstore/screenshots/06_game_modes.png" alt="Game modes" width="200">
  <img src="playstore/screenshots/03_game_over_share.png" alt="Game over and share card" width="200">
</p>

## About

Memory Lights is a modern take on the classic handheld memory game. The game plays a sequence of colored lights and sounds, and you repeat it. Every round adds one more step. It works fully offline, has no accounts, no ads and no tracking, and keeps all scores on the device.

## Features

**Game modes**
- **Classic**: the sequence grows until you miss.
- **Speed Blitz**: race to a fixed target level; your best time is saved.
- **Daily Challenge**: a deterministic daily sequence shared by every player for the calendar day, with daily best tracking.
- **4 or 6 buttons**: the standard four colors, or the six-color Memory Lights+ board.
- **Modifiers**: Reverse (repeat the sequence backward), Practice (wrong taps and inactivity timeouts replay the sequence instead of ending the game), Audio-Only, and a difficulty setting that speeds the game up as you climb.

**Sound and feel**
- Seven sound packs: Standard, Funny, Electronic, Retro, Musical, Nature and Sci-Fi.
- Vibration toggle and a master mute button.

**Polish and accessibility**
- Adjustable turn timeout with a visible countdown ring.
- Pause, replay the last sequence, and share a 1080x1080 score card.
- High score, full statistics and achievements.
- Optional shapes on the buttons for color-blind players.
- System Default, Light, Dark, and AMOLED Black themes with custom Space Grotesk & Plus Jakarta Sans typography, Jetpack SplashScreen API launch, edge-to-edge layout, 48dp touch targets and content descriptions.
- Screen-reader announcements for level, your turn and game over.

## Getting started

Install from [Google Play](https://play.google.com/store/apps/details?id=com.happypuppy.memorylights), or build from source.

**Requirements:** Android Studio (recent stable), JDK 17 or newer, and an Android 12+ (API 31) device or emulator. The Gradle wrapper downloads the right Gradle version.

```bash
git clone https://github.com/guyguy2/MemoryLights.git
cd MemoryLights
./gradlew installDebug
```

Or open the folder in Android Studio and press Run.

### Common commands

| Task | Command |
|---|---|
| Build everything | `./gradlew build` |
| Install the debug app | `./gradlew installDebug` |
| Unit tests | `./gradlew test` |
| One test class | `./gradlew test --tests "com.happypuppy.memorylights.ui.viewmodels.SimonGameViewModelTest"` |
| Instrumented tests (device needed) | `./gradlew connectedAndroidTest` |
| Lint | `./gradlew lint` |

## Tech stack

| Area | Choice |
|---|---|
| Language | Kotlin (built into AGP 9, no separate Kotlin plugin) |
| UI | Jetpack Compose, Material 3 |
| Architecture | MVVM, `StateFlow`, one `ViewModel` for the game |
| Dependency injection | Koin |
| Persistence | Jetpack DataStore |
| Audio | `SoundPool`, plus the vibrator service |
| SDK | min 31, target 36, compile 37.1 |
| Tests | JUnit 4, MockK, Turbine, kotlinx-coroutines-test |

## Project structure

```text
app/src/main/java/com/happypuppy/memorylights/
├── data/          # sound manager, settings and statistics repositories
├── di/            # Koin module
├── domain/        # game state, enums (buttons, modes, sound packs), models
├── ui/            # screens, components, navigation, theme, game ViewModel
└── util/          # AppVersionInfo (PackageManager version lookup)
tools/sounds/      # reproducible Python generators for all 7 sound packs + SFX
playstore/         # store listing copy and graphics
docs/              # GitHub Pages site (privacy policy)
specs/             # roadmap and per-session engineering notes
```

The game logic lives in `SimonGameViewModel`. It moves through five states (`WaitingToStart`, `ShowingSequence`, `PlayerRepeating`, `Paused`, `GameOver`) and exposes one immutable UI state that the Compose screens render. State changes use `.update { it.copy(...) }`, and all coroutines run on `viewModelScope`, so the game pauses and resumes with the app lifecycle.

## Sound packs

All seven sound packs (`standard`, `electronic`, `retro`, `funny`, `musical`, `scifi`, and `nature`) and event SFX are synthesized in-house by deterministic Python generators in [`tools/sounds`](tools/sounds), so re-running a script reproduces the same WAV files (`standard`, `electronic`, `retro`, `funny`, `musical`, and `sfx` use Python stdlib only; `scifi` and `nature` use NumPy/SciPy). There are no third-party samples; see [`SOUND_LICENSES.md`](tools/sounds/SOUND_LICENSES.md).

## Privacy

The app makes no network calls and collects no data. Its only permission is `VIBRATE`. Read the [privacy policy](https://guyguy2.github.io/MemoryLights/privacy.html).

## Contributing

Issues and pull requests are welcome. Before opening a pull request, please run `./gradlew test lint` and add tests alongside any behavior change. The project conventions are in [`AGENTS.md`](AGENTS.md).

## License

Released under the [MIT License](LICENSE).

## Acknowledgments

Inspired by the classic Simon electronic game created by Ralph Baer and Howard Morrison. Memory Lights is an independent project and is not affiliated with or endorsed by the makers of Simon. Simon is a trademark of its respective owner.
