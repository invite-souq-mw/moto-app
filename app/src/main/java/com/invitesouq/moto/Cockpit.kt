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

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rf = RectF()

    private val hazeR = 198f; private val hazeG = 196f; private val hazeB = 186f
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
            intArrayOf(Color.argb(0, 206, 203, 192), Color.argb(140, 206, 203, 192), Color.argb(215, 206, 203, 192)),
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
                    path.quadraticTo(x + s * 0.2f * it.side, y - th * 0.6f, x + s * 0.12f * it.side, y - th)
                    c.drawPath(path, p)
                    val topX = x + s * 0.12f * it.side
                    val topY = y - th
                    p.strokeWidth = max(1f, s * 0.075f)
                    p.color = haze(54f, 70f, 44f, fog * 0.92f)
                    for (a in 0 until 9) {
                        val ang = (-Math.PI / 2 + (a - 4) * 0.30).toFloat()
                        path.reset()
                        path.moveTo(topX, topY)
                        path.quadraticTo(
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
                    if (z < 110f) {
                        val lx = x - s * 1.6f * it.side
                        val ly = y - th * 1.02f
                        p.shader = RadialGradient(lx, ly, max(1f, s * 1.1f),
                            intArrayOf(Color.argb((110 * (1 - fog)).toInt(), 255, 214, 150), Color.argb(0, 255, 214, 150)),
                            Shader.TileMode.CLAMP)
                        c.drawCircle(lx, ly, s * 1.1f, p)
                        p.shader = null
                    }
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

        p.color = Color.argb(215, 150, 162, 174)
        p.textSize = r * 0.24f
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
            intArrayOf(0xFF3A4249.toInt(), 0xFF0C0F12.toInt(), 0xFF262D34.toInt(),
                0xFF0A0D10.toInt(), 0xFF333B43.toInt()),
            floatArrayOf(0f, 0.28f, 0.55f, 0.8f, 1f), Shader.TileMode.CLAMP)
        c.drawRoundRect(rf, ry * 0.85f, ry * 0.85f, p)
        p.shader = null
        // الزجاج
        c.save()
        rf.set(-rx * 0.86f, -ry * 0.78f, rx * 0.86f, ry * 0.78f)
        c.clipRect(rf)
        p.shader = LinearGradient(0f, -ry, 0f, ry * 0.25f,
            intArrayOf(0xFF8FA0B0.toInt(), 0xFFCFCDC2.toInt()), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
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
        val barY = H * 0.742f
        val gripY = H * 0.752f
        val gripW = W * 0.235f
        val gripH = H * 0.043f

        c.save()
        c.translate(s.shakeX, s.shakeY)

        // ظل عام
        p.shader = LinearGradient(0f, H * 0.66f, 0f, H,
            intArrayOf(Color.argb(0, 4, 6, 9), Color.argb(140, 4, 6, 9), Color.argb(235, 2, 3, 5)),
            floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, H * 0.66f, W, H, p)
        p.shader = null

        // الخزان
        val tankTop = H * 0.782f
        path.reset()
        path.moveTo(W * 0.10f, H * 1.01f)
        path.quadraticTo(W * 0.15f, tankTop + H * 0.02f, W * 0.32f, tankTop)
        path.lineTo(W * 0.68f, tankTop)
        path.quadraticTo(W * 0.85f, tankTop + H * 0.02f, W * 0.90f, H * 1.01f)
        path.close()
        p.shader = LinearGradient(W * 0.2f, tankTop, W * 0.8f, H,
            intArrayOf(0xFF1E242A.toInt(), 0xFF12171C.toInt(), 0xFF0A0D11.toInt(), 0xFF05070A.toInt()),
            floatArrayOf(0f, 0.28f, 0.6f, 1f), Shader.TileMode.CLAMP)
        c.drawPath(path, p)
        c.save()
        c.clipPath(path)
        p.shader = LinearGradient(0f, tankTop, 0f, tankTop + H * 0.10f,
            intArrayOf(Color.argb(50, 176, 196, 214), Color.argb(0, 150, 168, 186)),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, tankTop, W, tankTop + H * 0.12f, p)
        p.shader = LinearGradient(W * 0.22f, tankTop, W * 0.62f, H,
            intArrayOf(Color.argb(26, 190, 210, 230), Color.argb(0, 190, 210, 230)),
            floatArrayOf(0f, 0.5f), Shader.TileMode.CLAMP)
        c.drawRect(0f, tankTop, W, H, p)
        p.shader = null
        c.restore()
        p.style = Paint.Style.STROKE
        p.color = Color.argb(76, 210, 225, 240)
        p.strokeWidth = max(1f, H * 0.0016f)
        c.drawLine(W * 0.32f, tankTop, W * 0.68f, tankTop, p)
        p.style = Paint.Style.FILL
        // غطا البنزين
        val capY = tankTop + H * 0.026f
        rf.set(W * 0.5f - W * 0.048f, capY - H * 0.0092f, W * 0.5f + W * 0.048f, capY + H * 0.0092f)
        p.shader = LinearGradient(W * 0.45f, capY - H * 0.01f, W * 0.55f, capY + H * 0.01f,
            intArrayOf(0xFF3C444C.toInt(), 0xFF141A1F.toInt(), 0xFF2A3138.toInt()),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        c.drawOval(rf, p)
        p.shader = null
        p.style = Paint.Style.STROKE
        p.color = Color.argb(56, 200, 215, 230)
        p.strokeWidth = 1.2f
        c.drawOval(rf, p)
        p.style = Paint.Style.FILL

        // كابلات
        p.style = Paint.Style.STROKE
        p.color = Color.argb(230, 10, 12, 15)
        p.strokeWidth = max(1.5f, H * 0.0026f)
        path.reset()
        path.moveTo(W * 0.24f, barY - H * 0.008f)
        path.quadraticTo(W * 0.30f, barY + H * 0.03f, W * 0.40f, tankTop + H * 0.012f)
        c.drawPath(path, p)
        path.reset()
        path.moveTo(W * 0.76f, barY - H * 0.008f)
        path.quadraticTo(W * 0.70f, barY + H * 0.03f, W * 0.60f, tankTop + H * 0.012f)
        c.drawPath(path, p)
        p.style = Paint.Style.FILL

        // المقود
        chromeTube(c, floatArrayOf(
            -W * 0.03f, barY + H * 0.010f,
            W * 0.22f, barY + H * 0.006f,
            W * 0.5f, barY - H * 0.003f,
            W * 0.78f, barY + H * 0.006f,
            W * 1.03f, barY + H * 0.010f
        ), max(3f, H * 0.0135f))

        // المقبضين
        drawGrip(c, W * 0.115f, gripY, gripW, gripH, 0.05f, 1)
        drawGrip(c, W * 0.885f, gripY, gripW, gripH, -0.05f, -1)

        // الدبرياج والفرامل
        val cl = min(1f, s.clutch)
        val br = min(1f, s.brake)
        chromeTube(c, floatArrayOf(
            W * 0.015f, gripY - gripH * 0.52f,
            W * 0.085f, gripY - gripH * (0.58f + cl * 0.26f),
            W * 0.175f, gripY - gripH * (0.66f + cl * 0.18f)
        ), max(2f, H * 0.0058f))
        chromeTube(c, floatArrayOf(
            W * 0.985f, gripY - gripH * 0.52f,
            W * 0.915f, gripY - gripH * (0.58f + br * 0.26f),
            W * 0.825f, gripY - gripH * (0.66f + br * 0.18f)
        ), max(2f, H * 0.0058f))

        // العدادات
        val r1 = W * 0.104f
        val r2 = W * 0.112f
        drawDial(c, W * 0.395f, H * 0.678f, r1,
            s.rpm / 10000f, 10, 2, arrayOf("٠", "٢", "٤", "٦", "٨", "١٠"), "لفة ×١٠٠٠", 0.90f)
        drawDial(c, W * 0.605f, H * 0.678f, r2,
            s.speedKmh / 140f, 14, 2, arrayOf("٠", "٢٠", "٤٠", "٦٠", "٨٠", "١٠٠", "١٢٠", "١٤٠"), "كم/س", 0f)

        // لمبات + نمرة الغيار
        val lx = W * 0.5f
        val ly = H * 0.634f
        p.color = if (s.gear == 0) Color.argb(242, 70, 240, 170) else Color.argb(242, 18, 34, 28)
        c.drawCircle(lx - W * 0.026f, ly, W * 0.0105f, p)
        p.color = if (s.engineOn) Color.argb(242, 40, 26, 18) else Color.argb(242, 255, 66, 44)
        c.drawCircle(lx + W * 0.026f, ly, W * 0.0105f, p)
        rf.set(lx - W * 0.026f, ly + H * 0.012f, lx + W * 0.026f, ly + H * 0.032f)
        p.color = 0xFF07110D.toInt()
        c.drawRoundRect(rf, H * 0.004f, H * 0.004f, p)
        p.style = Paint.Style.STROKE
        p.color = Color.argb(76, 120, 140, 150)
        p.strokeWidth = 1f
        c.drawRoundRect(rf, H * 0.004f, H * 0.004f, p)
        p.style = Paint.Style.FILL
        p.color = if (s.gear == 0) 0xFF5EF0B4.toInt() else 0xFFCFE9FF.toInt()
        p.textSize = H * 0.0145f
        p.textAlign = Paint.Align.CENTER
        val gl = if (s.gear == 0) "N" else Fmt.num(s.gear)
        c.drawText(gl, lx, ly + H * 0.0255f, p)

        // المرايات
        darkTube(c, floatArrayOf(
            W * 0.135f, barY - H * 0.004f,
            W * 0.105f, barY - H * 0.048f,
            W * 0.082f, barY - H * 0.086f
        ), max(2f, H * 0.0055f))
        darkTube(c, floatArrayOf(
            W * 0.865f, barY - H * 0.004f,
            W * 0.895f, barY - H * 0.048f,
            W * 0.918f, barY - H * 0.086f
        ), max(2f, H * 0.0055f))
        drawMirror(c, W * 0.075f, barY - H * 0.116f, W * 0.098f, H * 0.036f, 0.12f, s.travel)
        drawMirror(c, W * 0.925f, barY - H * 0.116f, W * 0.098f, H * 0.036f, -0.12f, s.travel)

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
        p.shader = RadialGradient(W * 0.5f, H * 0.42f, H * 0.16f,
            intArrayOf(Color.argb(0, 0, 0, 0), Color.argb(30, 0, 0, 0), Color.argb(133, 0, 0, 0)),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W, H, p)
        p.shader = null
    }

    fun drawWorld2D(c: Canvas, w: Int, h: Int, v: World.View, travel: Float) {
        drawSkyline(c, w, h, v)
        drawItems(c, w, h, v, travel)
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
