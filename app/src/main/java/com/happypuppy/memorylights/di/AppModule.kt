package com.happypuppy.memorylights.di

import com.happypuppy.memorylights.data.audio.AndroidAudioClipRecorder
import com.happypuppy.memorylights.data.audio.AudioClipRecorder
import com.happypuppy.memorylights.data.manager.SimonSoundManager
import com.happypuppy.memorylights.data.repository.CustomSoundRepository
import com.happypuppy.memorylights.data.repository.DataStoreSettingsRepository
import com.happypuppy.memorylights.data.repository.SettingsRepository
import com.happypuppy.memorylights.data.repository.StatisticsRepository
import com.happypuppy.memorylights.ui.viewmodels.CustomSoundsViewModel
import com.happypuppy.memorylights.ui.viewmodels.SimonGameViewModel
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.onClose
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.core.module.dsl.withOptions
import org.koin.dsl.module

/**
 * Main application module for Dependency Injection
 */
val appModule = module {
    // Settings repository for persisting game settings (uses DataStore with SharedPreferences migration)
    single<SettingsRepository> {
        DataStoreSettingsRepository.fromContext(androidContext())
    }.withOptions {
        onClose { it?.close() }
    }

    // Custom recorded sound file repository (app-private filesDir/custom_sounds/)
    single {
        CustomSoundRepository.fromContext(androidContext(), get())
    }.withOptions {
        onClose { it?.close() }
    }

    // Microphone PCM recorder abstraction
    single<AudioClipRecorder> {
        AndroidAudioClipRecorder(androidContext())
    }

    // Single instance of SimonSoundManager.
    // Process-lifetime singleton: the ViewModel must not release it (it is
    // reused by the next Activity), so the SoundPool is released here when
    // Koin shuts down, like the repository scopes below.
    single { SimonSoundManager(androidContext(), get()) }.withOptions {
        onClose { it?.release() }
    }

    // Single instance of StatisticsRepository using constructor reference.
    // `onClose` cancels the repo's owned IO scope when Koin releases the instance
    // (e.g. `stopKoin()` in tests). Process death on real devices already cleans
    // up unowned scopes; this hook covers the test + reset path.
    single { StatisticsRepository.fromContext(androidContext()) }.withOptions {
        onClose { it?.close() }
    }

    // ViewModels using Koin 4.x lambda/constructor-ref DSL (R8-safe)
    viewModelOf(::SimonGameViewModel)
    viewModel { CustomSoundsViewModel(get(), get(), get()) }
}