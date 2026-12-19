package com.invitesouq.moto

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * كل حاجة بتترسم فوق الطريق: العمارات اللي على الجنب، والموتوسيكل من فوق
 * (المقود، المقابض، المرايات، العدادات)، والمؤثرات.
 */
class Cockpit(private val density: Float) {

    var cockpitBmp: android.graphics.Bitmap? = null
    var backdropBmp: android.graphics.Bitmap? = null
    var skyTop = 0xFF96A8BE.toInt()
    var bldBmps: List<android.graphics.Bitmap> = emptyList()
    private val bmtx = android.graphics.Matrix()
    private val bsrc = FloatArray(8)
    private val bdst = FloatArray(8)

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rf = RectF()
    private val filterPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    private val hazeR = 150f; private val hazeG = 146f; private val hazeB = 142f
    private fun haze(cr: Float, cg: Float, cb: Float, f: Float): Int {
        val t = min(1f, max(0f, f))
        return Color.rgb(
            (cr + (hazeR - cr) * t).toInt(),
            (cg + (hazeG - cg) * t).toInt(),
            (cb + (hazeB - cb) * t).toInt()
        )
    }

    private fun dp(v: Float) = v * density

    /* ================= العمارات البعيدة ================= */
    private fun drawSkyline(c: Canvas, w: Int, h: Int, v: World.View) {
        val horizon = v.horizon
        val off = (v.posX * 1.6f + v.heading * 260f) * v.focal / 260f
        val pitch = w * 0.36f
        var x = -pitch - (((off % pitch) + pitch) % pitch)
        var i = 0
        p.style = Paint.Style.FILL
        while (x < w * 1.2f) {
            val r = (Math.abs(Math.sin((i + 1337) * 12.9898) * 43758.5453) % 1.0).toFloat()
            val r2 = (Math.abs(Math.sin((i + 1337) * 78.233) * 12345.678) % 1.0).toFloat()
            val bw = w * (0.07f + r * 0.10f)
            val bh = h * (0.030f + r2 * 0.075f)
            val y = horizon - bh
            val hz = 0.70f + (i % 3) * 0.045f
            p.color = haze(104f + r * 26f, 106f + r * 22f, 108f + r * 18f, hz)
            c.drawRect(x, y, x + bw, y + bh, p)
            // شبابيك
            p.color = haze(78f, 82f, 86f, hz + 0.08f)
            val cols = max(2, (bw / (w * 0.020f)).toInt())
            val rows = max(2, (bh / (h * 0.016f)).toInt())
            for (cc in 0 until cols) for (rr in 0 until rows) {
                if ((cc * 7 + rr * 13 + i) % 4 == 0) continue
                val wx = x + 2 + cc * (bw - 4) / cols
                val wy = y + 3 + rr * (bh - 5) / rows
                c.drawRect(wx, wy, wx + (bw - 4) / cols * 0.52f, wy + (bh - 5) / rows * 0.5f, p)
            }
            // خزان مية على السطح
            if (r > 0.45f) {
                val tw2 = bw * 0.13f
                p.color = haze(92f, 96f, 100f, hz + 0.03f)
                c.drawRect(x + bw * (0.2f + r2 * 0.5f), y - tw2 * 0.9f, x + bw * (0.2f + r2 * 0.5f) + tw2, y, p)
            }
            // مأذنة
            if (r > 0.86f) {
                p.color = haze(96f, 98f, 100f, hz)
                c.drawRect(x + bw * 0.5f, y - h * 0.055f, x + bw * 0.5f + w * 0.007f, y, p)
                path.reset()
                path.moveTo(x + bw * 0.5f - w * 0.006f, y - h * 0.055f)
                path.lineTo(x + bw * 0.5f + w * 0.0035f, y - h * 0.072f)
                path.lineTo(x + bw * 0.5f + w * 0.013f, y - h * 0.055f)
                path.close()
                c.drawPath(path, p)
            }
            x += bw + w * 0.008f
            i++
        }
        // شريط ضباب عند الأفق
        p.shader = LinearGradient(0f, horizon - h * 0.09f, 0f, horizon + h * 0.02f,
            intArrayOf(Color.argb(0, 206, 203, 192), Color.argb(70, 206, 203, 192), Color.argb(120, 206, 203, 192)),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, horizon - h * 0.09f, w.toFloat(), horizon + h * 0.02f, p)
        p.shader = null
    }

    /* ================= عناصر جانب الطريق ================= */
    private class Item(val z: Float, val side: Int, val off: Float, val type: Int, val seed: Float, val hgt: Float)

    private val items: List<Item> by lazy {
        val list = ArrayList<Item>()
        for (i in 0 until 110) {
            val side = if (i % 2 == 0) -1 else 1
            val r = (Math.abs(Math.sin(i * 91.7) * 1000.0) % 1.0).toFloat()
            val type = if (r < 0.30f) 0 else if (r < 0.58f) 1 else if (r < 0.80f) 2 else 3
            list.add(
                Item(
                    i * 19f + (Math.abs(Math.sin(i * 7.3)) % 1.0).toFloat() * 12f,
                    side,
                    5.4f + (Math.abs(Math.cos(i * 3.1)) % 1.0).toFloat() * 5.5f,
                    type, r,
                    0.6f + (Math.abs(Math.sin(i * 17.7)) % 1.0).toFloat() * 1.2f
                )
            )
        }
        list.sortedByDescending { it.z }
    }

    private fun drawItems(c: Canvas, w: Int, h: Int, v: World.View, travel: Float) {
        val span = 110 * 19f
        for (it in items) {
            var z = it.z - (travel % span)
            if (z < 0) z += span
            if (z > 190f || z < 0.9f) continue
            val pr = World.project(it.side * it.off, z, v, w, h) ?: continue
            val x = pr[0]; val y = pr[1]; val s = pr[2]
            val fog = min(0.94f, 1f - exp((-z * 0.0115f).toDouble()).toFloat())
            when (it.type) {
                0 -> {
                    val bw = s * (2.0f + it.seed * 1.8f)
                    val bh = s * (3.0f + it.seed * 4.2f)
                    p.color = haze(120f + it.seed * 46f, 116f + it.seed * 40f, 108f + it.seed * 34f, fog)
                    c.drawRect(x - bw / 2, y - bh, x + bw / 2, y, p)
                    p.color = haze(58f, 60f, 62f, fog * 0.95f)
                    val cols = max(2, (bw / max(3f, s * 0.55f)).toInt())
                    val rows = max(2, (bh / max(3f, s * 0.75f)).toInt())
                    for (cc in 0 until cols) for (rr in 0 until rows) {
                        if ((cc * 5 + rr * 3) % 3 == 0) continue
                        val wx = x - bw / 2 + cc * bw / cols + bw / cols * 0.24f
                        val wy = y - bh + rr * bh / rows + bh / rows * 0.22f
                        c.drawRect(wx, wy, wx + bw / cols * 0.40f, wy + bh / rows * 0.38f, p)
                    }
                }
                1 -> {
                    val th = s * (3.4f + it.seed * 2.4f)
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = max(1f, s * 0.14f)
                    p.color = haze(62f, 56f, 44f, fog * 0.94f)
                    path.reset()
                    path.moveTo(x, y)
                    path.quadTo(x + s * 0.2f * it.side, y - th * 0.6f, x + s * 0.12f * it.side, y - th)
                    c.drawPath(path, p)
                    val topX = x + s * 0.12f * it.side
                    val topY = y - th
                    p.strokeWidth = max(1f, s * 0.075f)
                    p.color = haze(54f, 70f, 44f, fog * 0.92f)
                    for (a in 0 until 9) {
                        val ang = (-Math.PI / 2 + (a - 4) * 0.30).toFloat()
                        path.reset()
                        path.moveTo(topX, topY)
                        path.quadTo(
                            topX + cos(ang) * th * 0.24f, topY + sin(ang) * th * 0.22f,
                            topX + cos(ang) * th * 0.46f, topY + sin(ang) * th * 0.26f + th * 0.13f
                        )
                        c.drawPath(path, p)
                    }
                    p.style = Paint.Style.FILL
                }
                2 -> {
                    val th = s * 6.6f
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = max(1f, s * 0.09f)
                    p.color = haze(88f, 90f, 92f, fog * 0.92f)
                    path.reset()
                    path.moveTo(x, y)
                    path.lineTo(x - s * 0.28f * it.side, y - th)
                    path.lineTo(x - s * 1.6f * it.side, y - th * 1.02f)
                    c.drawPath(path, p)
                    p.style = Paint.Style.FILL
                }
                else -> {
                    val bw = s * (2.8f + it.seed * 2.6f)
                    val bh = s * (1.0f + it.seed * 0.55f)
                    p.color = haze(150f, 143f, 128f, fog)
                    c.drawRect(x - bw / 2, y - bh, x + bw / 2, y, p)
                    p.color = haze(126f, 119f, 106f, fog)
                    c.drawRect(x - bw / 2, y - bh, x + bw / 2, y - bh + max(1f, bh * 0.16f), p)
                }
            }
        }
    }

    /* ================= أدوات الرسم ================= */
    private fun chromeTube(c: Canvas, pts: FloatArray, width: Float) {
        var yTop = Float.MAX_VALUE; var yBot = -Float.MAX_VALUE
        var i = 0
        while (i < pts.size) {
            yTop = min(yTop, pts[i + 1]); yBot = max(yBot, pts[i + 1]); i += 2
        }
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        p.strokeWidth = width
        p.shader = LinearGradient(0f, yTop - width * 0.7f, 0f, yBot + width * 0.7f,
            intArrayOf(0xFF5C646C.toInt(), 0xFFAEB7C1.toInt(), 0xFFF4F8FC.toInt(), 0xFF8F99A4.toInt(),
                0xFF39414A.toInt(), 0xFF767F89.toInt(), 0xFF1B2026.toInt()),
            floatArrayOf(0f, 0.14f, 0.30f, 0.44f, 0.62f, 0.82f, 1f), Shader.TileMode.CLAMP)
        path.reset()
        path.moveTo(pts[0], pts[1])
        var k = 2
        while (k < pts.size) { path.lineTo(pts[k], pts[k + 1]); k += 2 }
        c.drawPath(path, p)
        p.shader = null
        p.style = Paint.Style.FILL
    }

    private fun darkTube(c: Canvas, pts: FloatArray, width: Float) {
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeJoin = Paint.Join.ROUND
        p.color = 0xFF0B0E11.toInt()
        p.strokeWidth = width
        path.reset()
        path.moveTo(pts[0], pts[1])
        var k = 2
        while (k < pts.size) { path.lineTo(pts[k], pts[k + 1]); k += 2 }
        c.drawPath(path, p)
        p.color = Color.argb(46, 190, 205, 220)
        p.strokeWidth = max(1f, width * 0.25f)
        c.drawPath(path, p)
        p.style = Paint.Style.FILL
    }

    private fun drawGrip(c: Canvas, cx: Float, cy: Float, w: Float, h: Float, rot: Float, side: Int) {
        c.save()
        c.translate(cx, cy)
        c.rotate(Math.toDegrees(rot.toDouble()).toFloat())
        rf.set(-w / 2, -h / 2, w / 2, h / 2)
        p.shader = LinearGradient(0f, -h / 2, 0f, h / 2,
            intArrayOf(0xFF07090B.toInt(), 0xFF22262A.toInt(), 0xFF3B4045.toInt(),
                0xFF2A2E32.toInt(), 0xFF14171A.toInt(), 0xFF05070A.toInt()),
            floatArrayOf(0f, 0.16f, 0.34f, 0.5f, 0.72f, 1f), Shader.TileMode.CLAMP)
        c.drawRoundRect(rf, h / 2.1f, h / 2.1f, p)
        p.shader = null
        c.save()
        c.clipRect(rf)
        p.color = Color.argb(128, 0, 0, 0)
        p.strokeWidth = max(1f, h * 0.055f)
        for (i in 1 until 11) {
            val gx = -w / 2 + w * i / 11f
            c.drawLine(gx, -h * 0.42f, gx - h * 0.14f, h * 0.42f, p)
        }
        p.color = Color.argb(30, 255, 255, 255)
        p.strokeWidth = max(1f, h * 0.07f)
        c.drawLine(-w * 0.42f, -h * 0.18f, w * 0.42f, -h * 0.26f, p)
        c.restore()
        p.color = 0xFF0A0C0F.toInt()
        rf.set(side * (w / 2 - h * 0.1f) - h * 0.28f, -h * 0.46f, side * (w / 2 - h * 0.1f) + h * 0.28f, h * 0.46f)
        c.drawOval(rf, p)
        c.restore()
    }

    private fun drawDial(c: Canvas, cx: Float, cy: Float, r: Float,
                         value: Float, ticks: Int, major: Int, labels: Array<String>,
                         label: String, redFrom: Float) {
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(cx - r, cy - r, cx + r, cy + r,
            intArrayOf(0xFFCFD6DE.toInt(), 0xFF4E565E.toInt(), 0xFFF0F5FA.toInt(),
                0xFF6A737C.toInt(), 0xFF2F353B.toInt(), 0xFFA9B2BB.toInt()),
            floatArrayOf(0f, 0.22f, 0.45f, 0.62f, 0.85f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r * 1.12f, p)
        p.shader = null
        p.color = 0xFF07090B.toInt()
        c.drawCircle(cx, cy, r * 1.03f, p)
        p.shader = RadialGradient(cx - r * 0.25f, cy - r * 0.35f, r * 0.05f,
            intArrayOf(0xFF232A31.toInt(), 0xFF0E1216.toInt(), 0xFF05070A.toInt()),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, p)
        p.shader = null

        val a0 = (Math.PI * 0.76).toFloat()
        val a1 = (Math.PI * 2.24).toFloat()
        p.style = Paint.Style.STROKE
        for (i in 0..ticks) {
            val a = a0 + (a1 - a0) * i / ticks
            val isMajor = i % major == 0
            val r1 = r * (if (isMajor) 0.76f else 0.85f)
            val r2 = r * 0.94f
            p.color = if (isMajor) Color.argb(242, 238, 244, 250) else Color.argb(190, 120, 130, 142)
            p.strokeWidth = if (isMajor) max(1.2f, r * 0.035f) else max(1f, r * 0.016f)
            c.drawLine(cx + cos(a) * r1, cy + sin(a) * r1, cx + cos(a) * r2, cy + sin(a) * r2, p)
            if (isMajor && labels.size > i / major) {
                val lr = r * 0.60f
                p.style = Paint.Style.FILL
                p.color = 0xFFC8D2DC.toInt()
                p.textSize = r * 0.30f
                p.textAlign = Paint.Align.CENTER
                val ty = cy + sin(a) * lr - (p.descent() + p.ascent()) / 2f
                c.drawText(labels[i / major], cx + cos(a) * lr, ty, p)
                p.style = Paint.Style.STROKE
            }
        }
        if (redFrom > 0f) {
            p.color = Color.argb(230, 214, 52, 34)
            p.strokeWidth = max(2f, r * 0.055f)
            rf.set(cx - r * 0.895f, cy - r * 0.895f, cx + r * 0.895f, cy + r * 0.895f)
            c.drawArc(rf, Math.toDegrees((a0 + (a1 - a0) * redFrom).toDouble()).toFloat(),
                Math.toDegrees(((a1 - a0) * (1f - redFrom)).toDouble()).toFloat(), false, p)
        }
        // الإبرة
        val av = a0 + (a1 - a0) * max(0f, min(1f, value))
        c.save()
        c.rotate(Math.toDegrees(av.toDouble()).toFloat(), cx, cy)
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(cx - r * 0.2f, cy, cx + r * 0.92f, cy,
            intArrayOf(0xFFFFB877.toInt(), 0xFFFF6A20.toInt(), 0xFFE03C06.toInt()),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        path.reset()
        path.moveTo(cx - r * 0.17f, cy - r * 0.032f)
        path.lineTo(cx + r * 0.92f, cy - r * 0.008f)
        path.lineTo(cx + r * 0.92f, cy + r * 0.008f)
        path.lineTo(cx - r * 0.17f, cy + r * 0.032f)
        path.close()
        c.drawPath(path, p)
        p.shader = null
        c.restore()
        p.shader = RadialGradient(cx - r * 0.03f, cy - r * 0.03f, r * 0.12f,
            intArrayOf(0xFFEEF3F8.toInt(), 0xFF7D868F.toInt(), 0xFF2A2F34.toInt()),
            floatArrayOf(0f, 0.7f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r * 0.095f, p)
        p.shader = null

        p.color = Color.argb(200, 150, 162, 174)
        p.textSize = r * 0.20f
        p.textAlign = Paint.Align.CENTER
        c.drawText(label, cx, cy + r * 0.52f - (p.descent() + p.ascent()) / 2f, p)
        // انعكاس الزجاج
        c.save()
        p.color = Color.argb(30, 255, 255, 255)
        c.clipRect(cx - r, cy - r, cx + r, cy + r)
        p.shader = LinearGradient(cx - r, cy - r, cx + r * 0.3f, cy + r * 0.5f,
            intArrayOf(Color.argb(52, 255, 255, 255), Color.argb(0, 255, 255, 255)),
            floatArrayOf(0f, 0.6f), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, p)
        p.shader = null
        c.restore()
    }

    private fun drawMirror(c: Canvas, cx: Float, cy: Float, rx: Float, ry: Float, tilt: Float, travel: Float) {
        c.save()
        c.translate(cx, cy)
        c.rotate(Math.toDegrees(tilt.toDouble()).toFloat())
        rf.set(-rx, -ry, rx, ry)
        p.shader = LinearGradient(-rx, -ry, rx, ry,
            intArrayOf(0xFF1A2026.toInt(), 0xFF06080A.toInt(), 0xFF14191E.toInt(),
                0xFF05070A.toInt(), 0xFF1E252B.toInt()),
            floatArrayOf(0f, 0.28f, 0.55f, 0.8f, 1f), Shader.TileMode.CLAMP)
        c.drawRoundRect(rf, ry * 0.85f, ry * 0.85f, p)
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeWidth = max(1f, ry * 0.10f)
        p.color = Color.argb(120, 210, 222, 234)
        c.drawRoundRect(rf, ry * 0.85f, ry * 0.85f, p)
        p.style = Paint.Style.FILL
        // الزجاج
        c.save()
        rf.set(-rx * 0.86f, -ry * 0.78f, rx * 0.86f, ry * 0.78f)
        c.clipRect(rf)
        p.shader = LinearGradient(0f, -ry, 0f, ry * 0.25f,
            intArrayOf(0xFFA9BACB.toInt(), 0xFFE0DCD0.toInt()), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(-rx, -ry, rx, ry, p)
        p.shader = null
        p.color = 0xFF3D3D3B.toInt()
        c.drawRect(-rx, ry * 0.10f, rx, ry, p)
        p.color = Color.argb(128, 225, 225, 218)
        val off = (travel * 1.4f) % (ry * 0.8f)
        for (i in 0 until 4) {
            val yy = ry * 0.18f + (i * ry * 0.8f - off)
            if (yy > ry * 0.14f && yy < ry * 0.92f) c.drawRect(-rx * 0.045f, yy, rx * 0.045f, yy + ry * 0.20f, p)
        }
        p.color = Color.argb(140, 60, 60, 62)
        c.drawRect(-rx * 0.55f, ry * 0.02f, -rx * 0.33f, ry * 0.14f, p)
        p.shader = LinearGradient(-rx, -ry, rx * 0.5f, ry,
            intArrayOf(Color.argb(76, 255, 255, 255), Color.argb(0, 255, 255, 255)),
            floatArrayOf(0f, 0.5f), Shader.TileMode.CLAMP)
        c.drawRect(-rx, -ry, rx, ry, p)
        p.shader = null
        c.restore()
        c.restore()
    }

    /* ================= الموتوسيكل من فوق ================= */
    fun drawCockpit(c: Canvas, w: Int, h: Int, s: RideState) {
        val W = w.toFloat(); val H = h.toFloat()
        c.save()
        c.translate(s.shakeX, s.shakeY)

        // ظل أسفل الشاشة
        p.shader = LinearGradient(0f, H * 0.80f, 0f, H,
            intArrayOf(Color.argb(0, 4, 6, 9), Color.argb(140, 3, 4, 6)),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, H * 0.80f, W, H, p)
        p.shader = null

        val bmp = cockpitBmp
        if (bmp != null) {
            val dstW = W * 1.22f
            val dstH = dstW * bmp.height / bmp.width.toFloat()
            val left = (W - dstW) / 2f
            val top = H * 1.02f - dstH
            rf.set(left, top, left + dstW, top + dstH)
            c.drawBitmap(bmp, null, rf, filterPaint)

        }
        c.restore()
    }

    fun drawEffects(c: Canvas, w: Int, h: Int, speedKmh: Float, timeMs: Long) {
        val W = w.toFloat(); val H = h.toFloat()
        if (speedKmh > 22f) {
            p.color = Color.argb((min(0.16f, (speedKmh - 22f) / 500f) * 255).toInt(), 235, 240, 245)
            p.strokeWidth = 1.1f
            val t = timeMs / 1000f
            for (i in 0 until 16) {
                val yy = H * 0.30f + ((i * 41 + t * 300f * (0.4f + (i % 5) * 0.18f)) % (H * 0.38f))
                val xx = (if (i % 2 == 0) -1 else 1) * (W * 0.5f - 4f) * (0.86f + ((i * 13) % 10) / 100f)
                c.drawLine(W / 2 + xx * 0.6f, yy, W / 2 + xx, yy - 10f - (i % 4) * 6f, p)
            }
        }
        p.shader = RadialGradient(W * 0.5f, H * 0.62f, H * 0.78f,
            intArrayOf(Color.argb(0, 0, 0, 0), Color.argb(10, 0, 0, 0), Color.argb(46, 0, 0, 0)),
            floatArrayOf(0f, 0.65f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W, H, p)
        p.shader = null
    }

    /** عمارة حقيقية على جنبين الطريق */
    private fun drawStreet(c: Canvas, w: Int, h: Int, v: World.View, travel: Float) {
        if (bldBmps.isEmpty()) return
        val seg = 11.0f
        val lat = 8.2f
        val baseH = 15.0f
        val span = seg * 30f
        for (k in 30 downTo 0) {
            val z0 = 5.0f + k * seg - (travel % span)
            val z1 = z0 + seg
            if (z1 < 3.6f) continue
            val zz0 = if (z0 < 3.6f) 3.6f else z0
            for (side in intArrayOf(-1, 1)) {
                val idx = ((k * 5 + (if (side < 0) 0 else 2)) % bldBmps.size)
                val bmp = bldBmps[idx]
                val p0 = World.project(side * lat, zz0, v, w, h) ?: continue
                val p1 = World.project(side * lat, z1, v, w, h) ?: continue
                val s0 = v.focal / zz0
                val s1 = v.focal / z1
                val hh = baseH * (0.85f + 0.45f * (((k * 37) % 11) / 11f))
                val nx = p0[0]; val ny = p0[1]
                val fx = p1[0]; val fy = p1[1]
                val nty = ny - hh * s0
                val fty = fy - hh * s1
                if (side < 0) {
                    bdst[0] = nx; bdst[1] = nty
                    bdst[2] = fx; bdst[3] = fty
                    bdst[4] = fx; bdst[5] = fy
                    bdst[6] = nx; bdst[7] = ny
                } else {
                    bdst[0] = fx; bdst[1] = fty
                    bdst[2] = nx; bdst[3] = nty
                    bdst[4] = nx; bdst[5] = ny
                    bdst[6] = fx; bdst[7] = fy
                }
                bsrc[0] = 0f; bsrc[1] = 0f
                bsrc[2] = bmp.width.toFloat(); bsrc[3] = 0f
                bsrc[4] = bmp.width.toFloat(); bsrc[5] = bmp.height.toFloat()
                bsrc[6] = 0f; bsrc[7] = bmp.height.toFloat()
                bmtx.reset()
                if (!bmtx.setPolyToPoly(bsrc, 0, bdst, 0, 4)) continue
                val a = if (zz0 < 45f) 1f else {
                    val t = min(1f, (zz0 - 45f) / 180f)
                    1f - t * 0.55f
                }
                filterPaint.alpha = (255f * a).toInt().coerceIn(0, 255)
                c.drawBitmap(bmp, bmtx, filterPaint)
                filterPaint.alpha = 255
            }
        }
    }

    private fun drawPoles(c: Canvas, w: Int, h: Int, v: World.View, travel: Float) {
        val span = 110 * 19f
        for (it in items) {
            if (it.type != 2) continue
            var z = it.z - (travel % span)
            if (z < 0) z += span
            if (z > 120f || z < 0.9f) continue
            val pr = World.project(it.side * it.off, z, v, w, h) ?: continue
            val x = pr[0]; val y = pr[1]; val s = pr[2]
            val fog = min(0.9f, 1f - exp((-z * 0.0115f).toDouble()).toFloat())
            p.style = Paint.Style.STROKE
            p.strokeWidth = max(1f, s * 0.09f)
            p.color = haze(88f, 90f, 92f, fog * 0.92f)
            path.reset()
            path.moveTo(x, y)
            path.lineTo(x - s * 0.28f * it.side, y - s * 6.6f)
            path.lineTo(x - s * 1.6f * it.side, y - s * 6.7f)
            c.drawPath(path, p)
            p.style = Paint.Style.FILL
        }
    }

    fun drawWorld2D(c: Canvas, w: Int, h: Int, v: World.View, travel: Float) {
        val bmp = backdropBmp
        val hz = v.horizon
        val skyHorizon = Color.rgb(150, 147, 145)
        c.save()
        c.clipRect(0f, 0f, w.toFloat(), hz + 2f)
        // سما: تدرّج من لون أعلى الصورة الحقيقية لحد لون الضباب عند المدينة
        p.shader = LinearGradient(0f, 0f, 0f, hz,
            intArrayOf(skyTop, skyHorizon, skyHorizon),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), hz + 2f, p)
        p.shader = null
        if (bmp != null) {
            val drawW = w * 1.55f
            val drawH = drawW * bmp.height / bmp.width.toFloat()
            var off = (v.posX * 26f + v.heading * 900f) % drawW
            if (off < 0) off += drawW
            var x = -off
            val baseY = hz + 2f
            val topY = baseY - drawH
            while (x < w) {
                rf.set(x, topY, x + drawW, baseY)
                c.drawBitmap(bmp, null, rf, filterPaint)
                x += drawW - 2f
            }
            // ندوب سما الصورة في التدرّج عشان مفيش خط فاصل
            p.shader = LinearGradient(0f, topY, 0f, topY + drawH * 0.85f,
                intArrayOf(skyHorizon, Color.argb(150, 150, 147, 145), Color.argb(0, 150, 147, 145)),
                floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, topY, w.toFloat(), topY + drawH * 0.85f, p)
            p.shader = null
        }
        c.restore()
        drawStreet(c, w, h, v, travel)
        drawPoles(c, w, h, v, travel)
        // يدوّب لقاء الطريق بالمدينة البعيدة
        val blendTop = hz - h * 0.035f
        val blendBot = hz + h * 0.085f
        p.shader = LinearGradient(0f, blendTop, 0f, blendBot,
            intArrayOf(Color.argb(0, 138, 124, 108), Color.argb(215, 138, 124, 108),
                Color.argb(120, 140, 126, 110), Color.argb(0, 143, 129, 112)),
            floatArrayOf(0f, 0.35f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, blendTop, w.toFloat(), blendBot, p)
        p.shader = null
    }

    class RideState {
        var clutch = 0f
        var throttle = 0f
        var brake = 0f
        var rpm = 0f
        var speedKmh = 0f
        var gear = 0
        var engineOn = false
        var travel = 0f
        var shakeX = 0f
        var shakeY = 0f
    }
}
