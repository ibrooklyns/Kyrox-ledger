package com.kyrox.ledger

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

// ---------------------------------------------------------------------------------------------
// Domains
// ---------------------------------------------------------------------------------------------

object LogoDomains {

    private val VALID = Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$")

    /**
     * "https://www.OpenAI.com/research?x=1" -> "openai.com". Returns "" when the text is not a usable
     * domain, so callers can treat blank as "no domain".
     */
    fun normalize(raw: String): String {
        var s = raw.trim().lowercase()
        if (s.isEmpty()) return ""
        s = s.substringAfter("://", s)
        s = s.substringBefore('/').substringBefore('?').substringBefore('#')
        s = s.substringAfterLast('@').substringBefore(':')
        s = s.trim().trimEnd('.')
        if (s.startsWith("www.")) s = s.removePrefix("www.")
        return if (VALID.matches(s)) s else ""
    }

    /** Stored form of the overrides: one "PROVIDER_NAME=domain" per line. */
    fun parseCustom(raw: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        raw.lineSequence().forEach { line ->
            val name = line.substringBefore('=', "").trim()
            val domain = normalize(line.substringAfter('=', ""))
            if (name.isNotEmpty() && domain.isNotEmpty() && Provider.entries.any { it.name == name }) {
                out[name] = domain
            }
        }
        return out
    }

    fun serializeCustom(map: Map<String, String>): String =
        map.entries.joinToString("\n") { "${it.key}=${it.value}" }

    fun parseSet(raw: String): Set<String> =
        raw.split(',').map { it.trim() }.filter { n -> n.isNotEmpty() && Provider.entries.any { it.name == n } }.toSet()

    fun serializeSet(set: Set<String>): String = set.sorted().joinToString(",")
}

/** The remote logo providers. [id] is what is stored in the preferences. */
enum class LogoSource(val id: String, val label: String) {
    LOGOKIT("logokit", "LogoKit"),
    LOGODEV("logodev", "Logo.dev");

    companion object {
        fun fromId(id: String): LogoSource = entries.firstOrNull { it.id == id } ?: LOGOKIT
    }
}

/**
 * Embedded logos: PNG files bundled in res/drawable-nodpi named embed_<provider name in lower case>
 * (embed_chatgpt.png, embed_google_ai_studio.png ...). Returns 0 when a service has none.
 */
private val embeddedCache = HashMap<String, Int>()

fun embeddedRes(context: Context, provider: Provider): Int = synchronized(embeddedCache) {
    embeddedCache.getOrPut(provider.name) {
        context.resources.getIdentifier("embed_" + provider.name.lowercase(), "drawable", context.packageName)
    }
}

/**
 * Everything the logo component needs, provided once at the root through [LocalLogoConfig].
 * [epoch] changes whenever the cache is cleared so every visible logo reloads.
 */
@Immutable
data class LogoConfig(
    val enabled: Boolean = true,
    val source: LogoSource = LogoSource.LOGOKIT,
    val kitToken: String = "",
    val devToken: String = "",
    val custom: Map<String, String> = emptyMap(),
    val embedded: Set<String> = emptySet(),
    val epoch: Int = 0
) {
    /** The key of the selected provider. */
    val token: String get() = tokenOf(source)

    fun tokenOf(s: LogoSource): String = if (s == LogoSource.LOGODEV) devToken else kitToken

    /** Remote logos are only REQUESTED with the switch on AND a key present (saved ones show without a key). */
    val active: Boolean get() = enabled && token.isNotBlank()

    /** The user's own domain for [p] if set, otherwise the built-in one. */
    fun domainFor(p: Provider): String = custom[p.name]?.takeIf { it.isNotBlank() } ?: p.domain
}

val LocalLogoConfig = compositionLocalOf { LogoConfig() }

/** Puts the ViewModel's logo settings into composition for everything below it. */
@Composable
fun ProvideLogoConfig(vm: MainViewModel, content: @Composable () -> Unit) {
    val config by vm.logoConfig.collectAsState()
    val demoMode by vm.demoMode.collectAsState()
    // Demo uses only bundled/fallback marks; it neither reads the user's downloaded logo cache
    // nor makes remote logo requests while the disposable session is active.
    CompositionLocalProvider(LocalLogoConfig provides if (demoMode) config.copy(enabled = false) else config, content = content)
}

// ---------------------------------------------------------------------------------------------
// Fetching + caching
// ---------------------------------------------------------------------------------------------

/**
 * Downloads logos by domain from the chosen provider and keeps them for good: a small in-memory LRU on top
 * of PNG files in the app's private files directory (not the cache directory, which Android may empty).
 *
 * The rules, so a free plan's request limit is spent once per logo and never again:
 *  - A saved logo never expires and is never re-downloaded. Only the user removes it ("Delete downloaded logos").
 *  - An error never deletes a saved logo.
 *  - A 404 ("no logo for this domain") is remembered on disk for two weeks.
 *  - A 401 / 403 / 429 / 5xx answer starts a back-off (1 h, then 6 h, then 24 h) that is saved on disk, so
 *    neither a scroll nor an app restart turns into a retry storm. One success ends it.
 *  - Being offline costs no request; it is retried in memory after a minute.
 *  - Downloads run a few at a time, so a burst stops at the first refusal instead of sending 50 requests.
 *  - With no key the store is cache-only: saved logos still show, nothing is requested.
 */
object LogoStore {

    private fun url(source: LogoSource, domain: String, token: String): String {
        val t = URLEncoder.encode(token, "UTF-8")
        return when (source) {
            LogoSource.LOGOKIT -> "https://img.logokit.com/$domain?token=$t&fallback=404"
            // fallback=404: without it logo.dev answers 200 with a generated monogram, which would hide our own fallback.
            LogoSource.LOGODEV -> "https://img.logo.dev/$domain?token=$t&size=256&format=png&fallback=404"
        }
    }
    private const val MAX_BYTES = 512 * 1024
    private const val MAX_SIDE = 256
    private const val NONE_MS = 14L * 24 * 60 * 60 * 1000        // "no logo" answers: ask again after two weeks
    private const val SHORT_RETRY_MS = 60_000L                   // offline / unreadable reply: in memory only
    private const val HOUR_MS = 60L * 60 * 1000
    private val BACKOFF_MS = longArrayOf(1 * HOUR_MS, 6 * HOUR_MS, 24 * HOUR_MS)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gate = Semaphore(3)
    private val lock = Any()
    private val inflight = HashMap<String, Deferred<Bitmap?>>()
    private val failedUntil = HashMap<String, Long>()
    private var dir: File? = null

    /** Bumped by [clear]; part of every cache key, so a download started before a clear can never land after it. */
    @Volatile private var generation = 0

    private val memory = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun init(context: Context) {
        if (dir != null) return
        val app = context.applicationContext
        val d = File(app.filesDir, "logos").apply { mkdirs() }
        dir = d
        // Logos used to live in cacheDir, which Android can empty at any time. Move them over so nothing is downloaded twice.
        runCatching {
            val old = File(app.cacheDir, "logokit")
            old.listFiles()?.forEach { f ->
                if (f.extension == "png") {
                    val t = File(d, f.name)
                    if (!t.exists() && !f.renameTo(t)) runCatching { f.copyTo(t) }
                }
            }
            old.deleteRecursively()
        }
    }

    private fun key(source: LogoSource, domain: String) = "$generation/${source.id}/$domain"

    private fun fileFor(source: LogoSource, domain: String, ext: String): File? {
        val d = dir ?: return null
        val hash = MessageDigest.getInstance("SHA-1").digest("${source.id}/$domain".toByteArray())
            .joinToString("") { "%02x".format(it) }
        return File(d, "$hash.$ext")
    }

    /** Memory-only lookup; lets a logo that was already shown appear on the very first frame. */
    fun peek(source: LogoSource, domain: String): Bitmap? = synchronized(lock) { memory.get(key(source, domain)) }

    /**
     * Returns the logo for [domain] or null when none can be had right now. Never throws.
     * A blank [token] means cache-only: saved logos are returned, nothing is requested.
     */
    suspend fun load(domain: String, token: String, source: LogoSource): Bitmap? {
        if (domain.isBlank()) return null
        val k = key(source, domain)
        val job: Deferred<Bitmap?> = synchronized(lock) {
            memory.get(k)?.let { hit -> return hit }
            val until = failedUntil[k]
            if (until != null && until > System.currentTimeMillis()) return null
            inflight.getOrPut(k) {
                scope.async {
                    try {
                        gate.withPermit { fetch(source, domain, token, k) }
                    } finally {
                        synchronized(lock) { inflight.remove(k) }
                    }
                }
            }
        }
        return runCatching { job.await() }.getOrNull()
    }

    private fun fetch(source: LogoSource, domain: String, token: String, k: String): Bitmap? {
        val png = fileFor(source, domain, "png")
        val none = fileFor(source, domain, "none")
        val now = System.currentTimeMillis()

        // 1) A saved logo is final: no expiry, no second download.
        if (png != null && png.exists()) {
            decodeFile(png)?.let { return remember(k, it) }
            runCatching { png.delete() } // unreadable file: drop it and fetch a fresh copy below
        }
        // 2) No key: cache-only, there is nothing to ask.
        if (token.isBlank()) return null
        // 3) The provider recently said it has no logo for this domain.
        if (none != null && none.exists()) {
            if (now - none.lastModified() < NONE_MS) return miss(k, NONE_MS)
            runCatching { none.delete() }
        }
        // 4) The provider recently refused us (key problem, rate limit, outage): wait the back-off out.
        if (blockedNow(source, now)) return miss(k, SHORT_RETRY_MS)
        // 5) Network.
        return when (val result = download(source, domain, token)) {
            is Download.Image -> {
                png?.let { writeAtomic(it, result.bytes) }
                none?.delete()
                clearBlock(source)
                val bmp = decode(result.bytes)
                if (bmp != null) remember(k, bmp) else miss(k, SHORT_RETRY_MS)
            }
            Download.NotFound -> {
                none?.let { runCatching { it.writeBytes(ByteArray(0)); it.setLastModified(now) } }
                clearBlock(source)
                miss(k, NONE_MS)
            }
            Download.Rejected -> {
                startBlock(source)
                miss(k, SHORT_RETRY_MS)
            }
            Download.Offline -> miss(k, SHORT_RETRY_MS)
        }
    }

    private fun remember(k: String, bmp: Bitmap): Bitmap {
        synchronized(lock) {
            if (k.startsWith("$generation/")) {
                memory.put(k, bmp)
                failedUntil.remove(k)
            }
        }
        return bmp
    }

    private fun miss(k: String, ms: Long): Bitmap? {
        synchronized(lock) { failedUntil[k] = System.currentTimeMillis() + ms }
        return null
    }

    // --- Back-off after a refusal, saved on disk: the file's content is the strike count, its date the last strike. ---

    private fun blockFile(source: LogoSource): File? = dir?.let { File(it, "blocked.${source.id}") }

    private fun strikes(f: File): Int = runCatching { f.readText().trim().toInt() }.getOrDefault(1)

    private fun blockedNow(source: LogoSource, now: Long): Boolean {
        val f = blockFile(source) ?: return false
        if (!f.exists()) return false
        val n = strikes(f).coerceIn(1, BACKOFF_MS.size)
        return now - f.lastModified() < BACKOFF_MS[n - 1]
    }

    private fun startBlock(source: LogoSource) {
        synchronized(lock) {
            val f = blockFile(source) ?: return
            val now = System.currentTimeMillis()
            // Several downloads of one burst can fail together; only the first counts as a new strike.
            if (blockedNow(source, now)) return
            val prev = if (f.exists()) strikes(f) else 0
            runCatching {
                f.writeText(minOf(prev + 1, BACKOFF_MS.size).toString())
                f.setLastModified(now)
            }
        }
    }

    private fun clearBlock(source: LogoSource) {
        runCatching { blockFile(source)?.delete() }
    }

    private fun writeAtomic(target: File, bytes: ByteArray) {
        runCatching {
            val tmp = File(target.parentFile, target.name + ".tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(target)) {
                target.writeBytes(bytes)
                tmp.delete()
            }
        }
    }

    private sealed interface Download {
        class Image(val bytes: ByteArray) : Download
        /** 404 / 410 or an unusable body: this domain has no logo. */
        data object NotFound : Download
        /** The provider answered with an error (401, 403, 429, 5xx ...): back off. */
        data object Rejected : Download
        /** No connection, a timeout or a captive-portal page: nothing was spent, retry soon. */
        data object Offline : Download
    }

    private fun download(source: LogoSource, domain: String, token: String): Download {
        var conn: HttpURLConnection? = null
        return try {
            val url = URL(url(source, domain, token))
            val c = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 6_000
                readTimeout = 8_000
                instanceFollowRedirects = true
                requestMethod = "GET"
                setRequestProperty("Accept", "image/*")
            }
            conn = c
            when (val code = c.responseCode) {
                200 -> {
                    val type = c.contentType.orEmpty()
                    if (!type.startsWith("image/")) return Download.Offline
                    val out = ByteArrayOutputStream()
                    c.inputStream.use { input ->
                        val buf = ByteArray(8 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            if (out.size() > MAX_BYTES) return Download.NotFound
                        }
                    }
                    if (out.size() == 0) Download.NotFound else Download.Image(out.toByteArray())
                }
                404, 410 -> Download.NotFound
                else -> if (code in 100..199) Download.Offline else Download.Rejected
            }
        } catch (_: Exception) {
            Download.Offline
        } finally {
            conn?.disconnect()
        }
    }

    private fun decodeFile(f: File): Bitmap? = runCatching { decode(f.readBytes()) }.getOrNull()

    private fun decode(bytes: ByteArray): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= MAX_SIDE && bounds.outHeight / (sample * 2) >= MAX_SIDE) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }.getOrNull()

    /**
     * Forgets "no logo" answers and back-offs but KEEPS every saved logo. Used when the key changes, so services
     * that failed under the old key get one fresh try without re-downloading the ones we already have.
     */
    fun forgetMisses() {
        synchronized(lock) { failedUntil.clear() }
        runCatching {
            dir?.listFiles()?.forEach { if (it.extension == "none" || it.name.startsWith("blocked.")) it.delete() }
        }
    }

    /** Disk space taken by the saved logos (bookkeeping files for failed lookups are not counted). */
    fun sizeBytes(): Long = runCatching {
        dir?.listFiles()?.filter { it.extension == "png" }?.sumOf { it.length() } ?: 0L
    }.getOrDefault(0L)

    /** The user's explicit "delete": forgets every logo (memory + disk) and every remembered failure. */
    fun clear() {
        synchronized(lock) {
            generation++
            memory.evictAll()
            failedUntil.clear()
            inflight.clear()
        }
        runCatching { dir?.listFiles()?.forEach { it.delete() } }
    }
}

// ---------------------------------------------------------------------------------------------
// The shared logo component
// ---------------------------------------------------------------------------------------------

/**
 * THE logo used for an AI service everywhere in the app (reset tab selector, accounts, groups, sheets).
 * Shows the remote logo (LogoKit or Logo.dev) of the service's domain when a key is set and the logo is available; in every
 * other case ([fallback]) it shows the letter / drawn-mark badge, so nothing ever looks broken.
 */
@Composable
fun DomainLogo(
    provider: Provider,
    size: Dp,
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    fallback: @Composable (Dp) -> Unit = { ProviderFallback(provider, it) }
) {
    val config = LocalLogoConfig.current
    val context = LocalContext.current
    val domain = config.domainFor(provider)
    val embedRes = remember(provider) { embeddedRes(context, provider) }
    // A service can be pinned to its embedded logo (for when the API returns a wrong one).
    val pinned = embedRes != 0 && provider.name in config.embedded
    // Without a key the store is cache-only: saved logos still show, nothing is requested.
    val remote = !pinned && config.enabled && domain.isNotEmpty()

    val logo: State<ImageBitmap?> = produceState<ImageBitmap?>(
        initialValue = if (remote) LogoStore.peek(config.source, domain)?.asImageBitmap() else null,
        remote, domain, config.token, config.source, config.epoch
    ) {
        value = if (remote) LogoStore.load(domain, config.token, config.source)?.asImageBitmap() else null
    }

    // Bundled logo (decoded once per service) for when no remote logo is available.
    val embedded: ImageBitmap? = if (embedRes != 0) ImageBitmap.imageResource(embedRes) else null

    Box(modifier.size(size).clip(shape)) {
        Crossfade(targetState = logo.value, animationSpec = pTween(160), label = "logo") { img ->
            val art = img ?: embedded
            if (art != null) {
                LogoPlate(art, provider.label, size, shape)
            } else {
                fallback(size)
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Theme-adapted logo plate: a soft slate (dark) / neutral (Light) squircle instead of a white square.
// ---------------------------------------------------------------------------------------------

/** What kind of artwork a logo bitmap is; decides how it is placed on the plate so it stays crisp and legible. */
internal enum class LogoTone {
    /** Transparent, near-monochrome dark mark (ChatGPT, Cursor...): inverted to soft white on dark themes. */
    DARK_MARK,
    /** Transparent, near-monochrome light mark: turned dark on the Light theme. */
    LIGHT_MARK,
    /** Transparent coloured mark: drawn as is. */
    COLOR,
    /** Opaque artwork with its own coloured background (an app icon): fills the squircle. */
    FILLED,
    /** Opaque white-background, near-monochrome artwork: inverted on dark themes, fills the squircle. */
    WHITE_MONO,
    /** Opaque white-background coloured artwork: fills the squircle, slightly dimmed on dark themes. */
    WHITE_COLOR
}

/** Samples a 24x24 copy of [bmp] and classifies it. Never throws: anything unreadable counts as [LogoTone.COLOR]. */
internal fun analyzeLogo(bmp: ImageBitmap): LogoTone = runCatching {
    val n = 24
    val small = Bitmap.createScaledBitmap(bmp.asAndroidBitmap(), n, n, true)
    val px = IntArray(n * n)
    small.getPixels(px, 0, n, 0, 0, n, n)
    var opaque = 0
    var lum = 0f
    var chroma = 0f
    for (c in px) {
        val a = (c ushr 24) and 0xFF
        if (a < 128) continue
        val r = ((c shr 16) and 0xFF) / 255f
        val g = ((c shr 8) and 0xFF) / 255f
        val b = (c and 0xFF) / 255f
        opaque++
        lum += 0.2126f * r + 0.7152f * g + 0.0722f * b
        chroma += maxOf(r, g, b) - minOf(r, g, b)
    }
    if (opaque == 0) return@runCatching LogoTone.COLOR
    val avgLum = lum / opaque
    val avgChroma = chroma / opaque
    val mono = avgChroma < 0.12f
    val corners = intArrayOf(px[0], px[n - 1], px[n * (n - 1)], px[n * n - 1])
    val cornersOpaque = corners.all { ((it ushr 24) and 0xFF) >= 200 }
    if (opaque.toFloat() / (n * n) > 0.92f && cornersOpaque) {
        val cornerLum = corners.map {
            (0.2126f * ((it shr 16) and 0xFF) + 0.7152f * ((it shr 8) and 0xFF) + 0.0722f * (it and 0xFF)) / 255f
        }.average().toFloat()
        return@runCatching when {
            cornerLum < 0.9f -> LogoTone.FILLED
            mono -> LogoTone.WHITE_MONO
            else -> LogoTone.WHITE_COLOR
        }
    }
    when {
        mono && avgLum < 0.22f -> LogoTone.DARK_MARK
        mono && avgLum > 0.82f -> LogoTone.LIGHT_MARK
        else -> LogoTone.COLOR
    }
}.getOrDefault(LogoTone.COLOR)

private val InvertFilter = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f
        )
    )
)
private val DimFilter = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            0.86f, 0f, 0f, 0f, 0f,
            0f, 0.86f, 0f, 0f, 0f,
            0f, 0f, 0.86f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        )
    )
)

/** The logo on its plate. Replaces the old solid-white square; transparent marks are tinted for contrast. */
@Composable
private fun LogoPlate(art: ImageBitmap, label: String, size: Dp, shape: Shape) {
    val p = LocalPalette.current
    val tone = remember(art) { analyzeLogo(art) }
    val inkOnDark = Color(0xFFF2F2F7)
    val inkOnLight = Color(0xFF1C1C22)
    val full = tone == LogoTone.FILLED || tone == LogoTone.WHITE_MONO || tone == LogoTone.WHITE_COLOR
    val filter: ColorFilter? = when {
        tone == LogoTone.DARK_MARK && p.dark -> ColorFilter.tint(inkOnDark, BlendMode.SrcIn)
        tone == LogoTone.LIGHT_MARK && !p.dark -> ColorFilter.tint(inkOnLight, BlendMode.SrcIn)
        tone == LogoTone.WHITE_MONO && p.dark -> InvertFilter
        tone == LogoTone.WHITE_COLOR && p.dark -> DimFilter
        else -> null
    }
    // Small badges (chips, 14-16dp) need the mark bigger inside the plate than list tiles do.
    val inner = if (size < 24.dp) 0.80f else 0.60f
    Box(
        Modifier
            .size(size)
            .background(p.logoPlate)
            .then(if (size >= 24.dp) Modifier.hairlineBorder(shape) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Image(
            bitmap = art,
            contentDescription = label,
            contentScale = if (full) ContentScale.Crop else ContentScale.Fit,
            colorFilter = filter,
            modifier = if (full) Modifier.size(size) else Modifier.size(size * inner)
        )
    }
}
