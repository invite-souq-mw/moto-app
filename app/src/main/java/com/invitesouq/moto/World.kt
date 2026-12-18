package com.invitesouq.moto

import android.graphics.Bitmap
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * رندر الطريق بمنظور حقيقي: كل بكسل بيحسب إحداثياته على الأرض
 * ويسحب لون الأسفلت من صورة حقيقية للأسفلت (CC0).
 */
class World {

    private val tw = 256
    private val th = 256
    private val tex = IntArray(tw * th) { 0xFF6A6A6A.toInt() }

    var ready = false
        private set

    fun loadTexture(src: Bitmap) {
        val b = Bitmap.createScaledBitmap(src, tw, th, true)
        val px = IntArray(tw * th)
        b.getPixels(px, 0, tw, 0, 0, tw, th)
        // نخفف التشبع شوية ونغمّق
        for (i in px.indices) {
            val c = px[i]
            val r = (c shr 16 and 0xFF) * 0.86f
            val g = (c shr 8 and 0xFF) * 0.85f
            val bl = (c and 0xFF) * 0.82f
            tex[i] = (0xFF shl 24) or (r.toInt() shl 16) or (g.toInt() shl 8) or bl.toInt()
        }
        ready = true
        b.recycle()
    }

    private fun smoothstep(e0: Float, e1: Float, x: Float): Float {
        val t = min(1f, max(0f, (x - e0) / (e1 - e0)))
        return t * t * (3f - 2f * t)
    }

    data class View(
        val focal: Float,      // بالبكسل
        val horizon: Float,    // بالبكسل من فوق
        val camH: Float = 1.25f,
        val travel: Float = 0f,
        val posX: Float = 0f,
        val heading: Float = 0f,
        val curve: Float = 0f
    )

    /**
     * يرسم المشهد كامل (سما + طريق) في مصفوفة بكسلات.
     */
    fun render(dst: IntArray, w: Int, h: Int, v: View) {
        val f = v.focal
        val hz = v.horizon
        // السما: تدرّج
        for (y in 0 until h) {
            val t = min(1f, max(0f, (hz - y) / (h * 0.62f)))
            val tt = Math.pow(t.toDouble(), 0.78).toFloat()
            val r = lerp(0.845f, 0.255f, tt)
            val g = lerp(0.815f, 0.385f, tt)
            val b = lerp(0.745f, 0.555f, tt)
            val col = argb(r, g, b)
            val row = y * w
            if (y >= hz.toInt()) break
            for (x in 0 until w) dst[row + x] = col
        }

        val startY = max(0, hz.toInt())
        for (y in startY until h) {
            val dy = y - hz
            val z = if (dy <= 0.6f) 900f else f * v.camH / dy
            val row = y * w
            if (z > 420f) {
                val col = argb(0.815f, 0.795f, 0.735f)
                for (x in 0 until w) dst[row + x] = col
                continue
            }
            val xScale = z / f
            val mpp = z / f
            val fog = min(0.985f, 1f - exp((-z * 0.0072f).toDouble()).toFloat())
            val fR = 0.815f; val fG = 0.795f; val fB = 0.735f
            val wgt = max(0.010f, 1.1f * mpp)
            val zw = z + v.travel
            val zBase = v.posX + v.heading * z + 0.5f * v.curve * z * z
            val dash = ((zw / 9f) - Math.floor((zw / 9f).toDouble()).toFloat()) < 0.55f
            val ty = ((zw * 0.30f * th).toInt()) and (th - 1)
            val texRow = ty * tw
            for (x in 0 until w) {
                val lat = (x - w * 0.5f) * xScale + zBase
                val al = if (lat < 0) -lat else lat
                val tx = ((lat * 0.30f * tw).toInt()) and (tw - 1)
                val c = tex[texRow + tx]
                var r = (c shr 16 and 0xFF) / 255f
                var g = (c shr 8 and 0xFF) / 255f
                var b = (c and 0xFF) / 255f

                // مسارات الكاوتش
                val trk = smoothstep(1.45f, 0.95f, abs(al - 1.15f))
                val tf = 1f - trk * 0.16f
                r *= tf; g *= tf; b *= tf

                // الحواف
                if (al > 3.12f) {
                    if (al < 3.42f) {
                        r = 0.42f + r * 0.7f; g = 0.41f + g * 0.7f; b = 0.39f + b * 0.7f
                    } else {
                        val k = 0.35f + g * 0.9f
                        r = 0.62f * k; g = 0.56f * k; b = 0.46f * k
                    }
                }
                // خط النص + خطوط الحواف
                val centerLine = if (al < 0.07f + wgt && dash) 1f else 0f
                val edgeLine = if (al > 2.94f - wgt && al < 3.04f + wgt) 1f else 0f
                val mark = max(centerLine, edgeLine) * 0.82f
                if (mark > 0f) {
                    r = lerp(r, 0.84f, mark); g = lerp(g, 0.84f, mark); b = lerp(b, 0.80f, mark)
                }
                // لمعة قريبة من الأفق
                val sheen = Math.pow(max(0f, 1f - z / 90f).toDouble(), 4.0).toFloat() * 0.05f
                r = lerp(r, 0.72f, sheen); g = lerp(g, 0.70f, sheen); b = lerp(b, 0.64f, sheen)

                r = lerp(r, fR, fog); g = lerp(g, fG, fog); b = lerp(b, fB, fog)
                dst[row + x] = argb(r, g, b)
            }
        }
    }

    private fun abs(x: Float) = if (x < 0) -x else x
    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
    private fun argb(r: Float, g: Float, b: Float): Int {
        val rr = (min(1f, max(0f, r)) * 255f).toInt()
        val gg = (min(1f, max(0f, g)) * 255f).toInt()
        val bb = (min(1f, max(0f, b)) * 255f).toInt()
        return (0xFF shl 24) or (rr shl 16) or (gg shl 8) or bb
    }

    companion object {
        /** نفس إسقاط الكاميرا — للعناصر اللي على جنب الطريق */
        fun project(lateral: Float, z: Float, v: View, w: Int, h: Int): FloatArray? {
            if (z <= 0.3f) return null
            val lat = lateral - (v.posX + v.heading * z + 0.5f * v.curve * z * z)
            val x = w * 0.5f + v.focal * lat / z
            val y = v.horizon + v.focal * v.camH / z
            return floatArrayOf(x, y, v.focal / z)
        }
    }
}
