package com.invitesouq.moto

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class GameView(ctx: Context) : SurfaceView(ctx), SurfaceHolder.Callback {

    private val world = World()
    private val cockpit = Cockpit(resources.displayMetrics.density)
    private val bike = Bike()
    private val audio = AudioEngine()
    private val garage = Garage(resources.displayMetrics.density)

    private var thread: Thread? = null
    @Volatile private var running = false

    var screen = Screen.HOME
        private set
    enum class Screen { HOME, LESSONS, RIDE, GARAGE, HELP }

    // أبعاد
    private var W = 0
    private var H = 0
    private var rw = 0
    private var rh = 0
    private var bmp: Bitmap? = null
    private var pix = IntArray(0)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val filter = Paint(Paint.FILTER_BITMAP_FLAG)
    private var menuBmp: Bitmap? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rf = RectF()

    // حالة السواقة
    private var clutch = 0f
    private var throttle = 0f
    private var brakeTarget = 0f
    private var brake = 0f
    private var lean = 0f
    private var steerActive = false
    private var mode = 0            // 0 = تمرين، 1 = مشي حر
    private var lessonIndex = 0
    private var lessonHold = 0f
    private var lessonDone = false
    private var paused = false
    private var stalling = false
    private var shakeX = 0f
    private var shakeY = 0f
    private var timeMs = 0L

    // لمس
    private var clutchPointer = -1
    private var throttlePointer = -1
    private var steerPointer = -1
    private var steerStartX = 0f
    private var brakePointer = -1
    private var startPointer = -1

    // رسالة
    private var toast = ""
    private var toastUntil = 0L
    private var toastKind = 0     // 0 عادي، 1 تحذير، 2 تمام

    var progress = Progress()
    private val prefs by lazy { ctx.getSharedPreferences("moto", Context.MODE_PRIVATE) }

    class Progress {
        var unlocked = 0
        val fixed = HashSet<String>()
    }

    private class Lesson(
        val title: String,
        val sub: String,
        val goal: String,
        val hint: String,
        val startClutch: Float,
        val setup: (Bike) -> Unit,
        val check: (Bike, GameView) -> String?
    )

    private val lessons = listOf(
        Lesson("التدوير", "شغّل الموتور من الأول",
            "اسحب الدبرياج بإيدك الشمال، اتأكد إن الغيار على N، ودوس مارش.",
            "الدبرياج شمال · المارش في النص تحت", 0f,
            { b -> b.reset(); b.gear = 0; b.engineOn = false },
            { b, _ -> if (b.engineOn) "شغّلت الموتور. سيب المارش." else null }),
        Lesson("الطلعة", "طلّع بالراحة من غير ما يبطل",
            "إنت على الأول والموتور شغال. ارفع البنزين شويّة، وسيب الدبرياج بالراحة… بالراحة أوي.",
            "لو سِبت الدبرياج مرة واحدة → الموتور هيبطل", 1f,
            { b -> b.reset(); b.engineOn = true; b.rpm = 1450f; b.gear = 1 },
            { b, g ->
                if (b.speed > 2.4f) g.lessonHold += 0.016f else g.lessonHold = 0f
                if (g.lessonHold > 1.2f) "طلّعت بالراحة. تمام." else null
            }),
        Lesson("المشي", "امشي مستقيم وثبّت سرعتك",
            "ثبّت السرعة بين ١٥ و٢٥ كم/س لمدة ٦ ثواني من غير ما تبطل.",
            "البنزين بإيدك اليمين · ارفع شويّة وسيبه", 0f,
            { b -> b.reset(); b.engineOn = true; b.rpm = 3000f; b.gear = 2; b.speed = 4.6f },
            { b, g ->
                val k = b.kmh()
                if (k >= 14f && k <= 26f) g.lessonHold += 0.016f else g.lessonHold = max(0f, g.lessonHold - 0.008f)
                if (g.lessonHold > 6f) "ثبّت السرعة ٦ ثواني. حلو." else null
            }),
        Lesson("الغيارات", "بدّل للتاني والتالت",
            "اسحب دبرياج، بدّل للتاني، وبعدها للتالت — من غير ما الموتور يعضّ أو يبطل.",
            "دبرياج ← بدّل ▲ ← سيب الدبرياج بالراحة", 0f,
            { b -> b.reset(); b.engineOn = true; b.rpm = 4200f; b.gear = 1; b.speed = 6.5f },
            { b, _ -> if (b.gear >= 3 && b.kmh() > 20f) "وصلت للتالت. كده التبديل صح." else null }),
        Lesson("الوقوف", "قف والموتور شغال",
            "اسحب دبرياج، افرمل لحد ما تقف، وبعدين حطّه على N. الموتور لازم يفضل شغال.",
            "اسحب الدبرياج قبل ما تقف · الفرامل تحت شمال", 0f,
            { b -> b.reset(); b.engineOn = true; b.rpm = 5200f; b.gear = 2; b.speed = 8.3f },
            { b, _ -> if (b.speed < 0.25f && b.engineOn && b.gear == 0) "وقفت صح والموتور شغال." else null })
    )

    init {
        holder.addCallback(this)
        garage.onToast = { msg, kind, ms -> showToast(msg, kind, ms) }
        isFocusable = true
        keepScreenOn = true
        loadProgress()
    }

    private fun loadProgress() {
        progress.unlocked = prefs.getInt("unlocked", 0)
        prefs.getStringSet("fixed", emptySet())?.let { progress.fixed.addAll(it) }
    }

    private fun saveProgress() {
        prefs.edit().putInt("unlocked", progress.unlocked).putStringSet("fixed", progress.fixed).apply()
    }

    fun loadTexture() {
        try {
            val b = BitmapFactory.decodeStream(context.assets.open("asphalt.jpg"))
            world.loadTexture(b)
            b.recycle()
            cockpit.cockpitBmp = BitmapFactory.decodeStream(context.assets.open("cockpit.png"))
            cockpit.backdropBmp = BitmapFactory.decodeStream(context.assets.open("backdrop.jpg"))
            garage.garageBmp = BitmapFactory.decodeStream(context.assets.open("garage.jpg"))
            audio.loadEngineLoop(context)
            menuBmp = BitmapFactory.decodeStream(context.assets.open("menu.jpg"))
            val bl = ArrayList<Bitmap>()
            for (i in 1..4) bl.add(BitmapFactory.decodeStream(context.assets.open("bld$i.jpg")))
            cockpit.bldBmps = bl
            cockpit.backdropBmp?.let { bd ->
                var rr = 0; var gg = 0; var bb = 0; var nn = 0
                for (px in 0 until bd.width step 17) for (py in 0 until max(1, bd.height / 40) step 2) {
                    val cc = bd.getPixel(px, py)
                    rr += (cc shr 16 and 0xFF); gg += (cc shr 8 and 0xFF); bb += (cc and 0xFF); nn++
                }
                if (nn > 0) cockpit.skyTop = android.graphics.Color.rgb(
                    (rr / nn * 0.45f + 150 * 0.55f).toInt(),
                    (gg / nn * 0.45f + 148 * 0.55f).toInt(),
                    (bb / nn * 0.45f + 150 * 0.55f).toInt())
            }
        } catch (e: Throwable) { }
    }

    fun startAudio() { audio.start() }
    fun stopAudio() { audio.stop() }
    fun pauseGame() { paused = true }
    fun resumeGame() { paused = false }

    override fun surfaceCreated(h: SurfaceHolder) {
        running = true
        thread = Thread { loop() }.also { it.start() }
    }

    override fun surfaceChanged(h: SurfaceHolder, format: Int, width: Int, height: Int) {
        W = width; H = height
        rw = max(1, (width * 0.78f).toInt())
        rh = max(1, (height * 0.78f).toInt())
        bmp?.recycle()
        bmp = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
        pix = IntArray(rw * rh)
        garage.resize(width, height)
    }

    override fun surfaceDestroyed(h: SurfaceHolder) {
        running = false
        try { thread?.join(500) } catch (e: Throwable) { }
        thread = null
    }

    private fun loop() {
        var last = System.nanoTime()
        while (running) {
            val now = System.nanoTime()
            var dt = (now - last) / 1_000_000_000f
            last = now
            if (dt > 0.05f) dt = 0.05f
            timeMs = SystemClock.elapsedRealtime()
            try { update(dt) } catch (e: Throwable) { android.util.Log.e("MOTO", "update: " + android.util.Log.getStackTraceString(e)) }
            val holder = holder
            if (holder.surface?.isValid == true && W > 0 && H > 0) {
                var c: Canvas? = null
                try {
                    c = holder.lockCanvas()
                    if (c != null) render(c)
                } catch (e: Throwable) {
                    android.util.Log.e("MOTO", "draw: " + android.util.Log.getStackTraceString(e))
                } finally {
                    if (c != null) try { holder.unlockCanvasAndPost(c) } catch (e: Throwable) { }
                }
            }
            val frame = 22L
            val spent = (System.nanoTime() - now) / 1_000_000L
            if (spent < frame) try { Thread.sleep(frame - spent) } catch (e: Throwable) { }
        }
    }

    /* ================= التحديث ================= */
    private fun update(dt: Float) {
        if (screen != Screen.RIDE) return
        if (paused) return
        // المقابض بترجع لوحدها
        if (clutchPointer < 0) clutch = max(0f, clutch - dt * 3.4f)
        if (throttlePointer < 0) throttle = max(0f, throttle - dt * 6f)
        brake += (brakeTarget - brake) * min(1f, dt * 12f)
        if (!steerActive) lean *= max(0f, 1f - dt * 4.5f)

        bike.update(dt, throttle, clutch, brake, lean)
        if (dbgKmh > 0f) {
            bike.speed = dbgKmh / 3.6f
            bike.engineOn = true
            if (bike.gear == 0) bike.gear = 2
        }
        audio.rpm = bike.rpm
        audio.throttle = throttle
        audio.speed = bike.speed
        audio.engineOn = bike.engineOn
        audio.cranking = bike.cranking > 0f

        for (e in bike.takeEvents()) {
            when (e.type) {
                "stall" -> {
                    stalling = true
                    audio.clunk(1f)
                    showToast("الموتور بطل! اسحب الدبرياج، حطّه على N، ودوّر تاني", 1, 3400)
                }
                "shift" -> if (e.reason == "ok") audio.tick() else if (e.reason == "grind") { audio.clunk(0.8f); showToast("بدّلت من غير دبرياج — المكنة عضّت", 1, 2200) }
                "fire" -> audio.clunk(0.5f)
                "crank" -> if (e.reason == "gear") showToast("الموتور في غيار — حطّه على N الأول", 1, 2400)
                "deny" -> if (e.reason.isNotEmpty()) showToast(e.reason, 0, 1500)
                "redline" -> showToast("الموتور على الأحمر — بدّل", 1, 1600)
                "lurch" -> audio.clunk(1f)
            }
        }

        val firing = max(2f, bike.rpm / 120f)
        val vib = if (bike.engineOn) min(1f, bike.rpm / 3000f) else 0f
        shakeY = (sin(timeMs / 1000f * firing * 6.283f) * (0.9f + vib * 0.9f) +
                sin(timeMs / 90f) * min(1.4f, bike.speed * 0.09f)) * resources.displayMetrics.density
        shakeX = (Math.cos((timeMs / 1000f * firing * 6.283f).toDouble()).toFloat() * 0.5f) * resources.displayMetrics.density

        if (mode == 0 && !lessonDone) {
            val msg = lessons[lessonIndex].check(bike, this)
            if (msg != null) {
                showToast(msg, 2, 2600)
                completeLesson()
            }
        }
    }

    private fun completeLesson() {
        if (lessonDone) return
        lessonDone = true
        if (lessonIndex >= progress.unlocked) {
            progress.unlocked = min(lessons.size, lessonIndex + 1)
            saveProgress()
        }
        doneOpen = true
    }

    private var doneOpen = false

    /* ================= الرسم ================= */
    private fun render(c: Canvas) {
        c.drawColor(Color.BLACK)
        when (screen) {
            Screen.HOME -> drawHome(c)
            Screen.LESSONS -> drawLessons(c)
            Screen.RIDE -> drawRide(c)
            Screen.GARAGE -> garage.draw(c, W, H, timeMs)
            Screen.HELP -> drawHelp(c)
        }
        if (doneOpen) drawDone(c)
        if (paused && screen == Screen.RIDE) drawPause(c)
        drawToast(c)
    }

    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, align: Paint.Align = Paint.Align.RIGHT, bold: Boolean = false) {
        p.color = color
        p.textSize = size
        p.textAlign = align
        p.typeface = Typeface.create(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        c.drawText(s, x, y, p)
    }

    private fun card(c: Canvas, x: Float, y: Float, w: Float, h: Float, r: Float, top: Int, bottom: Int, stroke: Int) {
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(x, y, x, y + h, top, bottom, Shader.TileMode.CLAMP)
        rf.set(x, y, x + w, y + h)
        c.drawRoundRect(rf, r, r, p)
        p.shader = null
        if (stroke != 0) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = max(1f, resources.displayMetrics.density)
            p.color = stroke
            c.drawRoundRect(rf, r, r, p)
            p.style = Paint.Style.FILL
        }
    }

    /** خلفية صورة حقيقية للقوائم */
    private fun menuBg(c: Canvas, scrim: Int) {
        val Wf = W.toFloat(); val Hf = H.toFloat()
        val b = menuBmp
        if (b == null) { c.drawColor(0xFF080A0D.toInt()); return }
        val sc = max(Wf / b.width, Hf / b.height)
        val dw = b.width * sc; val dh = b.height * sc
        rf.set((Wf - dw) / 2f, (Hf - dh) / 2f, (Wf + dw) / 2f, (Hf + dh) / 2f)
        c.drawBitmap(b, null, rf, filter)
        p.color = Color.argb(scrim, 6, 9, 13)
        c.drawRect(0f, 0f, Wf, Hf, p)
        p.shader = LinearGradient(0f, 0f, 0f, Hf,
            intArrayOf(Color.argb(60, 6, 9, 13), Color.argb(150, 6, 9, 13), Color.argb(215, 6, 9, 13)),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, Wf, Hf, p)
        p.shader = null
    }

    private fun drawHome(c: Canvas) {
        val Wf = W.toFloat(); val Hf = H.toFloat()
        menuBg(c, 110)

        text(c, "أسطى المكن", Wf - dp(18f), Hf * 0.13f, dp(30f), 0xFFEEF2F7.toInt(), Paint.Align.RIGHT, true)
        text(c, "موتوسيكل ١٢٥ — سواقة وورشة", Wf - dp(18f), Hf * 0.13f + dp(24f), dp(14f), 0xFF8D99A8.toInt())

        val cx = dp(16f)
        val cw = Wf - cx * 2
        val ch = dp(84f)
        var y = Hf * 0.28f
        // تمرين
        card(c, cx, y, cw, ch, dp(18f), 0xFF20303F.toInt(), 0xFF141A22.toInt(), 0xFF3A4A5E.toInt())
        text(c, "التمرين", Wf - cx - dp(18f), y + dp(36f), dp(19f), 0xFFEEF2F7.toInt(), Paint.Align.RIGHT, true)
        val lp = if (progress.unlocked >= lessons.size) "خلصت كل التمارين ✓" else "٥ تمارين — فاضل " + Fmt.num(max(0, lessons.size - progress.unlocked))
        text(c, lp, Wf - cx - dp(18f), y + dp(60f), dp(13f), 0xFF8D99A8.toInt())
        homeZones[0] = RectF(cx, y, cx + cw, y + ch)
        y += ch + dp(12f)
        // ورشة
        card(c, cx, y, cw, ch, dp(18f), 0xFF161D26.toInt(), 0xFF10141A.toInt(), 0xFF232B36.toInt())
        text(c, "الورشة", Wf - cx - dp(18f), y + dp(36f), dp(19f), 0xFFEEF2F7.toInt(), Paint.Align.RIGHT, true)
        text(c, "شخّص العطل وصلّح بنفسك", Wf - cx - dp(18f), y + dp(60f), dp(13f), 0xFF8D99A8.toInt())
        homeZones[1] = RectF(cx, y, cx + cw, y + ch)
        y += ch + dp(12f)
        // مشي حر
        card(c, cx, y, cw, ch, dp(18f), 0xFF161D26.toInt(), 0xFF10141A.toInt(), 0xFF232B36.toInt())
        text(c, "مشي حر", Wf - cx - dp(18f), y + dp(36f), dp(19f), 0xFFEEF2F7.toInt(), Paint.Align.RIGHT, true)
        text(c, "اطلع الطريق وامشي براحتك", Wf - cx - dp(18f), y + dp(60f), dp(13f), 0xFF8D99A8.toInt())
        homeZones[2] = RectF(cx, y, cx + cw, y + ch)

        text(c, "إزاي ألعب؟", Wf * 0.5f, Hf * 0.93f, dp(14f), 0xFF7F8B9B.toInt(), Paint.Align.CENTER)
        homeZones[3] = RectF(Wf * 0.3f, Hf * 0.90f, Wf * 0.7f, Hf * 0.96f)
    }

    private val homeZones = Array(4) { RectF() }
    private val lessonZones = ArrayList<RectF>()
    private val lessonBack = RectF()
    private val helpBack = RectF()

    private fun drawLessons(c: Canvas) {
        val Wf = W.toFloat(); val Hf = H.toFloat()
        menuBg(c, 165)
        text(c, "‹ رجوع", dp(14f), Hf * 0.075f, dp(15f), 0xFF8D99A8.toInt(), Paint.Align.LEFT)
        lessonBack.set(dp(6f), Hf * 0.045f, dp(90f), Hf * 0.09f)
        text(c, "التمرين", Wf * 0.5f, Hf * 0.075f, dp(19f), 0xFFEEF2F7.toInt(), Paint.Align.CENTER, true)

        lessonZones.clear()
        val cx = dp(14f)
        val cw = Wf - cx * 2
        val ch = dp(72f)
        var y = Hf * 0.11f
        lessons.forEachIndexed { i, l ->
            val locked = i > progress.unlocked
            val done = i < progress.unlocked
            card(c, cx, y, cw, ch, dp(16f),
                if (done) 0xFF0E1A17.toInt() else 0xFF11161D.toInt(),
                0xFF0B0F14.toInt(),
                if (done) 0xFF1D4A3A.toInt() else 0xFF1F2731.toInt())
            p.color = if (done) 0xFF123027.toInt() else 0xFF0B0F14.toInt()
            rf.set(cx + cw - dp(52f), y + dp(18f), cx + cw - dp(16f), y + dp(54f))
            c.drawRoundRect(rf, dp(11f), dp(11f), p)
            text(c, if (done) "✓" else Fmt.num(i + 1), cx + cw - dp(34f), y + dp(43f), dp(16f),
                if (done) 0xFF38D6A0.toInt() else 0xFFEEF2F7.toInt(), Paint.Align.CENTER, true)
            val a = if (locked) 0xFF4A5563.toInt() else 0xFFEEF2F7.toInt()
            text(c, l.title, cx + cw - dp(66f), y + dp(32f), dp(16f), a, Paint.Align.RIGHT, true)
            text(c, l.sub, cx + cw - dp(66f), y + dp(53f), dp(12.5f), 0xFF8D99A8.toInt())
            if (locked) text(c, "🔒", cx + dp(20f), y + dp(42f), dp(16f), 0xFF4A5563.toInt(), Paint.Align.LEFT)
            lessonZones.add(RectF(cx, y, cx + cw, y + ch))
            y += ch + dp(10f)
        }
    }

    private fun drawHelp(c: Canvas) {
        val Wf = W.toFloat(); val Hf = H.toFloat()
        menuBg(c, 175)
        text(c, "‹ رجوع", dp(14f), Hf * 0.075f, dp(15f), 0xFF8D99A8.toInt(), Paint.Align.LEFT)
        helpBack.set(dp(6f), Hf * 0.045f, dp(90f), Hf * 0.09f)
        text(c, "إزاي ألعب", Wf * 0.5f, Hf * 0.075f, dp(19f), 0xFFEEF2F7.toInt(), Paint.Align.CENTER, true)
        val lines = listOf(
            "الدبرياج (شمال)" to "اسحب بإيدك الشمال لفوق عشان تفصله. سيبه بالراحة عشان توصّل الحركة. لو سيبته مرة واحدة على الغيار، الموتور هيبطل.",
            "البنزين (يمين)" to "اسحب لفوق تفتح البنزين. سيبه يرجع لوحده = بنزين مقفول.",
            "الغيارات" to "الأول تحت، وبعدين طالع: N ← ٢ ← ٣ ← ٤ ← ٥. التبديل محتاج دبرياج.",
            "الفرامل" to "دوس باستمرار عشان تفرمل. لو وقفت على غيار من غير دبرياج، الموتور هيبطل.",
            "المارش" to "عشان تدوّر: لازم تكون على N أو ساحب دبرياج. دوس مارش ثانية.",
            "الورشة" to "كل عطل ليه خطوات: شخّص، فك، غيّر، ركّب، وجرّب."
        )
        var y = Hf * 0.12f
        for ((t, d) in lines) {
            card(c, dp(14f), y, Wf - dp(28f), dp(78f), dp(14f), 0xFF0F141A.toInt(), 0xFF0B0F14.toInt(), 0xFF1E2631.toInt())
            text(c, t, Wf - dp(28f), y + dp(26f), dp(14f), 0xFFFF7A2F.toInt(), Paint.Align.RIGHT, true)
            p.color = 0xFFB9C4D1.toInt()
            p.textSize = dp(13f)
            p.textAlign = Paint.Align.RIGHT
            val maxW = Wf - dp(56f)
            val words = d.split(" ")
            var line = ""
            var yy = y + dp(48f)
            for (word in words) {
                val test = if (line.isEmpty()) word else "$line $word"
                if (p.measureText(test) > maxW && line.isNotEmpty()) {
                    c.drawText(line, Wf - dp(28f), yy, p)
                    yy += dp(17f)
                    line = word
                } else line = test
            }
            if (line.isNotEmpty()) c.drawText(line, Wf - dp(28f), yy, p)
            y += dp(86f)
        }
    }

    /* ================= شاشة السواقة ================= */
    private val brakeZone = RectF()
    private val startZone = RectF()
    private val upZone = RectF()
    private val downZone = RectF()
    private val pauseZone = RectF()
    private val clutchZone = RectF()
    private val throttleZone = RectF()
    private val ride = Cockpit.RideState()

    private fun layoutRide() {
        val Wf = W.toFloat(); val Hf = H.toFloat()
        // على قطع الموتوسيكل نفسها في الصورة
        clutchZone.set(0f, Hf * 0.50f, Wf * 0.21f, Hf * 0.83f)          // الدبرياج: الذراع الشمال
        brakeZone.set(Wf * 0.76f, Hf * 0.49f, Wf, Hf * 0.655f)          // الفرامل: الرافعة اليمين
        throttleZone.set(Wf * 0.84f, Hf * 0.655f, Wf, Hf * 0.90f)       // البنزين: المقبض اليمين
        startZone.set(Wf * 0.735f, Hf * 0.735f, Wf * 0.845f, Hf * 0.815f) // زرار المارش (شمال المقبض)
        upZone.set(Wf * 0.02f, Hf * 0.845f, Wf * 0.24f, Hf * 0.895f)
        downZone.set(Wf * 0.02f, Hf * 0.905f, Wf * 0.24f, Hf * 0.955f)
        pauseZone.set(Wf * 0.02f, Hf * 0.022f, Wf * 0.13f, Hf * 0.072f)
    }

    private fun drawRide(c: Canvas) {
        layoutRide()
        val Wf = W.toFloat(); val Hf = H.toFloat()
        val focal = Hf * 0.78f
        val view = World.View(focal, Hf * 0.395f, 1.25f, bike.dist, bike.posX, bike.heading,
            if (mode == 1) (Math.sin(bike.dist * 0.0035) * 0.0016f).toFloat() else 0f)

        // الطريق (سوفتوير)
        val b = bmp
        if (b != null) {
            // المخزن أصغر من الشاشة: لازم الأفق والعدسة بنفس مقياسه
            val sc = rh / Hf
            val wview = view.copy(focal = view.focal * sc, horizon = view.horizon * sc)
            world.render(pix, rw, rh, wview)
            b.setPixels(pix, 0, rw, 0, 0, rw, rh)
        }

        c.save()
        c.rotate(-lean * 13f, Wf * 0.5f, Hf * 0.5f)
        c.scale(1.06f, 1.06f, Wf * 0.5f, Hf * 0.5f)
        if (b != null) {
            rf.set(0f, 0f, Wf, Hf)
            c.drawBitmap(b, null, rf, filter)
        }
        cockpit.drawWorld2D(c, W, H, view, bike.dist)
        c.restore()

        ride.clutch = clutch
        ride.throttle = throttle
        ride.brake = brake
        ride.rpm = bike.rpm
        ride.speedKmh = bike.kmh()
        ride.gear = bike.gear
        ride.engineOn = bike.engineOn
        ride.travel = bike.dist
        ride.shakeX = shakeX
        ride.shakeY = shakeY
        cockpit.drawCockpit(c, W, H, ride)
        cockpit.drawEffects(c, W, H, bike.kmh(), timeMs)

        drawHud(c)
        drawControls(c)
        drawSpeedo(c, timeMs)
    }

    private var speedoSmooth = 0f
    private var speedoLastMs = 0L

    /** عدّاد سرعة كبير: قرص + عقرب + رقم + الغيار */
    private fun drawSpeedo(c: Canvas, timeMs: Long) {
        val d = resources.displayMetrics.density
        val Wf = W.toFloat(); val Hf = H.toFloat()
        val dt = if (speedoLastMs == 0L) 0.016f else min(0.05f, (timeMs - speedoLastMs) / 1000f)
        speedoLastMs = timeMs
        speedoSmooth += (bike.kmh() - speedoSmooth) * min(1f, dt * 9f)

        val r = Wf * 0.208f
        val cx = Wf * 0.5f
        val cy = Hf * 0.578f
        val maxKmh = 140f

        // قرص
        p.color = 0xFF0B1118.toInt()
        c.drawCircle(cx, cy, r, p)
        p.shader = RadialGradient(cx, cy - r * 0.35f, max(1f, r * 1.15f),
            intArrayOf(Color.argb(40, 150, 175, 200), Color.argb(0, 0, 0, 0)),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, p)
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeWidth = d * 2.2f
        p.color = Color.argb(150, 168, 188, 208)
        c.drawCircle(cx, cy, r, p)
        p.style = Paint.Style.FILL

        fun ang(v: Float): Float {
            val t = min(1f, max(0f, v / maxKmh))
            return (135f + t * 270f) * Math.PI.toFloat() / 180f
        }

        // علامات
        for (i in 0..14) {
            val v = i * 10f
            val a = ang(v)
            val big = i % 4 == 0
            val r1 = r * (if (big) 0.74f else 0.80f)
            val r2 = r * 0.88f
            p.strokeWidth = if (big) d * 2.4f else d * 1.3f
            p.color = if (big) 0xFFE8F0F8.toInt() else Color.argb(150, 190, 205, 220)
            p.style = Paint.Style.STROKE
            c.drawLine(cx + cos(a) * r1, cy + sin(a) * r1, cx + cos(a) * r2, cy + sin(a) * r2, p)
            p.style = Paint.Style.FILL
            if (big) {
                text(c, Fmt.num(i * 10), cx + cos(a) * r * 0.60f, cy + sin(a) * r * 0.60f + d * 4f,
                    d * 10f, Color.argb(210, 220, 232, 244), Paint.Align.CENTER, true)
            }
        }
        // شريط أخضر/أحمر لحد العقرب
        p.style = Paint.Style.STROKE
        p.strokeWidth = d * 5f
        p.strokeCap = Paint.Cap.ROUND
        p.color = if (speedoSmooth > 105f) 0xFFFF5A3C.toInt() else 0xFFFF9A45.toInt()
        c.drawArc(RectF(cx - r * 0.94f, cy - r * 0.94f, cx + r * 0.94f, cy + r * 0.94f),
            135f, min(270f, (speedoSmooth / maxKmh) * 270f), false, p)
        p.style = Paint.Style.FILL
        p.strokeCap = Paint.Cap.BUTT

        // العقرب
        val a = ang(speedoSmooth)
        val tipX = cx + cos(a) * r * 0.80f
        val tipY = cy + sin(a) * r * 0.80f
        val tailX = cx - cos(a) * r * 0.16f
        val tailY = cy - sin(a) * r * 0.16f
        p.strokeWidth = d * 4f
        p.strokeCap = Paint.Cap.ROUND
        p.color = 0xFFFF6B2C.toInt()
        c.drawLine(tailX, tailY, tipX, tipY, p)
        p.strokeCap = Paint.Cap.BUTT
        p.color = 0xFFF2F6FA.toInt()
        c.drawCircle(cx, cy, d * 6f, p)
        p.color = 0xFFFF6B2C.toInt()
        c.drawCircle(cx, cy, d * 3f, p)

        // الرقم الكبير
        text(c, Fmt.num(speedoSmooth.toInt()), cx, cy + r * 0.52f, r * 0.52f, 0xFFF4F8FC.toInt(), Paint.Align.CENTER, true)
        text(c, "كم/س", cx, cy + r * 0.73f, r * 0.15f, Color.argb(220, 170, 190, 210), Paint.Align.CENTER)

        // الغيار
        val gx = cx + r * 0.58f
        val gy = cy + r * 0.60f
        rf.set(gx - r * 0.19f, gy - r * 0.15f, gx + r * 0.19f, gy + r * 0.15f)
        p.color = Color.argb(230, 10, 16, 22)
        c.drawRoundRect(rf, d * 8f, d * 8f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = d * 1.4f
        p.color = if (bike.gear == 0) Color.argb(220, 120, 170, 220) else Color.argb(230, 255, 150, 80)
        c.drawRoundRect(rf, d * 8f, d * 8f, p)
        p.style = Paint.Style.FILL
        text(c, bike.gearLabel(), rf.centerX(), rf.centerY() + d * 8f, d * 19f,
            if (bike.gear == 0) 0xFF9FD0FF.toInt() else 0xFFFFC08A.toInt(), Paint.Align.CENTER, true)
    }

    private fun drawHud(c: Canvas) {
        val Wf = W.toFloat(); val Hf = H.toFloat()
        val d = resources.displayMetrics.density
        // زر الإيقاف
        p.color = Color.argb(184, 12, 16, 22)
        rf.set(pauseZone)
        c.drawRoundRect(rf, d * 12f, d * 12f, p)
        text(c, "❚❚", pauseZone.centerX(), pauseZone.centerY() + d * 5f, d * 12f, 0xFFCFD8E3.toInt(), Paint.Align.CENTER)

        // صندوق الهدف
        val title: String
        val body: String
        if (mode == 0) {
            val l = lessons[lessonIndex]
            title = "تمرين " + Fmt.num(lessonIndex + 1) + " — " + l.title
            body = l.goal
        } else {
            title = "مشي حر"
            body = "اطلع الطريق. جرّب الغيارات والفرامل براحتك."
        }
        val bx = Wf * 0.16f
        val bw = Wf - bx - d * 84f
        p.color = Color.argb(160, 10, 14, 19)
        rf.set(bx, Hf * 0.022f, bx + bw, Hf * 0.022f + d * 74f)
        c.drawRoundRect(rf, d * 14f, d * 14f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1f
        p.color = Color.argb(255, 34, 43, 54)
        c.drawRoundRect(rf, d * 14f, d * 14f, p)
        p.style = Paint.Style.FILL

        text(c, title, bx + bw - d * 11f, Hf * 0.022f + d * 20f, d * 12.5f, 0xFFFF7A2F.toInt(), Paint.Align.RIGHT, true)
        p.color = 0xFFCDD6E1.toInt()
        p.textSize = d * 12.5f
        p.textAlign = Paint.Align.RIGHT
        var line = ""
        var yy = Hf * 0.022f + d * 38f
        val maxW = bw - d * 22f
        for (word in body.split(" ")) {
            val test = if (line.isEmpty()) word else "$line $word"
            if (p.measureText(test) > maxW && line.isNotEmpty()) {
                c.drawText(line, bx + bw - d * 11f, yy, p); yy += d * 16f; line = word
            } else line = test
        }
        if (line.isNotEmpty()) c.drawText(line, bx + bw - d * 11f, yy, p)

        // خلفية عصا الغيارات
        p.color = Color.argb(120, 8, 12, 16)
        rf.set(upZone.left + d * 8f, upZone.top - d * 50f, upZone.right - d * 8f, downZone.bottom + d * 4f)
        c.drawRoundRect(rf, d * 14f, d * 14f, p)
    }

    /** لمعة خفيفة على القطعة نفسها وقت اللمس */
    private fun partGlow(c: Canvas, cx: Float, cy: Float, rx: Float, ry: Float, color: Int, strength: Float) {
        if (strength <= 0.01f) return
        c.save()
        c.clipRect(cx - rx, cy - ry, cx + rx, cy + ry)
        p.shader = RadialGradient(cx, cy, max(1f, rx * 1.15f),
            intArrayOf(Color.argb((110 * strength).toInt(), Color.red(color), Color.green(color), Color.blue(color)),
                Color.argb(0, Color.red(color), Color.green(color), Color.blue(color))),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, rx * 1.2f, p)
        p.shader = null
        c.restore()
    }

    private fun drawControls(c: Canvas) {
        val d = resources.displayMetrics.density
        val Wf = W.toFloat(); val Hf = H.toFloat()

        // ===== الدبرياج: ذراع شمال =====
        val cgx = Wf * 0.085f
        val cgy = Hf * 0.705f
        partGlow(c, cgx, cgy, Wf * 0.16f, Hf * 0.075f, 0xFFFF7A2F.toInt(), if (clutchPointer >= 0) 1f else 0f)
        if (clutch > 0.02f) {
            // الذراع بتتشد لجوه: خط فاتح مائل بيتحرك مع الشد
            p.style = Paint.Style.STROKE
            p.strokeCap = Paint.Cap.ROUND
            p.strokeWidth = d * 3.4f
            p.color = Color.argb((40 + 150 * clutch).toInt(), 255, 210, 170)
            c.drawLine(cgx - Wf * 0.02f, cgy - Hf * 0.048f + Hf * 0.012f * clutch,
                cgx + Wf * 0.115f, cgy - Hf * 0.030f + Hf * 0.018f * clutch, p)
            p.strokeCap = Paint.Cap.BUTT
            p.style = Paint.Style.FILL
        }
        if (clutchPointer >= 0) text(c, "دبرياج", Wf * 0.20f, cgy + Hf * 0.062f, d * 11f,
            Color.argb(220, 255, 200, 160), Paint.Align.CENTER, true)

        // ===== البنزين: المقبض يمين =====
        val tgx = Wf * 0.945f
        val tgy = Hf * 0.745f
        partGlow(c, tgx, tgy, Wf * 0.11f, Hf * 0.085f, 0xFF38D6A0.toInt(), if (throttlePointer >= 0) 1f else 0f)
        if (throttle > 0.02f) {
            p.style = Paint.Style.STROKE
            p.strokeCap = Paint.Cap.ROUND
            p.strokeWidth = d * 3f
            p.color = Color.argb((40 + 140 * throttle).toInt(), 190, 255, 225)
            val arc = RectF(tgx - Wf * 0.055f, tgy - Hf * 0.038f, tgx + Wf * 0.055f, tgy + Hf * 0.038f)
            c.drawArc(arc, 200f, 140f * throttle, false, p)
            p.strokeCap = Paint.Cap.BUTT
            p.style = Paint.Style.FILL
        }
        if (throttlePointer >= 0) text(c, "بنزين", Wf * 0.855f, tgy + Hf * 0.075f, d * 11f,
            Color.argb(220, 180, 255, 220), Paint.Align.CENTER, true)

        // ===== الفرامل: رافعة يمين =====
        val bgx = Wf * 0.88f
        val bgy = Hf * 0.585f
        partGlow(c, bgx, bgy, Wf * 0.15f, Hf * 0.055f, 0xFFFF5A3C.toInt(), if (brakePointer >= 0) 1f else 0f)
        if (brake > 0.02f) {
            p.style = Paint.Style.STROKE
            p.strokeCap = Paint.Cap.ROUND
            p.strokeWidth = d * 3.4f
            p.color = Color.argb((50 + 150 * brake).toInt(), 255, 190, 175)
            c.drawLine(bgx - Wf * 0.10f, bgy - Hf * 0.016f + Hf * 0.010f * brake,
                bgx + Wf * 0.02f, bgy + Hf * 0.006f + Hf * 0.012f * brake, p)
            p.strokeCap = Paint.Cap.BUTT
            p.style = Paint.Style.FILL
        }
        if (brakePointer >= 0) text(c, "فرامل", Wf * 0.855f, bgy + Hf * 0.05f, d * 11f,
            Color.argb(220, 255, 190, 175), Paint.Align.CENTER, true)

        // ===== زرار المارش =====
        val sxc = startZone.centerX()
        val syc = startZone.centerY()
        val sr = min(startZone.width(), startZone.height()) * 0.42f
        p.color = Color.argb(210, 18, 22, 28)
        c.drawCircle(sxc, syc, sr, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = d * 1.6f
        p.color = if (startPointer >= 0) 0xFFFF8A4A.toInt() else Color.argb(230, 120, 132, 146)
        c.drawCircle(sxc, syc, sr, p)
        p.style = Paint.Style.FILL
        p.color = if (startPointer >= 0) 0xFFFF7A2F.toInt() else 0xFF2B3440.toInt()
        c.drawCircle(sxc, syc, sr * 0.62f, p)
        text(c, "مارش", sxc, syc + d * 4f, d * 9f,
            if (startPointer >= 0) 0xFF1A0D04.toInt() else 0xFFB9C6D4.toInt(), Paint.Align.CENTER, true)

        // ===== الغيارات =====
        for ((zone, label) in listOf(upZone to "▲", downZone to "▼")) {
            card(c, zone.left, zone.top, zone.width(), zone.height(), d * 13f, 0xFF1B222C.toInt(), 0xFF0E1218.toInt(), 0xFF465466.toInt())
            text(c, label, zone.centerX(), zone.centerY() + d * 6f, d * 15f, 0xFFDFE8F2.toInt(), Paint.Align.CENTER, true)
        }
    }

    private fun drawToast(c: Canvas) {
        if (toastUntil <= timeMs || toast.isEmpty()) return
        val d = resources.displayMetrics.density
        val Wf = W.toFloat(); val Hf = H.toFloat()
        p.textSize = d * 13f
        p.textAlign = Paint.Align.RIGHT
        val maxW = Wf - d * 60f
        val words = toast.split(" ")
        val lines = ArrayList<String>()
        var line = ""
        for (word in words) {
            val test = if (line.isEmpty()) word else "$line $word"
            if (p.measureText(test) > maxW && line.isNotEmpty()) { lines.add(line); line = word } else line = test
        }
        if (line.isNotEmpty()) lines.add(line)
        if (lines.isEmpty()) return
        var maxLine = 0f
        for (l in lines) maxLine = max(maxLine, p.measureText(l))
        val bh = d * (16f * lines.size + 22f)
        val bw = min(maxW, maxLine) + d * 26f
        val bx = (Wf - bw) / 2f
        val by = Hf * 0.135f
        p.color = when (toastKind) {
            1 -> Color.argb(240, 52, 26, 10)
            2 -> Color.argb(240, 9, 38, 29)
            else -> Color.argb(230, 12, 16, 22)
        }
        rf.set(bx, by, bx + bw, by + bh)
        c.drawRoundRect(rf, d * 12f, d * 12f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1f
        p.color = when (toastKind) {
            1 -> 0xFF6A3A1C.toInt()
            2 -> 0xFF1D5A45.toInt()
            else -> 0xFF2B3542.toInt()
        }
        c.drawRoundRect(rf, d * 12f, d * 12f, p)
        p.style = Paint.Style.FILL
        p.color = when (toastKind) {
            1 -> 0xFFFFD9BD.toInt()
            2 -> 0xFFC5F5E2.toInt()
            else -> 0xFFE7EEF7.toInt()
        }
        p.textAlign = Paint.Align.RIGHT
        p.textSize = d * 13f
        var yy = by + d * 22f
        for (l in lines) {
            c.drawText(l, bx + bw - d * 13f, yy, p)
            yy += d * 16f
        }
    }

    private fun drawPause(c: Canvas) {
        val d = resources.displayMetrics.density
        val Wf = W.toFloat(); val Hf = H.toFloat()
        p.color = Color.argb(210, 4, 6, 9)
        c.drawRect(0f, 0f, Wf, Hf, p)
        val cw = Wf * 0.8f
        val cx = (Wf - cw) / 2f
        var y = Hf * 0.36f
        card(c, cx, y, cw, Hf * 0.42f, d * 20f, 0xFF151C25.toInt(), 0xFF0E1218.toInt(), 0xFF2A3440.toInt())
        text(c, "واقف", Wf * 0.5f, y + d * 34f, d * 20f, 0xFFEEF2F7.toInt(), Paint.Align.CENTER, true)
        pauseButtons.clear()
        val bw = cw - d * 36f
        val bx = cx + d * 18f
        var by = y + d * 54f
        for (label in listOf("كمّل", "من الأول", "اطلع للرئيسية")) {
            card(c, bx, by, bw, d * 48f, d * 14f,
                if (label == "كمّل") 0xFFFF7A2F.toInt() else 0xFF1D2530.toInt(),
                if (label == "كمّل") 0xFFE05F16.toInt() else 0xFF151B23.toInt(), 0xFF2B3542.toInt())
            text(c, label, bx + bw / 2f, by + d * 31f, d * 16f,
                if (label == "كمّل") 0xFF1A0D04.toInt() else 0xFFEEF2F7.toInt(), Paint.Align.CENTER, true)
            pauseButtons.add(RectF(bx, by, bx + bw, by + d * 48f))
            by += d * 56f
        }
    }

    private val pauseButtons = ArrayList<RectF>()

    private fun drawDone(c: Canvas) {
        val d = resources.displayMetrics.density
        val Wf = W.toFloat(); val Hf = H.toFloat()
        p.color = Color.argb(215, 4, 6, 9)
        c.drawRect(0f, 0f, Wf, Hf, p)
        val cw = Wf * 0.82f
        val cx = (Wf - cw) / 2f
        val y = Hf * 0.33f
        card(c, cx, y, cw, Hf * 0.40f, d * 22f, 0xFF151C25.toInt(), 0xFF0E1218.toInt(), 0xFF2A3440.toInt())
        p.color = 0xFF123027.toInt()
        c.drawCircle(Wf * 0.5f, y + d * 34f, d * 24f, p)
        text(c, "✓", Wf * 0.5f, y + d * 43f, d * 24f, 0xFF38D6A0.toInt(), Paint.Align.CENTER, true)
        text(c, "خلصت «" + lessons[lessonIndex].title + "»", Wf * 0.5f, y + d * 82f, d * 18f, 0xFFEEF2F7.toInt(), Paint.Align.CENTER, true)
        val sub = if (lessonIndex + 1 < lessons.size) "جاهز للتمرين اللي بعده؟" else "خلّصت كل التمارين. جرّب الورشة."
        text(c, sub, Wf * 0.5f, y + d * 106f, d * 13f, 0xFF8D99A8.toInt(), Paint.Align.CENTER)
        doneButtons.clear()
        val bw = cw - d * 36f
        val bx = cx + d * 18f
        var by = y + d * 124f
        val labels = listOf(if (lessonIndex + 1 < lessons.size) "التمرين اللي بعده" else "افتح الورشة", "للرئيسية")
        for ((i, label) in labels.withIndex()) {
            card(c, bx, by, bw, d * 48f, d * 14f,
                if (i == 0) 0xFFFF7A2F.toInt() else 0xFF1D2530.toInt(),
                if (i == 0) 0xFFE05F16.toInt() else 0xFF151B23.toInt(), 0xFF2B3542.toInt())
            text(c, label, bx + bw / 2f, by + d * 31f, d * 16f,
                if (i == 0) 0xFF1A0D04.toInt() else 0xFFEEF2F7.toInt(), Paint.Align.CENTER, true)
            doneButtons.add(RectF(bx, by, bx + bw, by + d * 48f))
            by += d * 56f
        }
    }

    private val doneButtons = ArrayList<RectF>()
    private var garageDragY = -1f

    /* ================= اللمس ================= */
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x; val y = e.y
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val idx = e.actionIndex
                val id = e.getPointerId(idx)
                val px = e.getX(idx); val py = e.getY(idx)
                if (doneOpen) {
                    for ((i, r) in doneButtons.withIndex()) {
                        if (r.contains(px, py)) { onDoneButton(i); return true }
                    }
                    return true
                }
                if (paused && screen == Screen.RIDE) {
                    for ((i, r) in pauseButtons.withIndex()) {
                        if (r.contains(px, py)) { onPauseButton(i); return true }
                    }
                    return true
                }
                when (screen) {
                    Screen.HOME -> {
                        for ((i, r) in homeZones.withIndex()) {
                            if (r.contains(px, py)) { onHomeButton(i); return true }
                        }
                    }
                    Screen.LESSONS -> {
                        if (lessonBack.contains(px, py)) { screen = Screen.HOME; return true }
                        for ((i, r) in lessonZones.withIndex()) {
                            if (r.contains(px, py)) { startLesson(i); return true }
                        }
                    }
                    Screen.HELP -> {
                        if (helpBack.contains(px, py)) { screen = Screen.HOME; return true }
                    }
                    Screen.GARAGE -> {
                        garageDragY = py
                        if (garage.onTouch(px, py, W, H)) return true
                        screen = Screen.HOME
                        return true
                    }
                    Screen.RIDE -> {
                        layoutRide()
                        if (pauseZone.contains(px, py)) { paused = true; return true }
                        if (clutchZone.contains(px, py)) {
                            clutchPointer = id
                            clutch = max(0f, min(1f, (py - clutchZone.top) / clutchZone.height()))
                            return true
                        }
                        if (throttleZone.contains(px, py)) {
                            throttlePointer = id
                            throttle = max(0f, min(1f, (py - throttleZone.top) / throttleZone.height()))
                            return true
                        }
                        if (brakeZone.contains(px, py)) { brakePointer = id; brakeTarget = 1f; return true }
                        if (startZone.contains(px, py)) {
                            startPointer = id
                            bike.pressStart()
                            return true
                        }
                        if (upZone.contains(px, py)) { bike.shiftUp(); return true }
                        if (downZone.contains(px, py)) { bike.shiftDown(); return true }
                        if (py > H * 0.12f && py < H * 0.62f) { steerPointer = id; steerStartX = px; steerActive = true; return true }
                    }
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (screen == Screen.GARAGE && garageDragY >= 0f) {
                    val py = e.getY(0)
                    garage.onScroll(py - garageDragY)
                    garageDragY = py
                }
                for (i in 0 until e.pointerCount) {
                    val id = e.getPointerId(i)
                    val px = e.getX(i); val py = e.getY(i)
                    if (id == clutchPointer) {
                        val t = (py - clutchZone.top) / clutchZone.height()
                        clutch = max(0f, min(1f, t))
                    } else if (id == throttlePointer) {
                        val t = (py - throttleZone.top) / throttleZone.height()
                        throttle = max(0f, min(1f, t))
                    } else if (id == steerPointer) {
                        val dx = px - steerStartX
                        lean = max(-1f, min(1f, -dx / (W * 0.18f)))
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_CANCEL -> {
                garageDragY = -1f
                val idx = e.actionIndex
                val id = e.getPointerId(idx)
                if (id == clutchPointer) clutchPointer = -1
                if (id == throttlePointer) throttlePointer = -1
                if (id == brakePointer) { brakePointer = -1; brakeTarget = 0f }
                if (id == startPointer) { startPointer = -1; bike.releaseStart() }
                if (id == steerPointer) { steerPointer = -1; steerActive = false }
            }
        }
        return true
    }

    private fun onHomeButton(i: Int) {
        when (i) {
            0 -> screen = Screen.LESSONS
            1 -> { garage.open(progress.fixed); screen = Screen.GARAGE }
            2 -> startFree()
            3 -> screen = Screen.HELP
        }
    }

    private fun onPauseButton(i: Int) {
        when (i) {
            0 -> paused = false
            1 -> { if (mode == 0) startLesson(lessonIndex) else startFree() }
            2 -> { paused = false; screen = Screen.HOME }
        }
    }

    private fun onDoneButton(i: Int) {
        doneOpen = false
        paused = false
        if (i == 0) {
            if (lessonIndex + 1 < lessons.size) startLesson(lessonIndex + 1)
            else { garage.open(progress.fixed); screen = Screen.GARAGE }
        } else {
            screen = Screen.HOME
        }
    }

    fun startLesson(i: Int) {
        if (i > progress.unlocked) { showToast("خلّص اللي قبله الأول", 1, 2000); return }
        mode = 0
        lessonIndex = i
        lessonDone = false
        lessonHold = 0f
        lessons[i].setup(bike)
        clutch = lessons[i].startClutch
        throttle = 0f
        brake = 0f
        brakeTarget = 0f
        lean = 0f
        paused = false
        doneOpen = false
        screen = Screen.RIDE
        showToast(lessons[i].hint, 0, 3600)
    }

    fun startFree() {
        mode = 1
        bike.reset()
        bike.engineOn = true
        bike.rpm = 1450f
        bike.gear = 1
        clutch = 0f; throttle = 0f; brake = 0f; brakeTarget = 0f; lean = 0f
        paused = false
        doneOpen = false
        screen = Screen.RIDE
    }

    fun showToast(msg: String, kind: Int, ms: Int) {
        toast = msg
        toastKind = kind
        toastUntil = SystemClock.elapsedRealtime() + ms
    }

    fun goHome() { screen = Screen.HOME }

    /** نقاط دخول للاختبار الآلي (سكرين شوتس) */
    fun debugOpen(name: String) {
        when (name) {
            "lessons" -> screen = Screen.LESSONS
            "help" -> screen = Screen.HELP
            "garage" -> { garage.open(progress.fixed); screen = Screen.GARAGE }
            "ride" -> startLesson(0)
            "pull" -> startLesson(1)
            "shift" -> startLesson(3)
            "stop" -> startLesson(4)
            "free" -> startFree()
            "stall" -> { startLesson(1); clutch = 0f }
            "lesson1" -> startLesson(0)
            "lesson2" -> startLesson(1)
            "lesson3" -> startLesson(2)
            "lesson4" -> startLesson(3)
            "lesson5" -> startLesson(4)
            else -> screen = Screen.HOME
        }
    }

    fun debugJob(id: String) { garage.openJobById(id) }

    /** لقطة اختبار: بتبيّن التحكم وهو مشدود */
    fun debugPress(v: Int) {
        clutch = 0.55f
        throttle = 0.65f
        brake = 0.85f
        brakeTarget = 1f
        clutchPointer = 0
        throttlePointer = 1
        brakePointer = 2
    }

    fun debugUnlock(n: Int) {
        if (n > progress.unlocked) { progress.unlocked = min(lessons.size, n); saveProgress() }
    }

    private var dbgKmh = 0f

    fun debugSpeed(kmh: Float) {
        dbgKmh = kmh
        bike.speed = kmh / 3.6f
        val g = if (bike.gear == 0) 2 else bike.gear
        bike.rpm = min(9000f, max(1450f, bike.speed / Bike.WHEEL_C * 60f * Bike.RATIO[g]))
    }

    private fun dp(v: Float) = v * resources.displayMetrics.density
}
