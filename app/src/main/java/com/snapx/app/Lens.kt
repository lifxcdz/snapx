package com.snapx.app

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceLandmark
import kotlin.math.atan2
import kotlin.math.hypot

// Tambah Lens baru: tambah entri enum dan cabang di drawLens.
enum class Lens(val title: String) { NONE("Polos"), GLASSES("Kacamata"), DOG("Anjing"), BUNNY("Kelinci") }

private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

private fun Canvas.oval(x: Float, y: Float, rx: Float, ry: Float, color: Int) {
    paint.style = Paint.Style.FILL
    paint.color = color
    drawOval(RectF(x - rx, y - ry, x + rx, y + ry), paint)
}

fun Canvas.drawLens(lens: Lens, faces: List<Face>) {
    if (lens == Lens.NONE) return
    for (face in faces) {
        val a = face.getLandmark(FaceLandmark.LEFT_EYE)?.position ?: continue
        val b = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position ?: continue
        val (l, r) = if (a.x < b.x) a to b else b to a
        val d = hypot(r.x - l.x, r.y - l.y)
        save()
        translate((l.x + r.x) / 2, (l.y + r.y) / 2)
        rotate(Math.toDegrees(atan2(r.y - l.y, r.x - l.x).toDouble()).toFloat())
        for (s in listOf(-1f, 1f)) when (lens) {
            Lens.GLASSES -> {
                oval(s * d * .5f, 0f, d * .42f, d * .34f, 0x6600AAFF)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = d * .07f
                paint.color = Color.BLACK
                drawOval(RectF(s * d * .5f - d * .42f, -d * .34f, s * d * .5f + d * .42f, d * .34f), paint)
                drawLine(0f, -d * .05f, s * d * .08f, -d * .05f, paint)
                drawLine(s * d * .92f, 0f, s * d * 1.3f, -d * .1f, paint)
            }
            Lens.DOG -> {
                oval(s * d * 1.15f, -d * 1.1f, d * .38f, d * .7f, 0xFF7A4A2A.toInt())
                oval(s * d * 1.15f, -d * 1.0f, d * .2f, d * .45f, 0xFFD9A07A.toInt())
            }
            Lens.BUNNY -> {
                oval(s * d * .55f, -d * 2.2f, d * .3f, d * .9f, Color.WHITE)
                oval(s * d * .55f, -d * 2.2f, d * .14f, d * .65f, 0xFFFF9EBB.toInt())
            }
            Lens.NONE -> Unit
        }
        if (lens == Lens.DOG) oval(0f, d * .65f, d * .3f, d * .2f, Color.BLACK)
        if (lens == Lens.BUNNY) oval(0f, d * .65f, d * .15f, d * .1f, 0xFFFF7AA2.toInt())
        restore()
    }
}
