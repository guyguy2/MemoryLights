package com.happypuppy.memorylights.domain.model

import com.happypuppy.memorylights.domain.enums.CustomSoundSlot

/**
 * Persisted metadata for a single custom sound slot.
 */
data class CustomSlotMetadata(
    val slot: CustomSoundSlot,
    val isRecorded: Boolean = false,
    val durationMs: Long = 0L
)
