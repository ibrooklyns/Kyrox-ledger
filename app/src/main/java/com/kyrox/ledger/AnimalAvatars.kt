package com.kyrox.ledger

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

// ---------------------------------------------------------------------------------------------
// Animal avatars: flat, faceted, filled shapes in each animal's own colours on a soft tinted disc.
//
// An account's `photo` is either "" (use the animal picked from its email), "animal:<id>" (the
// animal the person chose), or a file path (a gallery photo).
// ---------------------------------------------------------------------------------------------

const val ANIMAL_PREFIX = "animal:"

const val ORB_PREFIX = "orb:"

fun isAnimalPhoto(photo: String) = photo.startsWith(ANIMAL_PREFIX)
fun animalIdOf(photo: String): String? = photo.removePrefix(ANIMAL_PREFIX).takeIf { isAnimalPhoto(photo) && it.isNotEmpty() }
fun isOrbPhoto(photo: String) = photo.startsWith(ORB_PREFIX)
fun orbSeedOf(photo: String): String? = photo.removePrefix(ORB_PREFIX).takeIf { isOrbPhoto(photo) && it.isNotEmpty() }
/** True when the picture is drawn by the app (an animal or an orb) rather than read from a file. */
fun isGeneratedPhoto(photo: String) = isAnimalPhoto(photo) || isOrbPhoto(photo)

/** One filled facet: an ARGB colour and a path in a 100 x 100 box (M, L, H, V, Z only). */
class Facet(val color: Long, val d: String) { val path by lazy { parseAngular(d) } }

/** [tint] is the animal's main colour; it also tints the disc behind it. Facets paint back to front. */
class Animal(val id: String, val name: String, val tint: Long, val facets: List<Facet>) {
    /** Union of every facet's bounds, so each face can be centred and scaled to the same size. */
    val bounds: Rect by lazy {
        var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
        facets.forEach { val q = it.path.getBounds(); l = minOf(l, q.left); t = minOf(t, q.top); r = maxOf(r, q.right); b = maxOf(b, q.bottom) }
        Rect(l, t, r, b)
    }
}

private fun f(c: String, d: String) = Facet(0xFF000000L or c.removePrefix("#").toLong(16), d)

val ANIMALS: List<Animal> = listOf(
    Animal("cat", "Cat", 0xFF000000L or 0xF2A65AL, listOf(
        f("#E58F3E", "M20 22L42 36L22 54Z"),
        f("#E58F3E", "M80 22L58 36L78 54Z"),
        f("#F2A65A", "M20 22L42 34H58L80 22L84 56L66 84H34L16 56Z"),
        f("#FFF1E0", "M36 62L50 56L64 62L58 80H42Z"),
        f("#2B2B33", "M30 48L44 50L38 55Z"),
        f("#2B2B33", "M70 48L56 50L62 55Z"),
        f("#D9667A", "M45 62H55L50 68Z")
    )),
    Animal("dog", "Dog", 0xFF000000L or 0xC99A6BL, listOf(
        f("#8A5A3B", "M32 28L12 42L18 70L32 62Z"),
        f("#8A5A3B", "M68 28L88 42L82 70L68 62Z"),
        f("#C99A6B", "M34 24H66L72 52L64 82L50 88L36 82L28 52Z"),
        f("#F3E3CC", "M38 58L50 54L62 58L58 80H42Z"),
        f("#2B2B33", "M36 44L44 42L42 50Z"),
        f("#2B2B33", "M64 44L56 42L58 50Z"),
        f("#2B2B33", "M44 60H56L50 68Z")
    )),
    Animal("fox", "Fox", 0xFF000000L or 0xE8743BL, listOf(
        f("#C95A25", "M14 16L40 34L20 52Z"),
        f("#C95A25", "M86 16L60 34L80 52Z"),
        f("#E8743B", "M14 16L38 34H62L86 16L88 50L50 90L12 50Z"),
        f("#FFF4E8", "M12 50L38 58L50 90Z"),
        f("#FFF4E8", "M88 50L62 58L50 90Z"),
        f("#2B2B33", "M30 46L44 50L36 56Z"),
        f("#2B2B33", "M70 46L56 50L64 56Z"),
        f("#2B2B33", "M45 82H55L50 90Z")
    )),
    Animal("bear", "Bear", 0xFF000000L or 0x9B6B4AL, listOf(
        f("#7A4F34", "M16 34L26 16L44 26Z"),
        f("#7A4F34", "M84 34L74 16L56 26Z"),
        f("#9B6B4A", "M34 26H66L82 44V66L66 86H34L18 66V44Z"),
        f("#E6C7A4", "M38 60L50 56L62 60L58 78H42Z"),
        f("#2B2B33", "M32 46L40 44L38 52Z"),
        f("#2B2B33", "M68 46L60 44L62 52Z"),
        f("#2B2B33", "M45 60H55L50 67Z")
    )),
    Animal("rabbit", "Rabbit", 0xFF000000L or 0xE7E2EEL, listOf(
        f("#F4B6C6", "M38 10L46 14L45 40L38 42Z"),
        f("#F4B6C6", "M62 10L54 14L55 40L62 42Z"),
        f("#CFC8DC", "M34 4L48 10L46 44L32 46L26 24Z"),
        f("#CFC8DC", "M66 4L52 10L54 44L68 46L74 24Z"),
        f("#E7E2EE", "M24 58L38 44H62L76 58V72L60 88H40L24 72Z"),
        f("#2B2B33", "M32 58L42 56L38 64Z"),
        f("#2B2B33", "M68 58L58 56L62 64Z"),
        f("#F08AA3", "M45 70H55L50 76Z")
    )),
    Animal("owl", "Owl", 0xFF000000L or 0x8B7355L, listOf(
        f("#6E5A40", "M18 20L40 34L20 56Z"),
        f("#6E5A40", "M82 20L60 34L80 56Z"),
        f("#8B7355", "M20 22L38 34H62L80 22V64L64 88H36L20 64Z"),
        f("#F1E3C4", "M24 54L38 42L50 54L38 68Z"),
        f("#F1E3C4", "M76 54L62 42L50 54L62 68Z"),
        f("#2B2B33", "M34 55L38 50L42 55L38 60Z"),
        f("#2B2B33", "M66 55L62 50L58 55L62 60Z"),
        f("#F2B632", "M45 62H55L50 76Z")
    )),
    Animal("wolf", "Wolf", 0xFF000000L or 0x7F8A99L, listOf(
        f("#5E6876", "M16 14L42 34L20 54Z"),
        f("#5E6876", "M84 14L58 34L80 54Z"),
        f("#7F8A99", "M18 16L40 34H60L82 16L88 52L62 72L50 90L38 72L12 52Z"),
        f("#DDE3EA", "M38 72L50 60L62 72L50 90Z"),
        f("#F2C94C", "M28 48L44 52L36 57Z"),
        f("#F2C94C", "M72 48L56 52L64 57Z"),
        f("#2B2B33", "M45 82H55L50 90Z")
    )),
    Animal("lion", "Lion", 0xFF000000L or 0xE0A93BL, listOf(
        f("#B5762A", "M50 6L66 14L82 12L86 30L94 46L88 62L90 78L72 82L62 94H38L28 82L10 78L12 62L6 46L14 30L18 12L34 14Z"),
        f("#E0A93B", "M32 34L50 28L68 34L72 62L60 82H40L28 62Z"),
        f("#F6E2B3", "M40 62L50 58L60 62L56 78H44Z"),
        f("#2B2B33", "M34 48L44 50L38 55Z"),
        f("#2B2B33", "M66 48L56 50L62 55Z"),
        f("#2B2B33", "M45 60H55L50 66Z")
    )),
    Animal("panda", "Panda", 0xFF000000L or 0xF2F2F2L, listOf(
        f("#2B2B33", "M16 32L28 14L44 24Z"),
        f("#2B2B33", "M84 32L72 14L56 24Z"),
        f("#F2F2F2", "M34 26H66L82 44V66L66 86H34L18 66V44Z"),
        f("#2B2B33", "M26 46L44 44L46 58L34 62Z"),
        f("#2B2B33", "M74 46L56 44L54 58L66 62Z"),
        f("#FFFFFF", "M36 52L40 50L40 55Z"),
        f("#FFFFFF", "M64 52L60 50L60 55Z"),
        f("#2B2B33", "M45 68H55L50 75Z")
    )),
    Animal("koala", "Koala", 0xFF000000L or 0x9AA3AEL, listOf(
        f("#6F7882", "M6 36L16 18L34 22L36 44L20 52Z"),
        f("#6F7882", "M94 36L84 18L66 22L64 44L80 52Z"),
        f("#B9C0C8", "M14 34L20 26L28 30Z"),
        f("#B9C0C8", "M86 34L80 26L72 30Z"),
        f("#9AA3AE", "M30 24H70L78 50L68 82H32L22 50Z"),
        f("#3A3A42", "M42 50H58L56 72H44Z"),
        f("#2B2B33", "M32 44L40 42L38 50Z"),
        f("#2B2B33", "M68 44L60 42L62 50Z")
    )),
    Animal("deer", "Deer", 0xFF000000L or 0xC48A52L, listOf(
        f("#8A5A3B", "M32 32L26 14L16 6L22 18L12 18L26 22Z"),
        f("#8A5A3B", "M68 32L74 14L84 6L78 18L88 18L74 22Z"),
        f("#A06E40", "M32 38L10 32L18 50L34 48Z"),
        f("#A06E40", "M68 38L90 32L82 50L66 48Z"),
        f("#C48A52", "M34 28H66L72 52L58 88H42L28 52Z"),
        f("#F3E3CC", "M40 66L50 62L60 66L56 84H44Z"),
        f("#2B2B33", "M36 46L44 46L40 53Z"),
        f("#2B2B33", "M64 46L56 46L60 53Z"),
        f("#2B2B33", "M45 80H55L50 88Z")
    )),
    Animal("pig", "Pig", 0xFF000000L or 0xF4A6B8L, listOf(
        f("#E2829A", "M20 22L44 28L32 48Z"),
        f("#E2829A", "M80 22L56 28L68 48Z"),
        f("#F4A6B8", "M28 32H72L80 54L72 80H28L20 54Z"),
        f("#E2829A", "M36 56H64V74H36Z"),
        f("#7A2E45", "M42 61H47V69H42Z"),
        f("#7A2E45", "M53 61H58V69H53Z"),
        f("#2B2B33", "M32 44L40 42L38 50Z"),
        f("#2B2B33", "M68 44L60 42L62 50Z")
    )),
    Animal("tiger", "Tiger", 0xFF000000L or 0xF09A2CL, listOf(
        f("#C77716", "M22 20L42 36L20 52Z"),
        f("#C77716", "M78 20L58 36L80 52Z"),
        f("#F09A2C", "M22 22L40 36H60L78 22L86 46L80 68L62 86H38L20 68L14 46Z"),
        f("#FFF1D6", "M38 64L50 60L62 64L58 80H42Z"),
        f("#2B2B33", "M50 36V46L45 40Z"),
        f("#2B2B33", "M14 46L28 50L16 56Z"),
        f("#2B2B33", "M86 46L72 50L84 56Z"),
        f("#2B2B33", "M30 50L44 54L36 58Z"),
        f("#2B2B33", "M70 50L56 54L64 58Z"),
        f("#2B2B33", "M45 64H55L50 70Z")
    )),
    Animal("penguin", "Penguin", 0xFF000000L or 0x7FB2E0L, listOf(
        f("#2F3A4F", "M34 16H66L76 46L72 82L58 92H42L28 82L24 46Z"),
        f("#F4F4F4", "M40 46L50 40L60 46L60 80L50 88L40 80Z"),
        f("#F4F4F4", "M34 34L42 32L42 40Z"),
        f("#F4F4F4", "M66 34L58 32L58 40Z"),
        f("#2B2B33", "M37 36L40 35L40 38Z"),
        f("#2B2B33", "M63 36L60 35L60 38Z"),
        f("#F5A623", "M43 42H57L50 54Z")
    )),
    Animal("raccoon", "Raccoon", 0xFF000000L or 0x8C8F98L, listOf(
        f("#5E616A", "M20 18L40 32L18 48Z"),
        f("#5E616A", "M80 18L60 32L82 48Z"),
        f("#8C8F98", "M22 20L38 32H62L78 20L86 44L74 72L50 88L26 72L14 44Z"),
        f("#F0F0F2", "M42 56L50 52L58 56L54 76H46Z"),
        f("#2B2B33", "M16 44L44 46L42 60L24 58Z"),
        f("#2B2B33", "M84 44L56 46L58 60L76 58Z"),
        f("#FFFFFF", "M32 51L38 50L36 54Z"),
        f("#FFFFFF", "M68 51L62 50L64 54Z"),
        f("#2B2B33", "M45 68H55L50 74Z")
    )),
    Animal("horse", "Horse", 0xFF000000L or 0xB07A4FL, listOf(
        f("#6E4A2E", "M30 8L46 22L36 40L28 34Z"),
        f("#6E4A2E", "M70 8L54 22L64 40L72 34Z"),
        f("#B07A4F", "M34 14L44 26H56L66 14L72 38L64 86H36L28 38Z"),
        f("#6E4A2E", "M44 26H56V50H44Z"),
        f("#E6C7A4", "M38 66L50 62L62 66L58 86H42Z"),
        f("#2B2B33", "M32 42L42 40L38 48Z"),
        f("#2B2B33", "M68 42L58 40L62 48Z"),
        f("#2B2B33", "M42 76H47V80H42Z"),
        f("#2B2B33", "M53 76H58V80H53Z")
    ))
)

private val animalsById = ANIMALS.associateBy { it.id }

/** FNV-1a of the trimmed, lower-cased text, so the same email always gives the same animal. */
private fun animalHash(text: String): Long {
    var h = -3750763034362895579L
    for (ch in text.trim().lowercase()) {
        h = h xor ch.code.toLong()
        h *= 1099511628211L
    }
    return h
}

fun animalForSeed(seed: String): Animal =
    ANIMALS[Math.floorMod(animalHash(seed.ifBlank { "?" }), ANIMALS.size.toLong()).toInt()]

/** Reads the straight-line subset of SVG path text (M, L, H, V, Z). */
private fun parseAngular(d: String): Path {
    val path = Path()
    var cmd = 'M'
    var x = 0f
    var y = 0f
    val nums = ArrayList<Float>()
    val sb = StringBuilder()
    fun flushNumber() {
        if (sb.isNotEmpty()) { nums.add(sb.toString().toFloat()); sb.setLength(0) }
    }
    fun apply() {
        when (cmd) {
            'M' -> if (nums.size >= 2) { x = nums[0]; y = nums[1]; path.moveTo(x, y); cmd = 'L' }
            'L' -> if (nums.size >= 2) { x = nums[0]; y = nums[1]; path.lineTo(x, y) }
            'H' -> if (nums.isNotEmpty()) { x = nums[0]; path.lineTo(x, y) }
            'V' -> if (nums.isNotEmpty()) { y = nums[0]; path.lineTo(x, y) }
            'Z' -> path.close()
        }
        nums.clear()
    }
    for (ch in d) {
        when {
            ch.isLetter() -> { flushNumber(); apply(); cmd = ch }
            ch == ' ' || ch == ',' -> flushNumber()
            else -> sb.append(ch)
        }
    }
    flushNumber(); apply()
    return path
}

// A saved avatar id may carry a colour seed after "~", e.g. "fox~k3j9x". No seed = the natural colours.
private const val VARIANT_SEP = '~'

private class Variant(val hueShift: Float, val satMul: Float, val valDelta: Float, val discHue: Float)

private fun variantOf(seed: String): Variant {
    val h = animalHash(seed)
    fun bits(shift: Int, mask: Long): Float = ((h ushr shift) and mask).toFloat() / mask.toFloat()
    return Variant(
        hueShift = 40f + bits(0, 0xFF) * 280f,          // always a visible change, never a near-copy
        satMul = 0.85f + bits(8, 0x7F) * 0.35f,
        valDelta = (bits(16, 0x7F) - 0.5f) * 0.14f,
        discHue = bits(24, 0x1FF) * 360f
    )
}

/** Recolours one facet: dark ink and pure whites stay, greys get a tint, everything else shifts hue. */
private fun recolor(argb: Long, v: Variant): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(argb.toInt(), hsv)
    val (h, s, b) = Triple(hsv[0], hsv[1], hsv[2])
    if (b < 0.30f) return Color(argb)                    // eyes, nose, dark markings
    if (s < 0.08f && b > 0.92f) return Color(argb)       // white faces / muzzles
    val sat = if (s < 0.15f) 0.30f else s                // grey fur still takes a tint
    return Color.hsv(
        (h + v.hueShift) % 360f,
        (sat * v.satMul).coerceIn(0.12f, 0.95f),
        (b + v.valDelta).coerceIn(0.35f, 1f)
    )
}

/**
 * The animal's flat faceted face on a tinted disc. [gradient] = false is the plain style (one
 * soft tint, fixed size); true is the graded style (tint fades top to bottom, face auto-fitted).
 * [id] may be "fox" (natural colours) or "fox~seed" (a generated colour variation of the fox).
 */
@Composable
fun AnimalAvatar(id: String?, size: Dp, seed: String = "", gradient: Boolean = false) {
    val p = LocalPalette.current
    val baseId = id?.substringBefore(VARIANT_SEP)
    val variantSeed = id?.substringAfter(VARIANT_SEP, "")?.takeIf { it.isNotEmpty() }
    val animal = animalsById[baseId] ?: animalForSeed(seed.ifBlank { id.orEmpty() })
    val variant = remember(variantSeed) { variantSeed?.let(::variantOf) }
    val colors = remember(animal, variant) {
        animal.facets.map { if (variant == null) Color(it.color) else recolor(it.color, variant) }
    }
    val tint = if (variant == null) Color(animal.tint) else Color.hsv(variant.discHue, 0.55f, 0.85f)
    Canvas(Modifier.size(size).clip(CircleShape)) {
        val s = this.size.width / 100f
        withTransform({ scale(s, s, Offset.Zero) }) {
            if (gradient) {
                val top = tint.copy(alpha = 0.38f).compositeOver(p.cardHigh)
                val bottom = tint.copy(alpha = 0.10f).compositeOver(p.cardHigh)
                drawCircle(Brush.verticalGradient(listOf(top, bottom), startY = 0f, endY = 100f), radius = 50f, center = Offset(50f, 50f))
                val bb = animal.bounds
                val k = 70f / maxOf(bb.width, bb.height)
                withTransform({
                    translate(50f - bb.center.x * k, 50f - bb.center.y * k)
                    scale(k, k, Offset.Zero)
                }) { animal.facets.forEachIndexed { i, f -> drawPath(f.path, colors[i], style = Fill) } }
            } else {
                drawCircle(tint.copy(alpha = 0.18f).compositeOver(p.cardHigh), radius = 50f, center = Offset(50f, 50f))
                val k = 0.86f
                withTransform({
                    translate(50f - 50f * k, 54f - 54f * k)
                    scale(k, k, Offset.Zero)
                }) { animal.facets.forEachIndexed { i, f -> drawPath(f.path, colors[i], style = Fill) } }
            }
        }
    }
}

/**
 * The same animal / orb picture as [AnimalAvatar], drawn into a round bitmap for places that cannot show a
 * composable (a notification's large icon). [photo] is the account's stored value ("", "animal:..", "orb:..");
 * [seed] is the email (or name) that picks the animal when none was chosen. Sits on a fixed dark disc backdrop.
 */
internal fun renderAvatarBitmap(photo: String, seed: String, sizePx: Int): android.graphics.Bitmap {
    val orb = orbSeedOf(photo)
    val id = orb ?: animalIdOf(photo)
    val gradient = orb != null
    val baseId = id?.substringBefore(VARIANT_SEP)
    val variantSeed = id?.substringAfter(VARIANT_SEP, "")?.takeIf { it.isNotEmpty() }
    val animal = animalsById[baseId] ?: animalForSeed((if (orb != null) orb else seed).ifBlank { id.orEmpty() })
    val variant = variantSeed?.let(::variantOf)
    val colors = animal.facets.map { if (variant == null) Color(it.color) else recolor(it.color, variant) }
    val tint = if (variant == null) Color(animal.tint) else Color.hsv(variant.discHue, 0.55f, 0.85f)
    val backdrop = Color(0xFF2C2C31)

    val bmp = android.graphics.Bitmap.createBitmap(sizePx, sizePx, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    canvas.scale(sizePx / 100f, sizePx / 100f)
    if (gradient) {
        val top = tint.copy(alpha = 0.38f).compositeOver(backdrop)
        val bottom = tint.copy(alpha = 0.10f).compositeOver(backdrop)
        paint.shader = android.graphics.LinearGradient(
            0f, 0f, 0f, 100f, top.toArgb(), bottom.toArgb(), android.graphics.Shader.TileMode.CLAMP
        )
        canvas.drawCircle(50f, 50f, 50f, paint)
        paint.shader = null
        val bb = animal.bounds
        val k = 70f / maxOf(bb.width, bb.height)
        canvas.save()
        canvas.translate(50f - bb.center.x * k, 50f - bb.center.y * k)
        canvas.scale(k, k)
        animal.facets.forEachIndexed { i, f -> paint.color = colors[i].toArgb(); canvas.drawPath(f.path.asAndroidPath(), paint) }
        canvas.restore()
    } else {
        paint.color = tint.copy(alpha = 0.18f).compositeOver(backdrop).toArgb()
        canvas.drawCircle(50f, 50f, 50f, paint)
        val k = 0.86f
        canvas.save()
        canvas.translate(50f - 50f * k, 54f - 54f * k)
        canvas.scale(k, k)
        animal.facets.forEachIndexed { i, f -> paint.color = colors[i].toArgb(); canvas.drawPath(f.path.asAndroidPath(), paint) }
        canvas.restore()
    }
    return bmp
}

private fun newVariantSeed(): String = kotlin.random.Random.nextInt(1, Int.MAX_VALUE).toString(36)

/** An id for [animal] with a freshly generated colour variation, e.g. "fox~k3j9x". */
fun generatedAnimalId(animal: Animal): String = animal.id + VARIANT_SEP + newVariantSeed()

/** A fresh random picture for a new account: random animal, random style, natural or generated colours. */
fun randomAvatarValue(): String {
    val a = ANIMALS.random()
    val id = if (kotlin.random.Random.nextBoolean()) generatedAnimalId(a) else a.id
    return (if (kotlin.random.Random.nextBoolean()) ANIMAL_PREFIX else ORB_PREFIX) + id
}

/**
 * First thing shown when someone taps the picture of an account: a handful of random animals
 * to choose from, a shuffle button, or their own photo from the gallery.
 */
@Composable
fun AvatarPickerDialog(
    onAnimal: (String) -> Unit,
    onOrb: (String) -> Unit,
    onGallery: () -> Unit,
    onDismiss: () -> Unit,
    /** When set, a quiet "Remove photo" action is shown at the bottom (only passed if there is a photo). */
    onRemove: (() -> Unit)? = null
) {
    val p = LocalPalette.current
    val haptic = rememberHaptic()
    var round by remember { mutableIntStateOf(0) }
    // A new random draw every time the dialog opens (and on Shuffle): 8 plain, 4 graded.
    var generated by remember { mutableStateOf(false) }
    // Each option is (animal, id to save): natural colours, or a generated colour variation.
    val options = remember(round, generated) {
        ANIMALS.shuffled().map { it to (if (generated) generatedAnimalId(it) else it.id) }
    }
    val plain = options.take(8)
    val graded = options.drop(8).take(4)
    GlassDialogShell(onDismissRequest = onDismiss, width = 340.dp) {
        Column(Modifier.padding(14.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Choose a picture", color = p.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f).padding(start = 4.dp)
                )
                Text(
                    "Generate", color = p.accent, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .pressable(Role.Button) { haptic(Haptic.SELECT); generated = true; round++ }
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                )
                Text(
                    "Shuffle", color = p.accent, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .pressable(Role.Button) { haptic(Haptic.SELECT); generated = false; round++ }
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
            plain.chunked(4).forEach { rowItems ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowItems.forEach { (a, sid) ->
                        Column(
                            Modifier
                                .weight(1f)
                                .clip(AppCardShape)
                                .pressable(Role.Button) { haptic(Haptic.SELECT); onAnimal(sid) }
                                .padding(vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            AnimalAvatar(sid, 60.dp)
                            Spacer(Modifier.height(3.dp))
                            Text(a.name, color = p.sub, fontSize = 11.sp, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Gradient", color = p.faint, fontSize = 12.sp,
                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                graded.forEach { (_, sid) ->
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .pressable(Role.Button) { haptic(Haptic.SELECT); onOrb(sid) }
                    ) { AnimalAvatar(sid, 60.dp, gradient = true) }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "Choose from gallery", color = p.accent, fontSize = 16.sp, fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(AppPillShape)
                    .background(p.insetSurface)
                    .pressable(Role.Button) { haptic(Haptic.SELECT); onGallery() }
                    .padding(vertical = 13.dp)
            )
            if (onRemove != null) {
                Text(
                    "Remove photo", color = p.red.copy(alpha = 0.9f), fontSize = 14.sp,
                    fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .clip(AppPillShape)
                        .pressable(Role.Button) { haptic(Haptic.SELECT); onRemove() }
                        .padding(vertical = 10.dp)
                )
            }
        }
    }
}
