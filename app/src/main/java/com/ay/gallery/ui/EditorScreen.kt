package com.ay.gallery.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.exifinterface.media.ExifInterface
import com.ay.gallery.GalleryViewModel
import com.ay.gallery.data.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Crop(val label: String, val ratio: Float) {
    ORIGINAL("Original", 0f), SQUARE("1:1", 1f), R43("4:3", 4f / 3f), R169("16:9", 16f / 9f), R34("3:4", 3f / 4f)
}

enum class Preset(val label: String) { NONE("None"), MONO("Mono"), SEPIA("Sepia"), VIVID("Vivid"), COOL("Cool"), WARM("Warm") }

data class EditParams(
    val rotation: Int = 0,
    val flip: Boolean = false,
    val crop: Crop = Crop.ORIGINAL,
    val preset: Preset = Preset.NONE,
    val brightness: Float = 0f,   // -1..1
    val contrast: Float = 1f,     // 0.5..1.5
    val saturation: Float = 1f,   // 0..2
)

private fun presetMatrix(p: Preset): ColorMatrix = ColorMatrix().apply {
    when (p) {
        Preset.NONE -> {}
        Preset.MONO -> setSaturation(0f)
        Preset.SEPIA -> set(floatArrayOf(
            0.393f, 0.769f, 0.189f, 0f, 0f,
            0.349f, 0.686f, 0.168f, 0f, 0f,
            0.272f, 0.534f, 0.131f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f))
        Preset.VIVID -> setSaturation(1.45f)
        Preset.COOL -> set(floatArrayOf(
            0.92f, 0f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f, 0f,
            0f, 0f, 1.12f, 0f, 6f,
            0f, 0f, 0f, 1f, 0f))
        Preset.WARM -> set(floatArrayOf(
            1.1f, 0f, 0f, 0f, 8f,
            0f, 1f, 0f, 0f, 0f,
            0f, 0f, 0.9f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f))
    }
}

/** One render path for both preview and final save, so what you see is what is saved. */
fun render(src: Bitmap, p: EditParams): Bitmap {
    val m = Matrix()
    if (p.flip) m.postScale(-1f, 1f)
    if (p.rotation != 0) m.postRotate(p.rotation * 90f)
    var bmp = if (m.isIdentity) src else Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)

    if (p.crop != Crop.ORIGINAL) {
        val target = p.crop.ratio
        val cur = bmp.width.toFloat() / bmp.height
        var w = bmp.width; var h = bmp.height
        if (cur > target) w = (bmp.height * target).toInt() else h = (bmp.width / target).toInt()
        bmp = Bitmap.createBitmap(bmp, (bmp.width - w) / 2, (bmp.height - h) / 2, w.coerceAtLeast(1), h.coerceAtLeast(1))
    }

    val cm = ColorMatrix().apply { setSaturation(p.saturation) }
    val c = p.contrast
    val t = 128f * (1f - c) + p.brightness * 255f
    cm.postConcat(ColorMatrix(floatArrayOf(
        c, 0f, 0f, 0f, t,
        0f, c, 0f, 0f, t,
        0f, 0f, c, 0f, t,
        0f, 0f, 0f, 1f, 0f)))
    cm.postConcat(presetMatrix(p.preset))

    val out = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
    Canvas(out).drawBitmap(bmp, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(cm) })
    return out
}

/** Decodes with a sample size so the longest side is <= maxSide, honouring EXIF rotation. */
fun loadBitmap(ctx: Context, uri: Uri, maxSide: Int): Bitmap? {
    val r = ctx.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    r.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
    val bmp = r.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: return null
    val orientation = runCatching {
        r.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }
    }.getOrNull() ?: 1
    val m = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
        else -> return bmp
    }
    return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(vm: GalleryViewModel, item: MediaItem) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var params by remember { mutableStateOf(EditParams()) }
    var saving by remember { mutableStateOf(false) }

    val small by produceState<Bitmap?>(null, item.id) {
        value = withContext(Dispatchers.IO) { loadBitmap(ctx, item.uri, 1280) }
    }
    val preview by produceState<Bitmap?>(null, small, params) {
        val s = small ?: return@produceState
        value = withContext(Dispatchers.Default) { render(s, params) }
    }

    Scaffold(
        topBar = {
            BackTopBar("Edit", onBack = { vm.pop() }, actions = {
                TextButton(
                    enabled = small != null && !saving,
                    onClick = {
                        saving = true
                        scope.launch {
                            val uri = try {
                                var alpha = false
                                withContext(Dispatchers.IO) {
                                    loadBitmap(ctx, item.uri, 4096)?.let {
                                        alpha = it.hasAlpha() && item.mime != "image/jpeg"
                                        render(it, params)
                                    }
                                }?.let { vm.saveEdited(it, alpha) }
                            } catch (e: OutOfMemoryError) {
                                null
                            }
                            saving = false
                            if (uri != null) {
                                vm.message = "Saved a copy to Pictures/GalleryX"
                                vm.pop()
                            } else vm.message = "Couldn't save the edit"
                        }
                    },
                ) { Text(if (saving) "Saving…" else "Save copy") }
            })
        },
    ) { inner ->
        Column(Modifier.fillMaxSize().padding(inner)) {
            Box(Modifier.fillMaxWidth().weight(1f).padding(8.dp), contentAlignment = Alignment.Center) {
                val bmp = preview
                if (bmp == null) CircularProgressIndicator()
                else Image(bmp.asImageBitmap(), "Preview", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp)
                    .let { it }, verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton({ params = params.copy(rotation = (params.rotation + 1) % 4) }) { Icon(Icons.Filled.RotateRight, "Rotate") }
                    IconButton({ params = params.copy(flip = !params.flip) }) { Icon(Icons.Filled.Flip, "Flip") }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Crop.entries.forEach { c ->
                            FilterChip(params.crop == c, { params = params.copy(crop = c) }, { Text(c.label) })
                        }
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Preset.entries.forEach { pr ->
                        FilterChip(params.preset == pr, { params = params.copy(preset = pr) }, { Text(pr.label) })
                    }
                }
                LabeledSlider("Brightness", params.brightness, -0.5f..0.5f) { params = params.copy(brightness = it) }
                LabeledSlider("Contrast", params.contrast, 0.6f..1.5f) { params = params.copy(contrast = it) }
                LabeledSlider("Saturation", params.saturation, 0f..2f) { params = params.copy(saturation = it) }
            }
        }
    }
}

@Composable
private fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.padding(end = 8.dp).weight(0.28f), style = MaterialTheme.typography.bodySmall)
        Slider(value, onChange, valueRange = range, modifier = Modifier.weight(0.72f))
    }
}
