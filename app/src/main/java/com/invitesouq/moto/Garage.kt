package com.invitesouq.moto

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** الورشة: شخّص العطل وصلّح بنفسك */
class Garage(private val density: Float) {

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rf = RectF()

    var onToast: ((String, Int, Int) -> Unit)? = null

    class Step(val text: String, val right: String, val wrong: List<String> = emptyList())
    class Job(val id: String, val title: String, val sub: String, val intro: String,
              val spotX: Float, val spotY: Float, val steps: List<Step>)

    private val jobs = listOf(
        Job("spark", "الموتور مش بيدور", "المارش بيلف والمكنة مش بتشتغل",
            "المارش بيلف كويس بس الموتور مش بيلقط، وفي رجّة. أول حاجة تتشيك عليها: البوجيه.",
            0.12f, 0.66f, listOf(
                Step("فك كابل البوجيه من فوق", "فك الكابل بالراحة", listOf("اسحب السلك نفسه", "مفتاح إنجليزي على الكابل")),
                Step("فك البوجيه بمفتاح البوجيه", "مفتاح البوجيه مقاس ١٦", listOf("مفتاح إنجليزي", "بنسة")),
                Step("بص على البوجيه: مليان كربون ومبلول", "ده سبب إن الشرارة مش بتيجي", listOf("اغسله بماية", "سيبه زي ما هو")),
                Step("نضّفه أو غيّره، ورجّع الخلوص ٠٫٧ مم", "البوجيه الجديد جاهز", listOf("اقفل الخلوص خالص", "اربطه بزاوية")),
                Step("ركّب البوجيه والكابل ودوّر", "الموتور لقط من أول مرة")
            )),
        Job("air", "بيقطع وبيتخنق", "الموتور بيسحب وحش وبيفصل",
            "العربية بتسحب وحش وبتقطع مع البنزين. الفلتر مسدود ومش بيعدّي هوا.",
            -0.20f, 0.50f, listOf(
                Step("فك غطا علبة الفلتر (مسمارين)", "الغطا اتفك", listOf("اكسر الغطا", "فك الكربراتير")),
                Step("اسحب الفلتر براحة", "شوف الفلتر مليان تراب", listOf("اغسله بماية وسيبه مبلول")),
                Step("نضّفه بالهوا أو غيّره بجديد", "الفلتر بقى نضيف", listOf("سيبه تراب", "حط زيت عليه")),
                Step("ركّب الغطا كويس ودوّر", "السحب رجع طبيعي")
            )),
        Job("chain", "السلسلة بتطقطق", "صوت طقطقة مع المشي",
            "صوت طقطقة بيروح وييجي مع السرعة. السلسلة مرتخية ومحتاجة ظبط وشحم.",
            -0.38f, 0.30f, listOf(
                Step("شوف رخاوة السلسلة (٢ لـ ٣ سم)", "مرتخية أكتر من اللازم", listOf("اسحبها بإيدك جامد")),
                Step("فك صامولة العجلة الخلفية", "الصامولة اتفكت", listOf("افك السلسلة بالسكين")),
                Step("اربط الشداد لحد الرخاوة الصح", "الرخاوة بقت ٢ سم", listOf("اشدها لآخرها")),
                Step("شحّم السلسلة وزوّد صامولة العجلة", "السلسلة اتشحمت والصامولة اتظبطت")
            )),
        Job("brake", "الفرامل ضعيفة", "الفرامل مش بتمسك",
            "الفرامل بتبقى ضعيفة والدراع بينزل لآخره. التيل خالص.",
            0.64f, 0.36f, listOf(
                Step("فك مسماري الكاليبر", "الكاليبر اتفك", listOf("افك خرطوم الزيت")),
                Step("اسحب التيل القديم", "التيل بقى حديد على حديد", listOf("سيبه شوية كمان")),
                Step("ركّب تيل جديد", "التيل الجديد راكب", listOf("اركب تيل مستعمل")),
                Step("ارجّع الكاليبر واضغط الفرامل لحد ما تتماسك", "الفرامل بقت ماسكة")
            )),
        Job("oil", "الزيت ناقص", "الموتور بيسخن وصوته عالي",
            "الموتور بيسخن بسرعة وصوته عالي. الزيت ناقص وقديم.",
            0.00f, 0.31f, listOf(
                Step("افتح غطا الزيت وشوف المقاس", "الزيت تحت العلامة", listOf("زوّد بماية")),
                Step("فك صامولة التصريف وفرّغ الزيت القديم", "الزيت نزل كله", listOf("فرّغ من فوق")),
                Step("اقفل الصامولة وحط زيت جديد ٠٫٨ لتر", "الزيت اتملى للمقاس", listOf("حط زيت زيادة")),
                Step("دوّر دقيقة وشوف المقاس تاني", "المقاس مظبوط والموتور هدي")
            ))
    )

    private var activeJob = -1
    private var step = 0
    private var fixed = HashSet<String>()
    private var w = 0
    private var h = 0
    private var opened = false
    private var t = 0f

    private val hotZones = ArrayList<Triple<RectF, Int, Int>>()   // rect, jobIndex, hotspot
    private val chipZones = ArrayList<RectF>()
    private val panelZones = ArrayList<Pair<RectF, Int>>()         // rect, action (0 = right, 1.. = wrong, -1 = back)
    private var panelOpen = false

    fun resize(width: Int, height: Int) { w = width; h = height }

    fun open(fixedSet: Set<String>) {
        fixed = HashSet(fixedSet)
        opened = true
        activeJob = -1
        step = 0
        panelOpen = false
        w = if (w == 0) 1080 else w
        h = if (h == 0) 1920 else h
    }

    private fun dp(v: Float) = v * density

    private fun geom(): FloatArray {
        val s = max(1f, min(w * 0.56f, h * 0.30f))
        val cy = if (panelOpen) h * 0.40f + s * 0.30f else h * 0.48f + s * 0.30f
        return floatArrayOf(s, w * 0.5f, cy)
    }

    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, align: Paint.Align = Paint.Align.RIGHT, bold: Boolean = false) {
        p.color = color
        p.textSize = size
        p.textAlign = align
        p.typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        c.drawText(s, x, y, p)
    }

    fun draw(c: Canvas, width: Int, height: Int, timeMs: Long) {
        if (width < 10 || height < 10) return
        w = width; h = height
        t = timeMs / 1000f
        val Wf = w.toFloat(); val Hf = h.toFloat()
        // حيطة الورشة
        p.shader = RadialGradient(Wf * 0.5f, Hf * 0.18f, max(1f, Hf * 0.10f),
            intArrayOf(0xFF4A4238.toInt(), 0xFF23262B.toInt(), 0xFF0C0E11.toInt()),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, Wf, Hf, p)
        p.shader = null

        // أرضية
        val floorY = Hf * 0.62f
        p.shader = LinearGradient(0f, floorY, 0f, Hf,
            intArrayOf(0xFF1A1D21.toInt(), 0xFF101317.toInt(), 0xFF07080A.toInt()),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, floorY, Wf, Hf, p)
        p.shader = null

        // لمبة
        val lx = Wf * 0.5f; val ly = Hf * 0.07f
        p.color = 0xFF2A2F35.toInt()
        c.drawRect(lx - 1f, 0f, lx + 1f, ly, p)
        p.shader = RadialGradient(lx, ly, max(1f, dp(4f)),
            intArrayOf(Color.argb(90, 255, 205, 140), Color.argb(0, 255, 190, 120)),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(lx, ly, Hf * 0.5f, p)
        p.shader = null
        p.color = 0xFFFFE6B8.toInt()
        c.drawCircle(lx, ly, dp(6f), p)

        val g = geom()
        drawBike(c, g[0], g[1], g[2])

        // نقاط التفاعل
        hotZones.clear()
        val spots = floatArrayOf(0.12f, 0.66f, -0.20f, 0.50f, -0.38f, 0.30f, 0.64f, 0.36f, 0.00f, 0.31f)
        for (i in jobs.indices) {
            val bx = g[1] + spots[i * 2] * g[0]
            val by = g[2] - spots[i * 2 + 1] * g[0]
            val r = max(dp(16f), g[0] * 0.10f)
            val done = fixed.contains(jobs[i].id)
            val pulse = 0.5f + 0.5f * sin(t * 3f + i)
            p.color = if (done) Color.argb(36, 56, 214, 160)
            else Color.argb((30 + pulse * 26).toInt(), 255, 122, 47)
            c.drawCircle(bx, by, r, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = dp(2f)
            p.color = if (done) Color.argb(217, 56, 214, 160) else Color.argb(230, 255, 140, 70)
            c.drawCircle(bx, by, r, p)
            p.color = if (done) Color.argb(46, 56, 214, 160) else Color.argb(46, 255, 140, 70)
            c.drawCircle(bx, by, r * (0.8f + pulse * 0.9f), p)
            p.style = Paint.Style.FILL
            text(c, if (done) "✓" else "+", bx, by + r * 0.34f, r * 0.95f,
                if (done) 0xFF9FF0D0.toInt() else 0xFFFFD0A8.toInt(), Paint.Align.CENTER, true)
            hotZones.add(Triple(RectF(bx - r * 1.6f, by - r * 1.6f, bx + r * 1.6f, by + r * 1.6f), i, 0))
        }

        // شريط الأعطال
        chipZones.clear()
        val chipW = (Wf - dp(28f) - dp(16f)) / 3f
        val chipH = dp(52f)
        var y = Hf - dp(20f) - chipH * 2 - dp(8f)
        for (i in jobs.indices) {
            val col = i % 3
            val row = i / 3
            val x = Wf - dp(14f) - (col + 1) * chipW - col * dp(8f)
            val yy = y + row * (chipH + dp(8f))
            rf.set(x, yy, x + chipW, yy + chipH)
            p.color = if (fixed.contains(jobs[i].id)) Color.argb(235, 9, 38, 29) else Color.argb(230, 14, 19, 25)
            c.drawRoundRect(rf, dp(14f), dp(14f), p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = dp(1f)
            p.color = if (fixed.contains(jobs[i].id)) 0xFF1D5A45.toInt() else 0xFF26303C.toInt()
            c.drawRoundRect(rf, dp(14f), dp(14f), p)
            p.style = Paint.Style.FILL
            val done = fixed.contains(jobs[i].id)
            text(c, (if (done) "✓ " else "") + jobs[i].title, x + chipW - dp(9f), yy + dp(22f), dp(11.5f),
                if (done) 0xFF38D6A0.toInt() else 0xFFE6EEF7.toInt(), Paint.Align.RIGHT, true)
            text(c, jobs[i].sub, x + chipW - dp(9f), yy + dp(39f), dp(9.5f), 0xFF8D99A8.toInt())
            chipZones.add(RectF(x, yy, x + chipW, yy + chipH))
        }
        text(c, "‹ رجوع", dp(16f), Hf * 0.055f, dp(14f), 0xFF8D99A8.toInt(), Paint.Align.LEFT)
        text(c, "الورشة", Wf - dp(16f), Hf * 0.055f, dp(20f), 0xFFEEF2F7.toInt(), Paint.Align.RIGHT, true)
        text(c, Fmt.num(fixed.size) + "/٥ اتصلّحوا", Wf - dp(16f), Hf * 0.055f + dp(20f), dp(12f), 0xFF8D99A8.toInt())

        if (panelOpen) drawPanel(c, Wf, Hf)
    }

    private fun drawBike(c: Canvas, s: Float, cx: Float, cy: Float) {
        fun X(v: Float) = cx + v * s
        fun Y(v: Float) = cy - v * s

        // ظل
        p.shader = RadialGradient(cx, cy + s * 0.02f, max(1f, s * 0.1f),
            intArrayOf(Color.argb(150, 0, 0, 0), Color.argb(0, 0, 0, 0)),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        rf.set(cx - s * 1.15f, cy - s * 0.18f, cx + s * 1.15f, cy + s * 0.22f)
        c.drawOval(rf, p)
        p.shader = null

        fun wheel(wx: Float, r: Float) {
            val wx0 = X(wx); val wy0 = Y(r)
            p.shader = RadialGradient(wx0, wy0 - r * s * 0.4f, r * s * 0.2f,
                intArrayOf(0xFF15171A.toInt(), 0xFF0B0C0E.toInt(), 0xFF1C1F23.toInt()),
                floatArrayOf(0f, 0.65f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(wx0, wy0, r * s, p)
            p.shader = null
            p.style = Paint.Style.STROKE
            p.strokeWidth = max(1f, s * 0.035f)
            p.shader = LinearGradient(wx0 - r * s, wy0 - r * s, wx0 + r * s, wy0 + r * s,
                intArrayOf(0xFF8B939C.toInt(), 0xFF3D4349.toInt(), 0xFF9AA3AD.toInt(), 0xFF2A2E33.toInt()),
                floatArrayOf(0f, 0.4f, 0.7f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(wx0, wy0, r * s * 0.74f, p)
            p.shader = null
            p.color = Color.argb(140, 150, 158, 168)
            p.strokeWidth = max(1f, s * 0.008f)
            for (i in 0 until 12) {
                val a = i / 12.0 * Math.PI * 2
                c.drawLine(
                    wx0 + cos(a).toFloat() * r * s * 0.12f, wy0 + sin(a).toFloat() * r * s * 0.12f,
                    wx0 + cos(a + 0.4).toFloat() * r * s * 0.72f, wy0 + sin(a + 0.4).toFloat() * r * s * 0.72f, p
                )
            }
            p.style = Paint.Style.FILL
            p.color = 0xFF4A5158.toInt()
            c.drawCircle(wx0, wy0, r * s * 0.14f, p)
        }

        wheel(-0.64f, 0.31f)
        wheel(0.64f, 0.31f)

        // المحرك
        p.shader = LinearGradient(X(-0.3f), Y(0.6f), X(0.3f), Y(0.2f),
            intArrayOf(0xFF20242A.toInt(), 0xFF12151A.toInt(), 0xFF282D34.toInt()),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        path.reset()
        path.moveTo(X(-0.24f), Y(0.30f)); path.lineTo(X(0.26f), Y(0.30f))
        path.lineTo(X(0.24f), Y(0.60f)); path.lineTo(X(-0.20f), Y(0.58f)); path.close()
        c.drawPath(path, p)
        p.shader = null
        p.color = Color.argb(46, 160, 170, 180)
        p.strokeWidth = max(1f, s * 0.01f)
        for (i in 0 until 7) {
            val yy = Y(0.36f + i * 0.032f)
            c.drawLine(X(-0.22f), yy, X(0.24f), yy, p)
        }
        p.color = 0xFF2B3138.toInt()
        c.drawCircle(X(0.02f), Y(0.62f), s * 0.075f, p)

        // الخزان
        path.reset()
        path.moveTo(X(-0.05f), Y(0.66f))
        path.quadTo(X(0.19f), Y(0.72f), X(0.44f), Y(0.64f))
        path.lineTo(X(0.40f), Y(0.80f))
        path.quadTo(X(0.18f), Y(0.86f), X(-0.02f), Y(0.84f))
        path.close()
        p.shader = LinearGradient(X(-0.05f), Y(0.84f), X(0.44f), Y(0.64f),
            intArrayOf(0xFF4A1518.toInt(), 0xFF8A2626.toInt(), 0xFFB03A30.toInt(), 0xFF3A1013.toInt()),
            floatArrayOf(0f, 0.45f, 0.6f, 1f), Shader.TileMode.CLAMP)
        c.drawPath(path, p)
        p.shader = null
        p.color = Color.argb(76, 255, 220, 210)
        p.strokeWidth = max(1.5f, s * 0.02f)
        c.drawLine(X(0.02f), Y(0.82f), X(0.34f), Y(0.79f), p)

        // الكرسي
        path.reset()
        path.moveTo(X(-0.42f), Y(0.78f)); path.lineTo(X(-0.02f), Y(0.82f))
        path.lineTo(X(-0.04f), Y(0.87f)); path.lineTo(X(-0.44f), Y(0.84f)); path.close()
        p.shader = LinearGradient(X(-0.44f), Y(0.84f), X(-0.02f), Y(0.78f),
            intArrayOf(0xFF0D0F11.toInt(), 0xFF22262B.toInt(), 0xFF08090B.toInt()),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        c.drawPath(path, p)
        p.shader = null

        // الرفرف الخلفي والكاتاوت
        path.reset()
        path.moveTo(X(-0.96f), Y(0.42f)); path.lineTo(X(-0.52f), Y(0.46f))
        path.lineTo(X(-0.54f), Y(0.56f)); path.lineTo(X(-0.94f), Y(0.52f)); path.close()
        p.color = 0xFF1B1F24.toInt()
        c.drawPath(path, p)
        p.color = Color.argb(217, 210, 40, 30)
        c.drawCircle(X(-0.96f), Y(0.52f), s * 0.035f, p)

        // الشكمان
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = max(3f, s * 0.075f)
        p.shader = LinearGradient(X(-0.05f), Y(0.33f) - s * 0.06f, X(-0.95f), Y(0.26f) + s * 0.06f,
            intArrayOf(0xFF4A5057.toInt(), 0xFFC9D2DA.toInt(), 0xFF6D757D.toInt(), 0xFF2B3036.toInt()),
            floatArrayOf(0f, 0.35f, 0.6f, 1f), Shader.TileMode.CLAMP)
        path.reset()
        path.moveTo(X(-0.05f), Y(0.33f))
        path.quadTo(X(-0.35f), Y(0.24f), X(-0.95f), Y(0.26f))
        c.drawPath(path, p)
        p.shader = null
        p.style = Paint.Style.FILL

        // السلسلة
        p.color = Color.argb(190, 120, 128, 136)
        p.strokeWidth = max(1.2f, s * 0.012f)
        c.drawLine(X(-0.12f), Y(0.34f) - s * 0.03f, X(-0.64f), Y(0.31f) - s * 0.03f, p)
        c.drawLine(X(-0.12f), Y(0.34f) + s * 0.03f, X(-0.64f), Y(0.31f) + s * 0.03f, p)

        // الشوكة
        p.strokeWidth = max(3f, s * 0.055f)
        p.shader = LinearGradient(X(0.50f) - s * 0.03f, 0f, X(0.50f) + s * 0.03f, 0f,
            intArrayOf(0xFF7D858E.toInt(), 0xFFDFE6EE.toInt(), 0xFF3C434A.toInt()),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        c.drawLine(X(0.50f), Y(0.72f), X(0.63f), Y(0.33f), p)
        p.shader = null
        // رفرف أمامي
        p.color = 0xFF3A4148.toInt()
        p.strokeWidth = max(3f, s * 0.05f)
        path.reset()
        path.moveTo(X(0.40f), Y(0.55f))
        path.quadTo(X(0.65f), Y(0.62f), X(0.90f), Y(0.50f))
        c.drawPath(path, p)

        // الكشاف
        p.shader = RadialGradient(X(0.56f) - s * 0.02f, Y(0.70f) - s * 0.02f, max(1f, s * 0.095f),
            intArrayOf(0xFFEEF3F8.toInt(), 0xFF9AA3AC.toInt(), 0xFF3C434A.toInt()),
            floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(X(0.56f), Y(0.70f), s * 0.095f, p)
        p.shader = null

        // المقود والمراية
        p.color = 0xFF6C747C.toInt()
        p.strokeWidth = max(2f, s * 0.02f)
        c.drawLine(X(0.46f), Y(0.80f), X(0.30f), Y(0.94f), p)
        c.drawLine(X(0.30f), Y(0.94f), X(0.22f), Y(0.92f), p)
        p.color = 0xFF4B525A.toInt()
        p.strokeWidth = max(1.5f, s * 0.014f)
        c.drawLine(X(0.30f), Y(0.94f), X(0.22f), Y(1.05f), p)
        p.color = 0xFF2B3138.toInt()
        rf.set(X(0.22f) - s * 0.055f, Y(1.05f) - s * 0.035f, X(0.22f) + s * 0.055f, Y(1.05f) + s * 0.035f)
        c.drawOval(rf, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1f
        p.color = Color.argb(100, 200, 210, 220)
        c.drawOval(rf, p)
        p.style = Paint.Style.FILL
    }

    private fun drawPanel(c: Canvas, Wf: Float, Hf: Float) {
        val job = jobs[activeJob]
        val done = fixed.contains(job.id)
        // خلفية
        p.shader = LinearGradient(0f, Hf * 0.28f, 0f, Hf,
            intArrayOf(Color.argb(0, 4, 6, 9), Color.argb(235, 4, 6, 9), Color.argb(250, 4, 6, 9)),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, Hf * 0.28f, Wf, Hf, p)
        p.shader = null

        panelZones.clear()
        val x0 = Wf - dp(16f)
        var y = Hf * 0.40f
        text(c, job.title + (if (done) " ✓" else ""), x0, y, dp(18f), 0xFFEEF2F7.toInt(), Paint.Align.RIGHT, true)
        y += dp(20f)
        val intro = if (done) "العطل اتحل. المكنة بقت تمام." else if (step == 0) job.intro else "كمّل الخطوات بالترتيب."
        y = wrap(c, intro, x0, y, Wf - dp(32f), dp(12.5f), 0xFF8D99A8.toInt())
        y += dp(10f)
        for ((i, st) in job.steps.withIndex()) {
            val ok = done || i < step
            val cur = !done && i == step
            p.color = if (ok) 0xFF123027.toInt() else if (cur) 0xFFFF7A2F.toInt() else 0xFF0B0F14.toInt()
            c.drawCircle(x0 - dp(9f), y - dp(4f), dp(9f), p)
            text(c, if (ok) "✓" else Fmt.num(i + 1), x0 - dp(9f), y, dp(10f),
                if (ok) 0xFF38D6A0.toInt() else if (cur) 0xFF1A0D04.toInt() else 0xFF8D99A8.toInt(), Paint.Align.CENTER, true)
            val col = if (ok) 0xFF38D6A0.toInt() else if (cur) 0xFFE9F1F9.toInt() else 0xFF8D99A8.toInt()
            y = wrap(c, st.text, x0 - dp(24f), y, Wf - dp(32f) - dp(24f), dp(12.5f), col)
            y += dp(6f)
        }
        y += dp(6f)

        if (done) {
            panelZones.add(Pair(RectF(dp(16f), y, Wf - dp(16f), y + dp(48f)), -1))
            button(c, "تمام، شكرًا", dp(16f), y, Wf - dp(32f), dp(48f), true)
            return
        }
        val cur = job.steps[step]
        val isLast = step == job.steps.size - 1
        button(c, cur.right, dp(16f), y, Wf - dp(32f), dp(46f), true)
        panelZones.add(Pair(RectF(dp(16f), y, Wf - dp(16f), y + dp(46f)), 0))
        y += dp(54f)
        if (!isLast && cur.wrong.isNotEmpty()) {
            val bw = (Wf - dp(32f) - dp(8f)) / 2f
            for ((i, wr) in cur.wrong.withIndex()) {
                val bx = if (i == 0) dp(16f) + bw + dp(8f) else dp(16f)
                button(c, wr, bx, y, bw, dp(44f), false)
                panelZones.add(Pair(RectF(bx, y, bx + bw, y + dp(44f)), i + 1))
            }
            y += dp(52f)
        }
        button(c, "رجوع للأعطال", dp(16f), y, Wf - dp(32f), dp(42f), false)
        panelZones.add(Pair(RectF(dp(16f), y, Wf - dp(16f), y + dp(42f)), -1))
    }

    private fun button(c: Canvas, label: String, x: Float, y: Float, w: Float, h: Float, primary: Boolean) {
        rf.set(x, y, x + w, y + h)
        p.color = if (primary) 0xFFFF7A2F.toInt() else 0xFF1D2530.toInt()
        c.drawRoundRect(rf, dp(14f), dp(14f), p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = dp(1f)
        p.color = if (primary) 0xFFFF9557.toInt() else 0xFF2B3542.toInt()
        c.drawRoundRect(rf, dp(14f), dp(14f), p)
        p.style = Paint.Style.FILL
        text(c, label, x + w / 2f, y + h / 2f + dp(5f), dp(14f),
            if (primary) 0xFF1A0D04.toInt() else 0xFFEEF2F7.toInt(), Paint.Align.CENTER, true)
    }

    private fun wrap(c: Canvas, s: String, xRight: Float, yStart: Float, maxW: Float, size: Float, color: Int): Float {
        p.color = color
        p.textSize = size
        p.textAlign = Paint.Align.RIGHT
        var line = ""
        var y = yStart
        for (word in s.split(" ")) {
            val test = if (line.isEmpty()) word else "$line $word"
            if (p.measureText(test) > maxW && line.isNotEmpty()) {
                c.drawText(line, xRight, y, p); y += size * 1.35f; line = word
            } else line = test
        }
        if (line.isNotEmpty()) { c.drawText(line, xRight, y, p); y += size * 1.35f }
        return y
    }

    /** يرجع true لو اللمسة اتعاملت هنا */
    fun onTouch(x: Float, y: Float, width: Int, height: Int): Boolean {
        if (!opened) return false
        if (panelOpen) {
            for ((rect, act) in panelZones) {
                if (rect.contains(x, y)) {
                    if (act == -1) { panelOpen = false; activeJob = -1; return true }
                    if (act > 0) {
                        onToast?.invoke("مش الأداة الصح — جرّب حاجة تانية", 1, 1800)
                        return true
                    }
                    // صح
                    val job = jobs[activeJob]
                    if (step >= job.steps.size - 1) {
                        fixed.add(job.id)
                        onToast?.invoke("العطل اتحل ✓", 2, 2400)
                        panelOpen = true
                        step = job.steps.size
                    } else step++
                    return true
                }
            }
            return true
        }
        for ((r, i, _) in hotZones) {
            if (r.contains(x, y)) { activeJob = i; step = 0; panelOpen = true; return true }
        }
        for ((i, r) in chipZones.withIndex()) {
            if (r.contains(x, y)) { activeJob = i; step = 0; panelOpen = true; return true }
        }
        // رجوع
        if (x > width * 0.70f && y < height * 0.09f) return false
        return true
    }

    fun openJobById(id: String) {
        val i = jobs.indexOfFirst { it.id == id }
        if (i >= 0) { activeJob = i; step = 0; panelOpen = true }
    }

    fun fixedJobs(): Set<String> = fixed
}
