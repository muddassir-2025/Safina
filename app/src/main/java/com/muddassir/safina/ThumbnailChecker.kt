package com.muddassir.safina

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.concurrent.TimeUnit
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Judges video thumbnails on the phone: how likely a picture shows nudity, underwear,
 * swimwear or tight, revealing clothes. Pictures never leave the device.
 *
 * TinyCLIP (MIT licence) turns a picture into numbers; `head.bin` holds two
 * small linear classifiers (whole picture, middle) trained on labelled YouTube thumbnails.
 */
internal class ThumbnailChecker private constructor(private val context: Context) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).build()
    private val mutex = Mutex()
    private var session: OrtSession? = null
    private var head = FloatArray(0)
    private val input = ByteBuffer.allocateDirect(3 * SIZE * SIZE * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val pixels = IntArray(SIZE * SIZE)

    // Newest last; saved so that a thumbnail is only ever checked once.
    private val scores = object : LinkedHashMap<String, Float>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Float>) = size > MAX_REMEMBERED
    }
    private val file = File(context.cacheDir, "thumbnail_scores_$MODEL_VERSION")
    private var unsaved = 0
    private val restored by lazy {
        runCatching {
            if (file.exists()) file.forEachLine { line ->
                val at = line.lastIndexOf(' ')
                line.substring(at + 1).toFloatOrNull()?.let { synchronized(scores) { scores[line.take(at)] = it } }
            }
        }
    }

    private fun remembered(key: String): Float? = synchronized(scores) { scores[key] }

    /** Gets the model ready, so the first page doesn't wait for it. */
    suspend fun prepare() = withContext(Dispatchers.Default) {
        runCatching { mutex.withLock { ready() } }.onFailure { Log.w(TAG, "The thumbnail model didn't load", it) }
        Unit
    }

    /** 0 (fine) to 1 (explicit), or null when the picture couldn't be checked. */
    suspend fun score(key: String, url: String, short: Boolean): Float? {
        return try {
            withContext(Dispatchers.IO) { restored }
            remembered(key)?.let { return it }
            val bitmap = withContext(Dispatchers.IO) { download(url) } ?: return null
            val score = withContext(Dispatchers.Default) { mutex.withLock { judge(bitmap, short) } }
            synchronized(scores) { scores[key] = score; unsaved++ }
            if (unsaved >= SAVE_EVERY) save()
            score
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Includes a missing native library; the picture then stays blurred.
            Log.w(TAG, "Couldn't check a thumbnail", e)
            null
        }
    }

    suspend fun save() = withContext(Dispatchers.IO) {
        val lines = synchronized(scores) {
            if (unsaved == 0) return@withContext
            unsaved = 0
            scores.entries.joinToString("\n") { "${it.key} ${it.value}" }
        }
        runCatching { file.writeText(lines) }
        Unit
    }

    private fun download(url: String): Bitmap? {
        val parsed = url.toHttpUrlOrNull() ?: return null
        if (!parsed.isHttps || IMAGE_HOSTS.none { parsed.host.endsWith(it) }) return null
        client.newCall(Request.Builder().url(parsed).build()).execute().use { response ->
            val bytes = response.body?.bytes()
            if (!response.isSuccessful || bytes == null) return null
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }
    }

    private fun ready(): OrtSession {
        return session ?: run {
            head = context.assets.open("vision/head.bin").use { stream ->
                val floats = ByteBuffer.wrap(stream.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                FloatArray(floats.remaining()).also { floats.get(it) }
            }
            // Mapped from the APK, where it is stored uncompressed, instead of copied to the heap.
            val model = context.assets.openFd("vision/tinyclip_vision.onnx").use { fd ->
                fd.createInputStream().use { it.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.length) }
            }
            val options = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(2, 4))
                // Idle threads must not keep spinning while the user scrolls.
                addConfigEntry("session.intra_op.allow_spinning", "0")
            }
            OrtEnvironment.getEnvironment().createSession(model, options).also { session = it }
        }
    }

    private fun judge(bitmap: Bitmap, short: Boolean): Float {
        val session = ready()
        val start = System.nanoTime()
        // A Short's thumbnail is a wide picture with the real one in its middle.
        val width = if (short && bitmap.width > bitmap.height) (bitmap.height * 9f / 16f).roundToInt() else bitmap.width
        var score = look(session, bitmap, width, first = true)
        // An unclear picture gets a closer look at its middle.
        if (score > 0.2f && score < 0.9f) score = (score + look(session, bitmap, minOf(bitmap.width, bitmap.height), first = false)) / 2
        if (BuildConfig.DEBUG) Log.d(TAG, "checked in ${(System.nanoTime() - start) / 1_000_000} ms")
        return score
    }

    /** Scores the middle [width] pixels with the classifier trained for that view. */
    private fun look(session: OrtSession, bitmap: Bitmap, width: Int, first: Boolean): Float {
        val middle = Bitmap.createBitmap(bitmap, (bitmap.width - width) / 2, 0, width, bitmap.height)
        Bitmap.createScaledBitmap(middle, SIZE, SIZE, true).getPixels(pixels, 0, SIZE, 0, 0, SIZE, SIZE)
        input.clear()
        for (channel in 0..2) {
            val shift = 16 - 8 * channel
            for (pixel in pixels) input.put(((pixel shr shift and 0xFF) / 255f - MEAN[channel]) / DEVIATION[channel])
        }
        input.rewind()
        val features = OnnxTensor.createTensor(
            OrtEnvironment.getEnvironment(), input, longArrayOf(1, 3, SIZE.toLong(), SIZE.toLong())
        ).use { tensor ->
            session.run(mapOf("pixel_values" to tensor)).use { result ->
                @Suppress("UNCHECKED_CAST")
                (result[0].value as Array<FloatArray>)[0]
            }
        }
        val length = sqrt(features.fold(0f) { sum, v -> sum + v * v })
        val from = if (first) 0 else features.size + 1
        var sum = head[from + features.size]
        for (i in features.indices) sum += features[i] / length * head[from + i]
        return 1f / (1f + exp(-sum))
    }

    companion object {
        @Volatile private var shared: ThumbnailChecker? = null

        /** One for the whole app: the model is too large to hold twice. */
        fun get(context: Context): ThumbnailChecker = shared ?: synchronized(this) {
            shared ?: ThumbnailChecker(context.applicationContext).also { shared = it }
        }

        private const val TAG = "SafinaThumbs"
        private const val SIZE = 224
        private const val MODEL_VERSION = 1
        private const val MAX_REMEMBERED = 6000
        private const val SAVE_EVERY = 25
        private val IMAGE_HOSTS = listOf(".ytimg.com", ".ggpht.com", ".googleusercontent.com")
        private val MEAN = floatArrayOf(0.48145466f, 0.4578275f, 0.40821073f)
        private val DEVIATION = floatArrayOf(0.26862954f, 0.26130258f, 0.27577711f)
    }
}
