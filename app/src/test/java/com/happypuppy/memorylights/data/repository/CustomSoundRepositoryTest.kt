package com.happypuppy.memorylights.data.repository

import com.happypuppy.memorylights.data.audio.AudioPcmProcessor
import com.happypuppy.memorylights.domain.enums.CustomSoundSlot
import com.happypuppy.memorylights.domain.enums.SoundPack
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class CustomSoundRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var testDispatcher: kotlinx.coroutines.test.TestDispatcher
    private lateinit var testScope: TestScope
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var settingsFlow: MutableStateFlow<AppSettings>
    private lateinit var customDir: File

    @Before
    fun setUp() {
        testDispatcher = UnconfinedTestDispatcher()
        testScope = TestScope(testDispatcher)
        settingsFlow = MutableStateFlow(AppSettings())
        settingsRepository = mockk(relaxed = true)
        every { settingsRepository.settingsFlow } returns settingsFlow
        customDir = File(tempFolder.root, CustomSoundRepository.CUSTOM_SOUNDS_DIR_NAME)
    }

    private fun createRepo(): CustomSoundRepository = CustomSoundRepository(
        customSoundsDir = customDir,
        settingsRepository = settingsRepository,
        scope = testScope,
        ioDispatcher = testDispatcher
    )

    @Test
    fun `empty directory starts with all slots unrecorded`() {
        val repo = createRepo()
        val metadata = repo.slotsMetadata.value
        assertEquals(CustomSoundSlot.entries.size, metadata.size)
        assertTrue(metadata.values.all { !it.isRecorded && it.durationMs == 0L })
    }

    @Test
    fun `saveSlotWav persists file and survives repository recreation`() = runTest(testDispatcher) {
        val repo1 = createRepo()
        val wavBytes = AudioPcmProcessor.encodeWav(ShortArray(44_100 / 2) { 1000 })

        val savedFile = repo1.saveSlotWav(CustomSoundSlot.GREEN, wavBytes, durationMs = 500L)
        assertTrue(savedFile.isFile)
        assertNotNull(repo1.getExistingSlotFile(CustomSoundSlot.GREEN))
        assertTrue(repo1.slotsMetadata.value[CustomSoundSlot.GREEN]!!.isRecorded)
        assertEquals(500L, repo1.slotsMetadata.value[CustomSoundSlot.GREEN]!!.durationMs)

        // Simulate app restart by creating a brand-new repository instance against the same directory
        val repo2 = createRepo()
        val reloaded = repo2.slotsMetadata.value[CustomSoundSlot.GREEN]!!
        assertTrue("Recording must persist across app restart", reloaded.isRecorded)
        assertEquals(500L, reloaded.durationMs)
        assertFalse(repo2.slotsMetadata.value[CustomSoundSlot.RED]!!.isRecorded)
    }

    @Test
    fun `clearSlot deletes only the target slot file`() = runTest(testDispatcher) {
        val repo = createRepo()
        val wav = AudioPcmProcessor.encodeWav(ShortArray(22_050) { 1000 })
        repo.saveSlotWav(CustomSoundSlot.GREEN, wav, 500L)
        repo.saveSlotWav(CustomSoundSlot.ERROR, wav, 500L)

        repo.clearSlot(CustomSoundSlot.GREEN)

        assertNull(repo.getExistingSlotFile(CustomSoundSlot.GREEN))
        assertFalse(repo.slotsMetadata.value[CustomSoundSlot.GREEN]!!.isRecorded)
        assertNotNull(repo.getExistingSlotFile(CustomSoundSlot.ERROR))
        assertTrue(repo.slotsMetadata.value[CustomSoundSlot.ERROR]!!.isRecorded)
    }

    @Test
    fun `clearAllSlots removes every recorded slot`() = runTest(testDispatcher) {
        val repo = createRepo()
        val wav = AudioPcmProcessor.encodeWav(ShortArray(22_050) { 1000 })
        repo.saveSlotWav(CustomSoundSlot.GREEN, wav, 500L)
        repo.saveSlotWav(CustomSoundSlot.MELODY, wav, 500L)
        repo.saveSlotWav(CustomSoundSlot.ERROR, wav, 500L)

        repo.clearAllSlots()

        assertTrue(repo.slotsMetadata.value.values.none { it.isRecorded })
        assertTrue(CustomSoundSlot.entries.all { repo.getExistingSlotFile(it) == null })
    }

    @Test
    fun `fallback pack and one-sound melody preferences delegate to settingsRepository`() {
        val repo = createRepo()
        assertEquals(SoundPack.STANDARD, repo.fallbackSoundPack.value)
        assertFalse(repo.oneSoundMelodyEnabled.value)

        repo.setFallbackSoundPack(SoundPack.RETRO)
        assertEquals(SoundPack.RETRO, repo.fallbackSoundPack.value)
        verify { settingsRepository.setCustomFallbackSoundPack(SoundPack.RETRO) }

        // Reject non-built-in CUSTOM as fallback
        repo.setFallbackSoundPack(SoundPack.CUSTOM)
        assertEquals(SoundPack.RETRO, repo.fallbackSoundPack.value)
        verify(exactly = 0) { settingsRepository.setCustomFallbackSoundPack(SoundPack.CUSTOM) }

        repo.setOneSoundMelodyEnabled(true)
        assertTrue(repo.oneSoundMelodyEnabled.value)
        verify { settingsRepository.setCustomOneSoundMelodyEnabled(true) }
    }
}
