# AGENTS.md

## Project

Memory Lights (`:app`, package `com.happypuppy.memorylights`) is an Android Simon-style memory game with Classic and Speed Blitz modes, 4-button Standard and 6-button Memory Lights+ boards, Reverse/Practice/Audio-Only/Daily Challenge/Color-Blind modes, and 7 synthesized sound packs. Stack: Kotlin, Jetpack Compose + Material 3, DataStore Preferences, Koin, type-safe Navigation Compose. No network layer. `minSdk 31`, `compileSdk 37.1`, `targetSdk 36`, JVM 11. Source root: `app/src/main/java/com/happypuppy/memorylights`.

## Commands

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug assembleDebugAndroidTest   # local CI gate
./gradlew testDebugUnitTest                                                    # JVM unit tests only
./gradlew assembleRelease                                                      # R8-minified APK
./gradlew lintRelease bundleRelease -PversionCode=N -PversionName=X.Y.Z        # release AAB
python3 tools/sounds/standard/generate.py app/src/main/res/raw                 # regenerate sound pack WAVs
```

- **Emulator tests (`app/src/androidTest`):** Run on `Pixel_10` only (`adb -s emulator-5558 ...`), never on a physical phone.

## Architecture & Invariants

- **DI & Singleton Lifecycle (`di/AppModule.kt`, `SimonApp`):**
  - Koin binds `SimonSoundManager`, `StatisticsRepository`, and `DataStoreSettingsRepository` as process-lifetime singletons closed via Koin `onClose`, **not** `ViewModel.onCleared()`.
  - ViewModel: `viewModelOf(::SimonGameViewModel)` (`StateFlow<SimonGameUiState>` via `.update`, lifecycle-aware via `DefaultLifecycleObserver`).
- **ProGuard (`app/proguard-rules.pro`):** Keeps `com.happypuppy.memorylights.di.**` and `ComponentActivity` / `AppCompatActivity` / `Activity` subclasses (plus `SourceFile,LineNumberTable`). Update if adding DI-reflected types or new Activities.
- **Navigation & Splash (`ui/navigation/Routes.kt`, `ui/MainActivity.kt`):**
  - `@Serializable` routes (`GameRoute`, `SettingsRoute`, `StatisticsRoute`, `GameModesRoute`, `GameplayRoute`, `SoundAndHapticsRoute`) with edge-to-edge and default predictive back.
  - `core-splashscreen` (`Theme.MemoryLights.Starting` + `drawable/ic_splash.xml`) holds until `settingsLoaded` or a 2 s timeout cap.
- **Domain & Theme (`domain/`, `ui/theme/`):**
  - Pure helpers: `SequenceTiming`, `GameConstants`, `SimonButton` (4-button + 6-button), `GameMode` (`CLASSIC`, `SPEED_BLITZ`), `SoundPack` (7 packs), `ColorBlindShape`, `ThemeMode` (`SYSTEM`, `LIGHT`, `DARK`, `AMOLED` - default `SYSTEM`), and `Achievement`.
- **Persistence & Legacy Migration (`data/repository/`):**
  - `DataStoreSettingsRepository` (`settings` DataStore) migrates legacy `simon_game_prefs` SharedPreferences.
  - `StatisticsRepository` (`statistics` DataStore) migrates legacy `simon_statistics` SharedPreferences.
- **Audio & Sound Packs (`data/manager/SimonSoundManager.kt`, `tools/sounds/`):**
  - WAV naming in `app/src/main/res/raw/`: `{soundpack}_{color}_tone.wav` and `{soundpack}_error_tone.wav` (44.1 kHz mono 16-bit PCM, `-1.0 dBFS`).
  - `SimonSoundManager` lazy-loads the active pack into `SoundPool`, manages `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`, and degrades to haptic feedback if playback fails.
  - Reproducible generators live in `tools/sounds/{standard,electronic,retro,funny,musical,scifi,nature,sfx}/generate.py` (see `tools/sounds/SOUND_LICENSES.md`): `standard`, `electronic`, `retro`, `funny`, `musical`, and `sfx` use Python stdlib only; `scifi` and `nature` require `numpy` + `scipy`.
- **UI & Utilities:**
  - `util/AppVersionInfo.kt` reads `PackageManager` for Settings/AboutDialog (with Privacy Policy link); `ui/share/ScoreShareHelper.kt` shares 1080x1080 score cards via `FileProvider` (`res/xml/file_paths.xml`).
  - Game HUD and components under `ui/components/` include `TopHudStrip`, `CenterDiscRing`, `CenterDiscContent`, `SimonButtonGrid`, `SimonPanel`, `ColorBlindShapeDraw`, `ParticleEffect`, `PausedOverlay`, `HeadlineOverlay`, and `ReplayShareButtons`.
- **Tests:**
  - JVM unit tests (`app/src/test`, `isReturnDefaultValues = true`) cover viewmodel, repositories, domain models, `AppVersionInfoTest`, `BrandColorSchemeTest`, `SplashThemeGuardTest`, `ThemeContrastTest`, and `StringLiteralGuardTest`.
  - Instrumented tests (`app/src/androidTest`): `ExampleInstrumentedTest`, `ScreenAccessibilityTest`, `SimonPanelUiTest`, `Wave18UiTest`, `Wave19UiTest`.
- **Roadmap:** Post-release polish and backlog live in [`specs/RESUME.md`](specs/RESUME.md) and [`specs/improvements.md`](specs/improvements.md).

## Release & Emulator Pointer

- **Alias:** `memorylights` | **Package:** `com.happypuppy.memorylights` | **Canonical `Pixel_10` port:** `emulator-5558`
- **Local CI/CD & release:** `cd /Users/guy/dev/android/cicd && rex do rex/pipeline.lua app=memorylights mode=verify` (or `scripts/local-ci.sh --app memorylights`)
- **Workspace rules & live Play status:** `/Users/guy/dev/android/cicd/AGENTS.md` and `/Users/guy/dev/android/cicd/app-state.md`
