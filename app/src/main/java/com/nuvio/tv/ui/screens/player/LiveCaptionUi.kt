@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nuvio.tv.ui.screens.player

import android.content.Context
import android.view.accessibility.CaptioningManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.exoplayer.ExoPlayer
import com.nuvio.tv.R
import com.nuvio.tv.ui.screens.player.audiosync.AudioSyncFallback
import com.nuvio.tv.ui.screens.player.audiosync.LiveCaptions
import com.nuvio.tv.ui.screens.player.audiosync.SubtitleSyncStatus
import com.nuvio.tv.ui.screens.player.audiosync.captionLanguage
import com.nuvio.tv.ui.screens.settings.SettingsPickerOption
import com.nuvio.tv.ui.screens.settings.SettingsSingleChoiceDialog
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.Locale

private fun Context.captionTarget(choice: String): String {
    val manager = getSystemService(CaptioningManager::class.java)
    return captionLanguage(choice, manager?.locale?.language, Locale.getDefault().language)
}

@Composable
internal fun LiveCaptionMenu(selected: String, onSelect: (String) -> Unit, dismiss: () -> Unit) {
    val context = LocalContext.current
    remember(context) { AudioSyncFallback.initialize(context) }
    val model by SubtitleSyncStatus.speechModel.collectAsState()
    val choices = linkedMapOf("nl" to "Nederlands", "en" to "English", "fr" to "Français", "de" to "Deutsch")
    val options = buildList {
        add(SettingsPickerOption("off", stringResource(R.string.live_cc_off)))
        if (model.downloaded) {
            add(SettingsPickerOption("auto", stringResource(R.string.live_cc_auto, choices[context.captionTarget("auto")].orEmpty())))
            choices.forEach { (id, name) -> add(SettingsPickerOption(id, name)) }
        } else {
            val label = when {
                model.downloading -> stringResource(R.string.audio_sync_model_downloading, (model.progress * 100).toInt())
                model.error != null -> stringResource(R.string.audio_sync_model_failed)
                else -> stringResource(R.string.live_cc_download, model.sizeMb)
            }
            add(SettingsPickerOption("download", label))
        }
    }
    SettingsSingleChoiceDialog(
        title = stringResource(R.string.live_cc_title),
        subtitle = stringResource(R.string.live_cc_info),
        options = options,
        selectedValue = selected,
        onOptionSelected = { value ->
            if (value == "download") {
                if (!model.downloading) SubtitleSyncStatus.modelActions?.download()
            } else {
                onSelect(value)
                dismiss()
            }
        },
        onDismiss = dismiss,
        width = 480.dp,
        maxHeight = 350.dp,
    )
}

@Composable
internal fun LiveCaptionOverlay(player: ExoPlayer, source: String, choice: String, controls: Boolean) {
    val context = LocalContext.current
    val target = context.captionTarget(choice)
    val manager = context.getSystemService(CaptioningManager::class.java)
    val style = manager?.userStyle
    val fontScale = manager?.fontScale ?: 1f
    val engine = remember(player, source, target) { LiveCaptions(source, player, context, target) }
    var line by remember(engine) { mutableStateOf("") }
    var failed by remember(engine) { mutableStateOf(false) }
    var noAudio by remember(engine) { mutableStateOf(false) }
    LaunchedEffect(engine) {
        try {
            engine.run()
        } catch (problem: Exception) {
            if (isActive) failed = true
        } catch (problem: LinkageError) {
            failed = true
        }
    }
    LaunchedEffect(engine, failed) {
        var ticks = 0
        while (isActive && !failed) {
            line = engine.textAt(player.currentPosition)
            if (player.isPlaying) ticks++
            noAudio = ticks > 100 && !engine.hasAudio()
            delay(100)
        }
    }
    val text = when {
        failed -> stringResource(R.string.live_cc_failed)
        noAudio -> stringResource(R.string.live_cc_no_audio)
        else -> line
    }
    if (text.isEmpty()) return
    Box(Modifier.fillMaxSize().padding(horizontal = 36.dp, vertical = if (controls) 108.dp else 30.dp),
        contentAlignment = Alignment.BottomCenter) {
        Text(
            text = text,
            modifier = Modifier.widthIn(max = 780.dp).background(
                if (style?.hasBackgroundColor() == true) Color(style.backgroundColor) else Color(0xDD000000),
                RoundedCornerShape(5.dp)
            ).padding(horizontal = 10.dp, vertical = 4.dp),
            color = if (style?.hasForegroundColor() == true) Color(style.foregroundColor) else Color.White,
            textAlign = TextAlign.Center,
            fontSize = (21f * fontScale.coerceIn(0.7f, 1.8f)).sp,
        )
    }
}
