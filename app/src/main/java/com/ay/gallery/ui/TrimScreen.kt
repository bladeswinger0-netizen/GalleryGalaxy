package com.ay.gallery.ui

import androidx.annotation.OptIn as AndroidxOptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem as ExoItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.transformer.Composition
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.ui.PlayerView
import com.ay.gallery.GalleryViewModel
import com.ay.gallery.core.Scrubber
import com.ay.gallery.data.MediaItem
import com.ay.gallery.data.MediaOps
import com.ay.gallery.data.formatDuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@AndroidxOptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrimScreen(vm: GalleryViewModel, item: MediaItem) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val total = item.durationMs.coerceAtLeast(1000).toFloat()
    var range by remember { mutableStateOf(0f..total) }
    var exporting by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf<Transformer?>(null) }

    val player = remember {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(ExoItem.fromUri(item.uri))
            prepare()
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            player.release()
            active?.cancel()
        }
    }

    fun export() {
        exporting = true
        player.pause()
        val out = File(ctx.cacheDir, "trim_${System.currentTimeMillis()}.mp4")
        val clip = ExoItem.Builder().setUri(item.uri).setClippingConfiguration(
            ExoItem.ClippingConfiguration.Builder()
                .setStartPositionMs(range.start.toLong())
                .setEndPositionMs(range.endInclusive.toLong())
                .build()
        ).build()
        val t = Transformer.Builder(ctx).addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                active = null
                scope.launch {
                    val uri = withContext(Dispatchers.IO) {
                        try {
                            Scrubber.mp4(out)
                            MediaOps.insert(ctx, item.name.substringBeforeLast('.') + "_trim.mp4", "video/mp4", true) { os ->
                                out.inputStream().use { it.copyTo(os) }
                            }
                        } catch (e: Exception) {
                            null
                        } finally {
                            out.delete()
                        }
                    }
                    exporting = false
                    vm.message = if (uri != null) "Saved to Movies/GalleryX" else "Couldn't save the clip"
                    if (uri != null) { vm.refresh(); vm.pop() }
                }
            }

            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                active = null
                out.delete()
                exporting = false
                vm.message = "Couldn't trim this video: ${exportException.errorCodeName}"
            }
        }).build()
        active = t
        t.start(clip, out.absolutePath)
    }

    Scaffold(topBar = {
        BackTopBar("Trim video", onBack = { vm.pop() }, actions = {
            TextButton(enabled = !exporting && range.endInclusive - range.start >= 500f, onClick = { export() }) {
                Text(if (exporting) "Saving…" else "Save clip")
            }
        })
    }) { inner ->
        Column(Modifier.fillMaxSize().padding(inner)) {
            Box(Modifier.fillMaxWidth().weight(1f).background(Color.Black)) {
                AndroidView(factory = { c -> PlayerView(c).apply { this.player = player } }, modifier = Modifier.fillMaxSize())
            }
            RangeSlider(
                value = range,
                onValueChange = {
                    val startMoved = it.start != range.start
                    range = it
                    player.seekTo((if (startMoved) it.start else it.endInclusive).toLong())
                },
                valueRange = 0f..total,
                enabled = !exporting,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Row(Modifier.padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
                Text(
                    "${formatDuration(range.start.toLong())}  →  ${formatDuration(range.endInclusive.toLong())}   " +
                        "(${formatDuration((range.endInclusive - range.start).toLong())})"
                )
            }
        }
    }
}
