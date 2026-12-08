package com.happypuppy.memorylights.ui.screens

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewScreenSizes
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.happypuppy.memorylights.R
import com.happypuppy.memorylights.data.audio.RecordingErrorReason
import com.happypuppy.memorylights.domain.enums.CustomSoundSlot
import com.happypuppy.memorylights.domain.enums.SoundPack
import com.happypuppy.memorylights.domain.enums.ThemeMode
import com.happypuppy.memorylights.domain.model.CustomSlotMetadata
import com.happypuppy.memorylights.ui.theme.LocalHapticsEnabled
import com.happypuppy.memorylights.ui.theme.LocalReducedMotion
import com.happypuppy.memorylights.ui.theme.MyApplicationTheme
import com.happypuppy.memorylights.ui.viewmodels.CustomSoundFeedback
import com.happypuppy.memorylights.ui.viewmodels.CustomSoundsUiState
import com.happypuppy.memorylights.ui.viewmodels.CustomSoundsViewModel
import kotlinx.coroutines.launch

object CustomSoundsScreenTags {
    const val SLOT_LIST = "custom_sounds_slot_list"
    const val ACTIVE_RECORDER_CARD = "custom_active_recorder_card"
    const val LEVEL_METER = "custom_level_meter"
    const val NO_MIC_BANNER = "custom_no_mic_banner"
    const val MELODY_SWITCH = "custom_melody_switch"
    const val TEST_SEQUENCE_BUTTON = "custom_test_sequence_button"
    const val RESET_ALL_BUTTON = "custom_reset_all_button"

    fun slotCard(slot: CustomSoundSlot) = "custom_slot_card_${slot.name}"
    fun recordButton(slot: CustomSoundSlot) = "custom_record_${slot.name}"
    fun playButton(slot: CustomSoundSlot) = "custom_play_${slot.name}"
    fun clearButton(slot: CustomSoundSlot) = "custom_clear_${slot.name}"
}

/**
 * Stateful entry point wired into Navigation Compose for [com.happypuppy.memorylights.ui.navigation.CustomSoundsRoute].
 * Requests RECORD_AUDIO just-in-time on Record tap and releases microphone capture on ON_PAUSE.
 */
@Composable
fun CustomSoundsRouteScreen(
    viewModel: CustomSoundsViewModel,
    onBackPressed: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val hasMicrophone = remember(context) {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)
    }

    var pendingSlotName by rememberSaveable { mutableStateOf<String?>(null) }
    var showRationaleDialog by rememberSaveable { mutableStateOf(false) }
    var showSettingsDialog by rememberSaveable { mutableStateOf(false) }
    var permissionMessage by remember { mutableStateOf<String?>(null) }

    // Immediately release AudioRecord and stop auditioning when backgrounded.
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                viewModel.cancelActiveOperations()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.cancelActiveOperations()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val slot = pendingSlotName?.let { name ->
            CustomSoundSlot.entries.find { it.name == name }
        }
        pendingSlotName = null
        if (granted && slot != null) {
            viewModel.onRecordToggle(slot)
        } else if (!granted) {
            val activity = context.findActivity()
            val shouldShowRationale = activity != null &&
                ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.RECORD_AUDIO
                )
            if (shouldShowRationale) {
                showRationaleDialog = true
            } else {
                showSettingsDialog = true
            }
        }
    }

    fun handleRecordRequest(slot: CustomSoundSlot) {
        // Stopping an in-progress recording does not need a permission check.
        if (uiState.activeRecordingSlot == slot) {
            viewModel.stopRecording()
            return
        }
        if (!hasMicrophone) return

        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.onRecordToggle(slot)
        } else {
            pendingSlotName = slot.name
            val activity = context.findActivity()
            val shouldShowRationale = activity != null &&
                ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.RECORD_AUDIO
                )
            if (shouldShowRationale) {
                showRationaleDialog = true
            } else {
                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    CustomSoundsScreen(
        uiState = uiState,
        hasMicrophone = hasMicrophone,
        extraSnackbarMessage = permissionMessage,
        onExtraSnackbarDismissed = { permissionMessage = null },
        onRecordClick = ::handleRecordRequest,
        onStopRecording = { viewModel.stopRecording() },
        onPlayClick = { viewModel.playSlot(it) },
        onClearClick = { viewModel.clearSlot(it) },
        onTestSequenceClick = { viewModel.toggleTestSequence() },
        onResetAllConfirm = { viewModel.resetAll() },
        onFallbackPackSelected = { viewModel.setFallbackPack(it) },
        onOneSoundMelodyToggled = { viewModel.setOneSoundMelodyEnabled(it) },
        onFeedbackDismissed = { viewModel.clearFeedback() },
        onBackPressed = {
            viewModel.cancelActiveOperations()
            onBackPressed()
        }
    )

    if (showRationaleDialog) {
        MicrophoneRationaleDialog(
            onAllow = {
                showRationaleDialog = false
                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            },
            onDismiss = {
                showRationaleDialog = false
                pendingSlotName = null
            }
        )
    }

    if (showSettingsDialog) {
        MicrophoneDeniedSettingsDialog(
            onOpenSettings = {
                showSettingsDialog = false
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                }
                try {
                    context.startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                    permissionMessage = resources.getString(R.string.custom_sounds_settings_unavailable)
                }
            },
            onDismiss = { showSettingsDialog = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CustomSoundsScreen(
    uiState: CustomSoundsUiState,
    hasMicrophone: Boolean,
    onRecordClick: (CustomSoundSlot) -> Unit,
    onStopRecording: () -> Unit,
    onPlayClick: (CustomSoundSlot) -> Unit,
    onClearClick: (CustomSoundSlot) -> Unit,
    onTestSequenceClick: () -> Unit,
    onResetAllConfirm: () -> Unit,
    onFallbackPackSelected: (SoundPack) -> Unit,
    onOneSoundMelodyToggled: (Boolean) -> Unit,
    onFeedbackDismissed: () -> Unit,
    onBackPressed: () -> Unit,
    extraSnackbarMessage: String? = null,
    onExtraSnackbarDismissed: () -> Unit = {}
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = LocalHapticsEnabled.current
    val reducedMotion = LocalReducedMotion.current
    val coroutineScope = rememberCoroutineScope()

    var showResetAllDialog by rememberSaveable { mutableStateOf(false) }
    var liveAnnouncement by remember { mutableStateOf("") }
    var previousRecordingSlot by remember { mutableStateOf<CustomSoundSlot?>(null) }

    LaunchedEffect(uiState.activeRecordingSlot) {
        val current = uiState.activeRecordingSlot
        if (current != null && previousRecordingSlot != current) {
            liveAnnouncement = resources.getString(
                R.string.custom_sounds_a11y_recording_started,
                resources.getString(current.displayNameRes)
            )
        } else if (current == null && previousRecordingSlot != null) {
            liveAnnouncement = resources.getString(R.string.custom_sounds_a11y_recording_stopped)
        }
        previousRecordingSlot = current
    }

    LaunchedEffect(uiState.feedback) {
        val feedback = uiState.feedback ?: return@LaunchedEffect
        val message = formatFeedback(resources, feedback)
        snackbarHostState.currentSnackbarData?.dismiss()
        snackbarHostState.showSnackbar(message = message, duration = SnackbarDuration.Short)
        onFeedbackDismissed()
    }

    LaunchedEffect(extraSnackbarMessage) {
        val msg = extraSnackbarMessage ?: return@LaunchedEffect
        snackbarHostState.currentSnackbarData?.dismiss()
        snackbarHostState.showSnackbar(message = msg, duration = SnackbarDuration.Short)
        onExtraSnackbarDismissed()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.custom_sounds_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBackPressed) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentAlignment = Alignment.TopCenter
        ) {
            if (liveAnnouncement.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(1.dp)
                        .semantics {
                            liveRegion = LiveRegionMode.Polite
                            contentDescription = liveAnnouncement
                        }
                )
            }

            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 840.dp)
                    .fillMaxWidth()
                    .testTag(CustomSoundsScreenTags.SLOT_LIST),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!hasMicrophone) {
                    item(key = "no_mic_banner") {
                        NoMicrophoneBanner()
                    }
                }

                if (uiState.activeRecordingSlot != null || uiState.isProcessing) {
                    item(key = "active_recorder") {
                        ActiveRecorderCard(
                            slot = uiState.activeRecordingSlot,
                            isProcessing = uiState.isProcessing,
                            level = uiState.recordingLevel,
                            elapsedMs = uiState.recordingElapsedMs,
                            maxMs = uiState.recordingMaxMs,
                            reducedMotion = reducedMotion,
                            onStop = onStopRecording
                        )
                    }
                }

                // Action bar: Test Sequence + Reset All
                item(key = "studio_actions") {
                    SettingsCard {
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val busyRecording = uiState.activeRecordingSlot != null || uiState.isProcessing
                            FilledTonalButton(
                                onClick = {
                                    if (hapticsEnabled) {
                                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    }
                                    onTestSequenceClick()
                                },
                                enabled = !busyRecording,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag(CustomSoundsScreenTags.TEST_SEQUENCE_BUTTON)
                            ) {
                                Icon(
                                    painter = painterResource(
                                        if (uiState.isTestingSequence) R.drawable.stop_24px
                                        else R.drawable.play_arrow_24px
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(
                                        if (uiState.isTestingSequence) R.string.custom_sounds_stop_test
                                        else R.string.custom_sounds_test_sequence
                                    )
                                )
                            }

                            OutlinedButton(
                                onClick = { showResetAllDialog = true },
                                enabled = uiState.hasAnyRecording && !busyRecording,
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag(CustomSoundsScreenTags.RESET_ALL_BUTTON)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.delete_24px),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(text = stringResource(R.string.custom_sounds_reset_all))
                            }
                        }
                    }
                }

                // 1-Sound Melody toggle card
                item(key = "melody_toggle") {
                    SettingsCard {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .toggleable(
                                    value = uiState.oneSoundMelodyEnabled,
                                    role = Role.Switch,
                                    enabled = uiState.activeRecordingSlot == null && !uiState.isProcessing,
                                    onValueChange = { enabled ->
                                        if (hapticsEnabled) {
                                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                        }
                                        onOneSoundMelodyToggled(enabled)
                                    }
                                )
                                .testTag(CustomSoundsScreenTags.MELODY_SWITCH)
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.music_note_24px),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.custom_sounds_melody_title),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = stringResource(R.string.custom_sounds_melody_summary),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = uiState.oneSoundMelodyEnabled,
                                onCheckedChange = null,
                                enabled = uiState.activeRecordingSlot == null && !uiState.isProcessing
                            )
                        }
                    }
                }

                // Fallback pack picker
                item(key = "fallback_pack") {
                    FallbackPackCard(
                        selectedPack = uiState.fallbackPack,
                        enabled = uiState.activeRecordingSlot == null && !uiState.isProcessing,
                        onSelect = { pack ->
                            if (hapticsEnabled) {
                                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                            }
                            onFallbackPackSelected(pack)
                        }
                    )
                }

                // Slots list: 1-Sound Melody mode vs Individual Pads mode
                if (uiState.oneSoundMelodyEnabled) {
                    item(key = "heading_melody") {
                        SectionHeading(text = stringResource(R.string.custom_sounds_section_melody))
                    }
                    item(key = CustomSoundSlot.MELODY.name) {
                        CustomSoundSlotRow(
                            slot = CustomSoundSlot.MELODY,
                            metadata = uiState.slots[CustomSoundSlot.MELODY]
                                ?: CustomSlotMetadata(CustomSoundSlot.MELODY),
                            fallbackPack = uiState.fallbackPack,
                            hasMicrophone = hasMicrophone,
                            isRecordingThis = uiState.activeRecordingSlot == CustomSoundSlot.MELODY,
                            isOtherRecordingOrProcessing =
                                (uiState.activeRecordingSlot != null &&
                                    uiState.activeRecordingSlot != CustomSoundSlot.MELODY) ||
                                    uiState.isProcessing,
                            isHighlighted = uiState.testingSlot == CustomSoundSlot.MELODY,
                            onPlay = { onPlayClick(CustomSoundSlot.MELODY) },
                            onRecordToggle = { onRecordClick(CustomSoundSlot.MELODY) },
                            onClear = { onClearClick(CustomSoundSlot.MELODY) }
                        )
                    }
                } else {
                    item(key = "heading_standard_pads") {
                        SectionHeading(text = stringResource(R.string.custom_sounds_section_standard_pads))
                    }
                    items(
                        items = CustomSoundSlot.standardPadSlots,
                        key = { it.name }
                    ) { slot ->
                        CustomSoundSlotRow(
                            slot = slot,
                            metadata = uiState.slots[slot] ?: CustomSlotMetadata(slot),
                            fallbackPack = uiState.fallbackPack,
                            hasMicrophone = hasMicrophone,
                            isRecordingThis = uiState.activeRecordingSlot == slot,
                            isOtherRecordingOrProcessing =
                                (uiState.activeRecordingSlot != null && uiState.activeRecordingSlot != slot) ||
                                    uiState.isProcessing,
                            isHighlighted = uiState.testingSlot == slot,
                            onPlay = { onPlayClick(slot) },
                            onRecordToggle = { onRecordClick(slot) },
                            onClear = { onClearClick(slot) }
                        )
                    }

                    item(key = "heading_plus_pads") {
                        SectionHeading(text = stringResource(R.string.custom_sounds_section_plus_pads))
                    }
                    items(
                        items = CustomSoundSlot.plusPadSlots,
                        key = { it.name }
                    ) { slot ->
                        CustomSoundSlotRow(
                            slot = slot,
                            metadata = uiState.slots[slot] ?: CustomSlotMetadata(slot),
                            fallbackPack = uiState.fallbackPack,
                            hasMicrophone = hasMicrophone,
                            isRecordingThis = uiState.activeRecordingSlot == slot,
                            isOtherRecordingOrProcessing =
                                (uiState.activeRecordingSlot != null && uiState.activeRecordingSlot != slot) ||
                                    uiState.isProcessing,
                            isHighlighted = uiState.testingSlot == slot,
                            onPlay = { onPlayClick(slot) },
                            onRecordToggle = { onRecordClick(slot) },
                            onClear = { onClearClick(slot) }
                        )
                    }
                }

                // Error Sound section (always available)
                item(key = "heading_error") {
                    SectionHeading(text = stringResource(R.string.custom_sounds_section_error))
                }
                item(key = CustomSoundSlot.ERROR.name) {
                    CustomSoundSlotRow(
                        slot = CustomSoundSlot.ERROR,
                        metadata = uiState.slots[CustomSoundSlot.ERROR]
                            ?: CustomSlotMetadata(CustomSoundSlot.ERROR),
                        fallbackPack = uiState.fallbackPack,
                        hasMicrophone = hasMicrophone,
                        isRecordingThis = uiState.activeRecordingSlot == CustomSoundSlot.ERROR,
                        isOtherRecordingOrProcessing =
                            (uiState.activeRecordingSlot != null &&
                                uiState.activeRecordingSlot != CustomSoundSlot.ERROR) ||
                                uiState.isProcessing,
                        isHighlighted = uiState.testingSlot == CustomSoundSlot.ERROR,
                        onPlay = { onPlayClick(CustomSoundSlot.ERROR) },
                        onRecordToggle = { onRecordClick(CustomSoundSlot.ERROR) },
                        onClear = { onClearClick(CustomSoundSlot.ERROR) }
                    )
                }

                item(key = "bottom_spacer") {
                    Spacer(modifier = Modifier.height(32.dp))
                }
            }
        }
    }

    if (showResetAllDialog) {
        ResetCustomSoundsDialog(
            onConfirm = {
                showResetAllDialog = false
                coroutineScope.launch {
                    if (hapticsEnabled) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                    onResetAllConfirm()
                }
            },
            onDismiss = { showResetAllDialog = false }
        )
    }
}

@Composable
private fun SectionHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(top = 8.dp, bottom = 4.dp)
            .semantics { heading() }
    )
}

@Composable
private fun NoMicrophoneBanner() {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(CustomSoundsScreenTags.NO_MIC_BANNER)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                painter = painterResource(R.drawable.error_24px),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(24.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.custom_sounds_no_mic_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    text = stringResource(R.string.custom_sounds_no_mic_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }
    }
}

@Composable
private fun ActiveRecorderCard(
    slot: CustomSoundSlot?,
    isProcessing: Boolean,
    level: Float,
    elapsedMs: Long,
    maxMs: Long,
    reducedMotion: Boolean,
    onStop: () -> Unit
) {
    val remainingMs = (maxMs - elapsedMs).coerceAtLeast(0L)
    val remainingFraction = if (maxMs > 0L) {
        (remainingMs.toFloat() / maxMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

    val animatedLevel by animateFloatAsState(
        targetValue = if (reducedMotion) level.coerceIn(0f, 1f) else level.coerceIn(0f, 1f)
    )
    val displayedLevel = if (reducedMotion) level.coerceIn(0f, 1f) else animatedLevel

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(CustomSoundsScreenTags.ACTIVE_RECORDER_CARD),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
        shape = MaterialTheme.shapes.medium
    ) {
        if (isProcessing) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(28.dp),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    strokeWidth = 3.dp
                )
                Text(
                    text = stringResource(R.string.custom_sounds_processing),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        } else if (slot != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Remaining-time ring
                    Box(
                        modifier = Modifier.size(56.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            progress = { remainingFraction },
                            modifier = Modifier.fillMaxSize(),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            strokeWidth = 4.dp
                        )
                        Text(
                            text = stringResource(
                                R.string.custom_sounds_recording_remaining,
                                remainingMs / 1000.0
                            ),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(
                                R.string.custom_sounds_recording_title,
                                stringResource(slot.displayNameRes)
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = stringResource(R.string.custom_sounds_recording_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                // Live level meter bar
                val levelDesc = stringResource(R.string.custom_sounds_recording_level_cd)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(12.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .testTag(CustomSoundsScreenTags.LEVEL_METER)
                        .semantics { contentDescription = levelDesc }
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(fraction = displayedLevel.coerceIn(0.02f, 1f))
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }

                Button(
                    onClick = onStop,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier
                        .align(Alignment.End)
                        .defaultMinSize(minWidth = 96.dp, minHeight = 48.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.stop_24px),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.custom_sounds_recording_stop))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FallbackPackCard(
    selectedPack: SoundPack,
    enabled: Boolean,
    onSelect: (SoundPack) -> Unit
) {
    SettingsCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text(
                text = stringResource(R.string.custom_sounds_fallback_heading),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.custom_sounds_fallback_summary),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SoundPack.builtInEntries.forEach { pack ->
                    FilterChip(
                        selected = pack == selectedPack,
                        enabled = enabled,
                        onClick = { onSelect(pack) },
                        label = { Text(stringResource(pack.displayNameRes)) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomSoundSlotRow(
    slot: CustomSoundSlot,
    metadata: CustomSlotMetadata,
    fallbackPack: SoundPack,
    hasMicrophone: Boolean,
    isRecordingThis: Boolean,
    isOtherRecordingOrProcessing: Boolean,
    isHighlighted: Boolean,
    onPlay: () -> Unit,
    onRecordToggle: () -> Unit,
    onClear: () -> Unit
) {
    val slotName = stringResource(slot.displayNameRes)
    val borderStroke = when {
        isRecordingThis -> BorderStroke(2.dp, MaterialTheme.colorScheme.error)
        isHighlighted -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        else -> null
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(CustomSoundsScreenTags.slotCard(slot)),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ),
        border = borderStroke,
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SlotLeadingVisual(slot = slot)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = slotName,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (metadata.isRecorded) {
                            stringResource(
                                R.string.custom_slot_recorded_status,
                                metadata.durationMs / 1000.0
                            )
                        } else {
                            stringResource(
                                R.string.custom_slot_fallback_status,
                                stringResource(fallbackPack.displayNameRes)
                            )
                        },
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        color = if (metadata.isRecorded) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val playCd = stringResource(R.string.custom_slot_play_cd, slotName)
                IconButton(
                    onClick = onPlay,
                    enabled = !isRecordingThis && !isOtherRecordingOrProcessing,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag(CustomSoundsScreenTags.playButton(slot))
                ) {
                    Icon(
                        painter = painterResource(R.drawable.play_arrow_24px),
                        contentDescription = playCd,
                        modifier = Modifier.size(24.dp)
                    )
                }

                val recordCd = stringResource(
                    if (isRecordingThis) R.string.custom_slot_stop_cd else R.string.custom_slot_record_cd,
                    slotName
                )
                FilledTonalIconButton(
                    onClick = onRecordToggle,
                    enabled = (hasMicrophone && !isOtherRecordingOrProcessing) || isRecordingThis,
                    colors = if (isRecordingThis) {
                        IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    } else {
                        IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag(CustomSoundsScreenTags.recordButton(slot))
                ) {
                    Icon(
                        painter = painterResource(
                            if (isRecordingThis) R.drawable.stop_24px else R.drawable.mic_24px
                        ),
                        contentDescription = recordCd,
                        modifier = Modifier.size(24.dp)
                    )
                }

                val clearCd = stringResource(R.string.custom_slot_clear_cd, slotName)
                IconButton(
                    onClick = onClear,
                    enabled = metadata.isRecorded && !isRecordingThis && !isOtherRecordingOrProcessing,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag(CustomSoundsScreenTags.clearButton(slot))
                ) {
                    Icon(
                        painter = painterResource(R.drawable.delete_24px),
                        contentDescription = clearCd,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SlotLeadingVisual(slot: CustomSoundSlot) {
    when {
        slot.button != null -> {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(slot.button.color)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
            )
        }
        slot.isError -> {
            Icon(
                painter = painterResource(R.drawable.error_24px),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(28.dp)
            )
        }
        else -> {
            Icon(
                painter = painterResource(R.drawable.music_note_24px),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@Composable
fun ResetCustomSoundsDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.custom_sounds_reset_dialog_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Text(
                text = stringResource(R.string.custom_sounds_reset_dialog_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                )
            ) {
                Text(stringResource(R.string.action_reset))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.primary
                )
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface
    )
}

@Composable
fun MicrophoneRationaleDialog(
    onAllow: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.custom_sounds_permission_rationale_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Text(
                text = stringResource(R.string.custom_sounds_permission_rationale_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        confirmButton = {
            TextButton(onClick = onAllow) {
                Text(stringResource(R.string.custom_sounds_permission_allow))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface
    )
}

@Composable
fun MicrophoneDeniedSettingsDialog(
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.custom_sounds_permission_denied_title),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Text(
                text = stringResource(R.string.custom_sounds_permission_denied_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        confirmButton = {
            TextButton(onClick = onOpenSettings) {
                Text(stringResource(R.string.custom_sounds_open_settings))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface
    )
}

private fun formatFeedback(
    resources: android.content.res.Resources,
    feedback: CustomSoundFeedback
): String = when (feedback) {
    is CustomSoundFeedback.Saved -> {
        val slotName = resources.getString(feedback.slot.displayNameRes)
        val seconds = feedback.durationMs / 1000.0
        if (feedback.wasTruncated) {
            resources.getString(R.string.custom_sounds_feedback_saved_trimmed, slotName, seconds)
        } else {
            resources.getString(R.string.custom_sounds_feedback_saved, slotName, seconds)
        }
    }
    is CustomSoundFeedback.TooQuiet -> resources.getString(R.string.custom_sounds_feedback_too_quiet)
    is CustomSoundFeedback.TooShort -> resources.getString(
        R.string.custom_sounds_feedback_too_short,
        feedback.minDurationMs
    )
    is CustomSoundFeedback.SlotCleared -> resources.getString(
        R.string.custom_sounds_feedback_cleared,
        resources.getString(feedback.slot.displayNameRes)
    )
    is CustomSoundFeedback.AllReset -> resources.getString(R.string.custom_sounds_feedback_reset_all)
    is CustomSoundFeedback.RecordingError -> when (feedback.reason) {
        RecordingErrorReason.PERMISSION_DENIED ->
            resources.getString(R.string.custom_sounds_feedback_error_permission)
        RecordingErrorReason.HARDWARE_UNAVAILABLE ->
            resources.getString(R.string.custom_sounds_feedback_error_hardware)
        RecordingErrorReason.AUDIO_FOCUS_DENIED ->
            resources.getString(R.string.custom_sounds_feedback_error_focus)
        RecordingErrorReason.INIT_FAILED,
        RecordingErrorReason.READ_FAILED ->
            resources.getString(R.string.custom_sounds_feedback_error_generic)
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@PreviewLightDark
@PreviewFontScale
@PreviewScreenSizes
@Composable
private fun CustomSoundsScreenPreview() {
    MyApplicationTheme(themeMode = ThemeMode.SYSTEM) {
        CustomSoundsScreen(
            uiState = CustomSoundsUiState(
                slots = CustomSoundSlot.entries.associateWith { slot ->
                    if (slot == CustomSoundSlot.GREEN || slot == CustomSoundSlot.ERROR) {
                        CustomSlotMetadata(slot, isRecorded = true, durationMs = 420L)
                    } else {
                        CustomSlotMetadata(slot)
                    }
                },
                fallbackPack = SoundPack.STANDARD
            ),
            hasMicrophone = true,
            onRecordClick = {},
            onStopRecording = {},
            onPlayClick = {},
            onClearClick = {},
            onTestSequenceClick = {},
            onResetAllConfirm = {},
            onFallbackPackSelected = {},
            onOneSoundMelodyToggled = {},
            onFeedbackDismissed = {},
            onBackPressed = {}
        )
    }
}
