package com.kyrox.ledger

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader

/**
 * The account's profile picture as a round bitmap for a notification's large icon (the picture on the right).
 * A picked photo is cropped to a circle; an animal / orb avatar is drawn the same way the app draws it.
 */
internal fun notificationAvatar(context: Context, a: Account, sizePx: Int = 192): Bitmap {
    val seed = a.email.ifBlank { a.name }
    if (a.photo.isEmpty() || isGeneratedPhoto(a.photo)) return renderAvatarBitmap(a.photo, seed, sizePx)
    val src = runCatching { BitmapFactory.decodeFile(a.photo) }.getOrNull()
        ?: return renderAvatarBitmap("", seed, sizePx)
    val side = minOf(src.width, src.height)
    val square = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
    val scaled = Bitmap.createScaledBitmap(square, sizePx, sizePx, true)
    val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
    Canvas(out).drawCircle(sizePx / 2f, sizePx / 2f, sizePx / 2f, paint)
    return out
}
