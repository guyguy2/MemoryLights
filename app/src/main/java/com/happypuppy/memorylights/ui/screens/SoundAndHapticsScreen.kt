package com.happypuppy.memorylights.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.happypuppy.memorylights.R
import com.happypuppy.memorylights.domain.enums.SoundPack
import com.happypuppy.memorylights.ui.theme.LocalHapticsEnabled
import com.happypuppy.memorylights.ui.theme.LocalReducedMotion
import kotlinx.coroutines.launch

/**
 * Sound & Haptics settings sub-screen (F18). Hosts the sound-pack picker.
 * Vibration toggle is intentionally not duplicated here — the Game
 * screen's top-bar vibration icon is the single canonical control.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoundAndHapticsScreen(
    currentSoundPack: SoundPack,
    onSoundPackSelected: (SoundPack) -> Unit,
    onBackPressed: () -> Unit,
    onEditCustomSounds: () -> Unit = {}
) {
    val soundPackListState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = LocalHapticsEnabled.current
    val reducedMotion = LocalReducedMotion.current
    fun toast(message: String) {
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short
            )
        }
    }

    val canScrollDown by remember {
        derivedStateOf { soundPackListState.canScrollForward }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.sound_haptics_title)) },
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
            Column(
                modifier = Modifier
                    .widthIn(max = 840.dp)
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = 12.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.music_note_24px),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(
                        text = stringResource(R.string.sound_packs_heading),
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.semantics { heading() }
                    )
                }

                val surfaceContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                val fadeColor = surfaceContainerColor.copy(alpha = 0.9f)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .background(surfaceContainerColor)
                ) {
                    LazyColumn(
                        state = soundPackListState,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(SoundPack.entries.toList()) { soundPack ->
                            SoundPackOption(
                                soundPack = soundPack,
                                isSelected = soundPack == currentSoundPack,
                                onSelect = {
                                    if (soundPack.isAvailable) {
                                        if (hapticsEnabled) {
                                            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                        }
                                        onSoundPackSelected(soundPack)
                                        toast(resources.getString(R.string.snack_sound_pack, resources.getString(soundPack.displayNameRes)))
                                    }
                                },
                                onEditClick = if (soundPack == SoundPack.CUSTOM) onEditCustomSounds else null
                            )
                        }

                        item { Spacer(modifier = Modifier.height(48.dp)) }
                    }

                    if (canScrollDown) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .background(
                                    brush = Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            fadeColor
                                        )
                                    )
                                )
                                .clickable {
                                    coroutineScope.launch {
                                        if (reducedMotion) {
                                            soundPackListState.scrollBy(100f)
                                        } else {
                                            soundPackListState.animateScrollBy(100f)
                                        }
                                    }
                                }
                                .padding(vertical = 8.dp)
                                .align(Alignment.BottomCenter),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.sound_packs_more),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }

                    val showTopFade by remember {
                        derivedStateOf {
                            soundPackListState.firstVisibleItemIndex > 0 ||
                                    soundPackListState.firstVisibleItemScrollOffset > 0
                        }
                    }

                    if (showTopFade) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(24.dp)
                                .background(
                                    brush = Brush.verticalGradient(
                                        colors = listOf(
                                            fadeColor,
                                            Color.Transparent
                                        )
                                    )
                                )
                                .align(Alignment.TopCenter)
                        )
                    }
                }
            }
        }
    }
}
