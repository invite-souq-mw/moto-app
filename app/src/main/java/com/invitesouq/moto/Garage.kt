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
    private val filterPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    var onToast: ((String, Int, Int) -> Unit)? = null
    var garageBmp: android.graphics.Bitmap? = null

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

    private var listScroll = 0f
    private val rowZones = ArrayList<Pair<RectF, Int>>()
    private var photoH = 0f

    fun draw(c: Canvas, width: Int, height: Int, timeMs: Long) {
        if (width < 10 || height < 10) return
        w = width; h = height
        t = timeMs / 1000f
        val Wf = w.toFloat(); val Hf = h.toFloat()
        photoH = Hf * 0.50f

        p.color = 0xFF0A0C10.toInt()
        c.drawRect(0f, 0f, Wf, Hf, p)

        val bmp = garageBmp
        if (bmp != null) {
            val scale = max(Wf / bmp.width, photoH / bmp.height)
            val dw = bmp.width * scale; val dh = bmp.height * scale
            val dx = (Wf - dw) / 2f
            val dy = photoH - dh
            rf.set(dx, dy, dx + dw, dy + dh)
            c.save()
            c.clipRect(0f, 0f, Wf, photoH)
            c.drawBitmap(bmp, null, rf, filterPaint)
            c.restore()
        } else {
            p.color = 0xFF23262B.toInt()
            c.drawRect(0f, 0f, Wf, photoH, p)
        }

        p.shader = LinearGradient(0f, photoH * 0.55f, 0f, photoH,
            intArrayOf(Color.argb(0, 6, 8, 11), Color.argb(200, 6, 8, 11), 0xFF0A0C10.toInt()),
            floatArrayOf(0f, 0.75f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, photoH * 0.55f, Wf, photoH, p)
        p.shader = null

        p.color = Color.argb(120, 6, 8, 11)
        c.drawRect(0f, 0f, Wf, dp(46f), p)
        text(c, "الورشة", Wf - dp(16f), dp(30f), dp(19f), 0xFFF2F6FA.toInt(), Paint.Align.RIGHT, true)
        text(c, Fmt.num(fixed.size) + "/٥ اتصلّحوا", Wf * 0.5f, dp(30f), dp(13f), 0xFFAEB9C6.toInt(), Paint.Align.CENTER)

        rowZones.clear()
        val top = photoH + dp(8f)
        val bottom = Hf - dp(56f)
        val rowH = dp(60f)
        val gap = dp(7f)
        val total = jobs.size * rowH + (jobs.size - 1) * gap
        val maxScroll = max(0f, total - (bottom - top))
        if (listScroll > maxScroll) listScroll = maxScroll
        if (listScroll < 0f) listScroll = 0f
        c.save()
        c.clipRect(0f, top, Wf, bottom)
        for (i in jobs.indices) {
            val yy = top + i * (rowH + gap) - listScroll
            if (yy > bottom || yy + rowH < top) continue
            val done = fixed.contains(jobs[i].id)
            rf.set(dp(14f), yy, Wf - dp(14f), yy + rowH)
            p.color = if (done) 0xFF0D2A22.toInt() else 0xFF141A22.toInt()
            c.drawRoundRect(rf, dp(13f), dp(13f), p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = dp(1f)
            p.color = if (done) 0xFF1E5C47.toInt() else 0xFF232D3A.toInt()
            c.drawRoundRect(rf, dp(13f), dp(13f), p)
            p.style = Paint.Style.FILL
            text(c, (if (done) "✓ " else "") + jobs[i].title, Wf - dp(26f), yy + dp(25f), dp(14.5f),
                if (done) 0xFF56DCA8.toInt() else 0xFFEDF3FA.toInt(), Paint.Align.RIGHT, true)
            text(c, jobs[i].sub, Wf - dp(26f), yy + dp(45f), dp(11f), 0xFF93A0B0.toInt(), Paint.Align.RIGHT)
            text(c, if (done) "خلص" else "ابدأ", dp(26f), yy + dp(36f), dp(13f),
                if (done) 0xFF2E7F63.toInt() else 0xFFFF8B45.toInt(), Paint.Align.LEFT, true)
            rowZones.add(Pair(RectF(dp(14f), yy, Wf - dp(14f), yy + rowH), i))
        }
        c.restore()

        // زر رجوع
        rf.set(dp(12f), Hf - dp(46f), dp(12f) + dp(96f), Hf - dp(12f))
        p.color = Color.argb(210, 18, 23, 30)
        c.drawRoundRect(rf, dp(12f), dp(12f), p)
        text(c, "‹ رجوع", rf.centerX(), rf.centerY() + dp(5f), dp(13f), 0xFFDCE5EF.toInt(), Paint.Align.CENTER, true)

        if (panelOpen) drawPanel(c, Wf, Hf)
    }

    private fun drawPanel(c: Canvas, Wf: Float, Hf: Float) {
        val job = jobs[activeJob]
        val done = fixed.contains(job.id)
        p.color = 0xFF07090C.toInt()
        c.drawRect(0f, 0f, Wf, Hf, p)

        panelZones.clear()
        rf.set(dp(12f), dp(12f), dp(12f) + dp(40f), dp(52f))
        p.color = 0xFF161C24.toInt()
        c.drawRoundRect(rf, dp(10f), dp(10f), p)
        text(c, "✕", rf.centerX(), rf.centerY() + dp(6f), dp(16f), 0xFFB9C4D0.toInt(), Paint.Align.CENTER, true)

        val x0 = Wf - dp(18f)
        var y = dp(38f)
        text(c, job.title + (if (done) " ✓" else ""), x0, y, dp(19f), 0xFFF2F6FA.toInt(), Paint.Align.RIGHT, true)
        y += dp(24f)
        val intro = if (done) "العطل اتحل. المكنة بقت تمام." else if (step == 0) job.intro else "كمّل الخطوات بالترتيب."
        y = wrap(c, intro, x0, y, Wf - dp(36f), dp(12.5f), 0xFF9AA6B4.toInt())
        y += dp(8f)

        val stepsTop = y
        val stepsBottom = Hf - dp(186f)
        c.save()
        c.clipRect(0f, stepsTop - dp(14f), Wf, stepsBottom)
        for ((i, st) in job.steps.withIndex()) {
            val ok = done || i < step
            val cur = !done && i == step
            p.color = if (ok) 0xFF123027.toInt() else if (cur) 0xFFFF7A2F.toInt() else 0xFF151B23.toInt()
            c.drawCircle(x0 - dp(8f), y - dp(4f), dp(9f), p)
            text(c, if (ok) "✓" else Fmt.num(i + 1), x0 - dp(8f), y, dp(10f),
                if (ok) 0xFF56DCA8.toInt() else if (cur) 0xFF1A0D04.toInt() else 0xFF8D99A8.toInt(), Paint.Align.CENTER, true)
            val col = if (ok) 0xFF56DCA8.toInt() else if (cur) 0xFFE9F1F9.toInt() else 0xFF8D99A8.toInt()
            y = wrap(c, st.text, x0 - dp(24f), y, Wf - dp(36f) - dp(24f), dp(12.5f), col)
            y += dp(7f)
        }
        c.restore()

        val backY = Hf - dp(16f) - dp(40f)
        if (done) {
            button(c, "تمام، شكرًا", dp(16f), backY - dp(56f), Wf - dp(32f), dp(48f), true)
            panelZones.add(Pair(RectF(dp(16f), backY - dp(56f), Wf - dp(16f), backY - dp(8f)), -1))
            return
        }
        val cur = job.steps[step]
        val isLast = step == job.steps.size - 1
        val primY = if (!isLast && cur.wrong.isNotEmpty()) backY - dp(104f) else backY - dp(56f)
        button(c, cur.right, dp(16f), primY, Wf - dp(32f), dp(48f), true)
        panelZones.add(Pair(RectF(dp(16f), primY, Wf - dp(16f), primY + dp(48f)), 0))
        if (!isLast && cur.wrong.isNotEmpty()) {
            val bw = (Wf - dp(32f) - dp(8f)) / 2f
            val wy = primY + dp(56f)
            for ((i, wr) in cur.wrong.withIndex()) {
                val bx = if (i == 0) dp(16f) + bw + dp(8f) else dp(16f)
                button(c, wr, bx, wy, bw, dp(44f), false)
                panelZones.add(Pair(RectF(bx, wy, bx + bw, wy + dp(44f)), i + 1))
            }
        }
        button(c, "رجوع للأعطال", dp(16f), backY, Wf - dp(32f), dp(40f), false)
        panelZones.add(Pair(RectF(dp(16f), backY, Wf - dp(16f), backY + dp(40f)), -1))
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
        w = width; h = height
        if (panelOpen) {
            for ((rect, act) in panelZones) {
                if (rect.contains(x, y)) {
                    if (act == -1) { panelOpen = false; activeJob = -1; return true }
                    if (act > 0) {
                        onToast?.invoke("مش الأداة الصح — جرّب حاجة تانية", 1, 1800)
                        return true
                    }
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
            if (x < dp(64f) && y < dp(64f)) { panelOpen = false; activeJob = -1; return true }
            return true
        }
        for ((r, i) in rowZones) {
            if (r.contains(x, y)) { activeJob = i; step = 0; panelOpen = true; return true }
        }
        if (y > h - dp(56f) && x < dp(120f)) return false
        return true
    }

    /** تمرير قائمة الأعطال */
    fun onScroll(dy: Float) {
        if (!opened || panelOpen) return
        listScroll -= dy
        val rowH = dp(60f); val gap = dp(7f)
        val total = jobs.size * rowH + (jobs.size - 1) * gap
        val avail = (h - dp(56f)) - (photoH + dp(8f))
        val maxScroll = max(0f, total - avail)
        if (listScroll > maxScroll) listScroll = maxScroll
        if (listScroll < 0f) listScroll = 0f
    }

    fun openJobById(id: String) {
        val i = jobs.indexOfFirst { it.id == id }
        if (i >= 0) { activeJob = i; step = 0; panelOpen = true }
    }

    fun fixedJobs(): Set<String> = fixed
}
