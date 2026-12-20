package com.muddassir.safina

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Decodes the `data:image/png;base64,...` string a scene sends back. */
fun decodePngDataUrl(dataUrl: String): ByteArray? = runCatching {
    val base64 = dataUrl.substringAfter("base64,", "")
    if (base64.isBlank()) null else Base64.decode(base64, Base64.DEFAULT)
}.getOrNull()

/** True for a scene caught before it drew anything: one flat colour, or nothing readable. */
internal fun isBlankPicture(dataUrl: String): Boolean {
    val bytes = decodePngDataUrl(dataUrl) ?: return true
    val bitmap = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull() ?: return true
    val first = bitmap.getPixel(0, 0)
    for (y in 0 until bitmap.height step maxOf(1, bitmap.height / 40)) {
        for (x in 0 until bitmap.width step maxOf(1, bitmap.width / 40)) {
            if (bitmap.getPixel(x, y) != first) return false
        }
    }
    return true
}

@Composable
private fun rememberThumbnail(sceneId: String, version: Int): ImageBitmap? {
    if (!sceneId.startsWith(HTML_SCENE_PREFIX)) return null
    val context = LocalContext.current
    val store = remember { ZikrStore(context) }
    val id = sceneId.removePrefix(HTML_SCENE_PREFIX)
    // produceState keeps its old value when a key changes, so the scene gets its own state.
    return key(id) {
        val bitmap by produceState<ImageBitmap?>(initialValue = null, version) {
            val file = store.thumbnailFile(id)
            value = if (file.length() > 0L) {
                withContext(Dispatchers.IO) {
                    BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
                }
            } else null
        }
        bitmap
    }
}

/**
 * A real picture of the scene: the native scenes are drawn live at a small size,
 * uploaded scenes show the snapshot captured the first time they were rendered.
 */
@Composable
fun SceneThumb(
    sceneId: String,
    version: Int,
    modifier: Modifier = Modifier,
    corner: Dp = 16.dp
) {
    val isHtml = sceneId.startsWith(HTML_SCENE_PREFIX)
    val bitmap = rememberThumbnail(sceneId, version)
    Box(modifier.clip(RoundedCornerShape(corner))) {
        if (isHtml) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
            } else {
                HtmlScenePlaceholder(sceneId)
            }
        } else {
            NativeSceneThumb(sceneId)
        }
    }
}


@Composable
private fun NativeSceneThumb(sceneId: String) {
    val scene = Scenes.byId(sceneId)
    Canvas(Modifier.fillMaxSize()) {
        with(scene) {
            draw(
                SceneFrame(
                    progress = 0.35f,
                    time = 0.18f,
                    pulse = 1f,
                    ripple = 1f,
                    calm = true
                )
            )
        }
    }
    // Slight vignette for depth, the same treatment as the photo thumbnails.
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(
                listOf(Color.Transparent, Color(0xFF101410).copy(alpha = 0.16f))
            )
        )
    )
}

/** Shown only until the snapshot of an uploaded scene has been captured. */
@Composable
private fun HtmlScenePlaceholder(sceneId: String) {
    val colors = sceneColors(sceneId)
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.linearGradient(colors))
        drawCircle(
            Color.White.copy(alpha = 0.22f), size.width * 0.38f,
            Offset(size.width * 0.72f, size.height * 0.24f)
        )
        drawRect(
            Brush.verticalGradient(
                listOf(Color.Transparent, Color(0xFF0E1311).copy(alpha = 0.30f))
            ),
            size = Size(size.width, size.height)
        )
    }
}

/**
 * Silently renders each uploaded scene once, off-screen, to capture its artwork.
 * Runs one WebView at a time and only while some thumbnail is still missing.
 */
@Composable
fun ThumbnailHarvester(
    scenes: List<HtmlSceneMeta>,
    store: ZikrStore,
    version: Int,
    onCaptured: () -> Unit
) {
    val missing = remember(scenes, version) {
        scenes.filter { !store.hasThumbnail(it.id) }
    }
    var cursor by remember(version) { mutableIntStateOf(0) }
    val meta = missing.getOrNull(cursor)
    if (meta == null) return
    // Everything below belongs to one scene. Without the key, the first frame of the next
    // scene still held the previous document, and its picture was saved under the wrong name.
    key(meta.id) {
        HarvestScene(
            meta = meta,
            store = store,
            onDone = { url ->
                url?.let(::decodePngDataUrl)?.let { store.saveThumbnail(meta.id, it) }
                if (url != null) onCaptured()
                cursor++
            }
        )
    }
}

/** Renders one scene off-screen and reports its picture once, or null if it never drew. */
@Composable
private fun HarvestScene(meta: HtmlSceneMeta, store: ZikrStore, onDone: (String?) -> Unit) {
    val html by produceState<String?>(null) {
        value = withContext(Dispatchers.IO) { store.readHtml(meta.id) }
    }
    var handled by remember { mutableStateOf(false) }
    fun finish(url: String?) {
        if (handled) return
        handled = true
        onDone(url)
    }
    LaunchedEffect(Unit) {
        delay(14_000)
        finish(null)
    }
    val document = html ?: return
    Box(
        Modifier
            .offset(x = 0.dp, y = 0.dp)
            .alpha(0f)
            .size(300.dp, 460.dp)
    ) {
        HtmlSceneLayer(
            html = document,
            progress = 0.3f,
            tapSignal = 0,
            tapX = 0.5f,
            tapY = 0.65f,
            paused = false,
            captureFrame = true,
            onSnapshot = { finish(it) }
        )
    }
}
