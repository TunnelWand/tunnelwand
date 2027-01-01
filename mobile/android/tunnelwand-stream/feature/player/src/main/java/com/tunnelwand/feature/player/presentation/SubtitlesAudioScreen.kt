package com.tunnelwand.feature.player.presentation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tunnelwand.core.designsystem.component.TwDivider
import com.tunnelwand.core.designsystem.component.TwRadioButton
import com.tunnelwand.core.designsystem.component.TwSectionHeader
import com.tunnelwand.core.designsystem.component.TwSlider
import com.tunnelwand.core.designsystem.component.TwTopAppBar
import com.tunnelwand.core.designsystem.theme.TwSpacing
import com.tunnelwand.feature.player.AudioTrack
import com.tunnelwand.feature.player.PlayerViewModel
import com.tunnelwand.feature.player.R

@Composable
fun SubtitlesAudioScreen(
    videoPath: String,
    onBack: () -> Unit,
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val subtitles by viewModel.subtitles.collectAsStateWithLifecycle()
    val selectedSubtitleIndex by viewModel.selectedSubtitleIndex.collectAsStateWithLifecycle()
    val subtitleAppearance by viewModel.subtitleAppearance.collectAsStateWithLifecycle()
    val audioTracks by viewModel.audioTracks.collectAsStateWithLifecycle()
    val selectedAudioTrack by viewModel.selectedAudioTrack.collectAsStateWithLifecycle()

    // Default audio tracks if none loaded
    val defaultLabel = stringResource(R.string.audio_track_default_label)
    val defaultChannel = stringResource(R.string.audio_track_default_channel)
    val englishLabel = stringResource(R.string.audio_track_english_label)
    val englishChannel = stringResource(R.string.audio_track_english_channel)
    val japaneseLabel = stringResource(R.string.audio_track_japanese_label)
    val japaneseChannel = stringResource(R.string.audio_track_japanese_channel)
    val displayAudioTracks = audioTracks.ifEmpty {
        listOf(
            AudioTrack(0, defaultLabel, "default", defaultChannel),
            AudioTrack(1, englishLabel, "eng", englishChannel),
            AudioTrack(2, japaneseLabel, "jpn", japaneseChannel),
        )
    }

    Scaffold(
        topBar = {
            TwTopAppBar(
                title = stringResource(R.string.subtitles_audio_title),
                showBackButton = true,
                onBack = onBack,
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState()),
        ) {
            // ── Subtitles section ──────────────────────────────────────────
            TwSectionHeader(title = stringResource(R.string.subtitles))

            // Off option
            TwRadioButton(
                selected = selectedSubtitleIndex == -1,
                onClick = { viewModel.setSubtitle(-1) },
                label = stringResource(R.string.subtitle_off),
                modifier = Modifier.padding(horizontal = TwSpacing.md, vertical = TwSpacing.xxxs),
            )

            // Subtitle tracks
            subtitles.forEach { subtitle ->
                TwRadioButton(
                    selected = selectedSubtitleIndex == subtitle.index,
                    onClick = { viewModel.setSubtitle(subtitle.index) },
                    label = subtitle.label,
                    modifier = Modifier.padding(horizontal = TwSpacing.md, vertical = TwSpacing.xxxs),
                )
            }

            // If no subtitles loaded, show defaults
            if (subtitles.isEmpty()) {
                listOf(
                    stringResource(R.string.subtitle_default_english_srt),
                    stringResource(R.string.subtitle_default_spanish_srt),
                    stringResource(R.string.subtitle_default_french_ass),
                ).forEachIndexed { index, label ->
                    TwRadioButton(
                        selected = selectedSubtitleIndex == index,
                        onClick = { viewModel.setSubtitle(index) },
                        label = label,
                        modifier = Modifier.padding(horizontal = TwSpacing.md, vertical = TwSpacing.xxxs),
                    )
                }
            }

            Spacer(Modifier.height(TwSpacing.md))

            // Subtitle appearance settings
            TwSectionHeader(title = stringResource(R.string.subtitle_appearance_header))

            TwSlider(
                value = subtitleAppearance.fontSize,
                onValueChange = { viewModel.setSubtitleFontSize(it) },
                valueRange = 10f..32f,
                label = stringResource(R.string.label_font_size),
                valueLabel = "${subtitleAppearance.fontSize.toInt()}sp",
                modifier = Modifier.padding(horizontal = TwSpacing.md),
            )

            Spacer(Modifier.height(TwSpacing.xs))

            TwSlider(
                value = subtitleAppearance.backgroundOpacity,
                onValueChange = { viewModel.setSubtitleBackgroundOpacity(it) },
                valueRange = 0f..1f,
                label = stringResource(R.string.label_background_opacity),
                valueLabel = "${(subtitleAppearance.backgroundOpacity * 100).toInt()}%",
                modifier = Modifier.padding(horizontal = TwSpacing.md),
            )

            Spacer(Modifier.height(TwSpacing.md))
            TwDivider(modifier = Modifier.padding(horizontal = TwSpacing.md))
            Spacer(Modifier.height(TwSpacing.md))

            // ── Audio Track section ────────────────────────────────────────
            TwSectionHeader(title = stringResource(R.string.action_audio_track))

            displayAudioTracks.forEach { track ->
                TwRadioButton(
                    selected = selectedAudioTrack == track.index,
                    onClick = { viewModel.setAudioTrack(track.index) },
                    label = "${track.label} ${track.channelLayout}",
                    modifier = Modifier.padding(horizontal = TwSpacing.md, vertical = TwSpacing.xxxs),
                )
            }

            Spacer(Modifier.height(TwSpacing.xxxl))
        }
    }
}
