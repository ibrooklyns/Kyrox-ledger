package com.kyrox.ledger

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.io.FileOutputStream

/** Profile pictures are copied into the app's private storage, cropped square and shrunk. */
object PhotoStore {
    private const val SIZE = 320

    private fun decodeSquare(ctx: Context, uri: Uri, size: Int): Bitmap? = runCatching {
        val resolver = ctx.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

        var sample = 1
        while (bounds.outWidth / (sample * 2) >= size && bounds.outHeight / (sample * 2) >= size) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        var bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: return@runCatching null

        val orientation = resolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(
                ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
            )
        } ?: ExifInterface.ORIENTATION_NORMAL
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees != 0f) {
            val m = Matrix()
            m.postRotate(degrees)
            bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        }

        val side = minOf(bmp.width, bmp.height)
        val square = Bitmap.createBitmap(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side)
        Bitmap.createScaledBitmap(square, size, size, true)
    }.getOrNull()

    fun preview(ctx: Context, uri: Uri): ImageBitmap? = decodeSquare(ctx, uri, 160)?.asImageBitmap()

    /** Returns the saved file path, or null if the image couldn't be read. */
    fun save(ctx: Context, accountId: Long, uri: Uri, demo: Boolean = false): String? {
        val bmp = decodeSquare(ctx, uri, SIZE) ?: return null
        return runCatching {
            val dir = File(ctx.filesDir, if (demo) "photos/demo" else "photos").apply { mkdirs() }
            val file = File(dir, "p${accountId}_${System.currentTimeMillis()}.jpg")
            FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            file.absolutePath
        }.getOrNull()
    }

    /** Stores a picture taken from a backup file. Returns the new path, or null if it isn't a readable image. */
    fun restore(ctx: Context, accountId: Long, bytes: ByteArray, demo: Boolean = false): String? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        val dir = File(ctx.filesDir, if (demo) "photos/demo" else "photos").apply { mkdirs() }
        val file = File(dir, "p${accountId}_r${System.nanoTime()}.jpg")
        FileOutputStream(file).use { it.write(bytes) }
        file.absolutePath
    }.getOrNull()

    fun delete(path: String) {
        if (path.isNotEmpty()) runCatching { File(path).delete() }
    }

    fun clearDemo(ctx: Context) {
        runCatching { File(ctx.filesDir, "photos/demo").deleteRecursively() }
    }
}

object PhotoCache {
    private val cache = LruCache<String, ImageBitmap>(40)

    fun load(path: String): ImageBitmap? {
        if (path.isEmpty()) return null
        cache.get(path)?.let { return it }
        val bmp = runCatching { BitmapFactory.decodeFile(path)?.asImageBitmap() }.getOrNull() ?: return null
        cache.put(path, bmp)
        return bmp
    }
}
