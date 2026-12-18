package com.invitesouq.moto

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * فيزياء موتوسيكل ١٢٥: موتور، دبرياج، غيارات، بنزين.
 * كل حاجة بالوحدات الحقيقية (لفة/دقيقة، متر/ثانية).
 */
class Bike {

    companion object {
        const val IDLE = 1400f
        const val MAXRPM = 9800f
        const val STALL_RPM = 980f
        val RATIO = floatArrayOf(0f, 27.5f, 19.0f, 14.4f, 11.6f, 9.6f) // لفات الموتور لكل لفة عجلة
        const val WHEEL_C = 1.83f   // محيط العجلة (متر)
        const val MASS = 185f       // كجم مع الراكب
    }

    var rpm = 0f
    var speed = 0f          // م/ث
    var gear = 0            // 0 = N
    var engineOn = false
    var throttle = 0f
    var clutch = 0f         // ١ = مسحوب بالكامل (مفصول)
    var brake = 0f
    var lean = 0f
    var dist = 0f
    var posX = 0f
    var heading = 0f
    var stalled = false
    var cranking = 0f
    var wheelRpm = 0f
    var lockedRpm = 0f
    var clutchEngage = 1f
    var accel = 0f

    val events = ArrayList<Ev>()
    fun takeEvents(): List<Ev> { val e = ArrayList(events); events.clear(); return e }

    data class Ev(val type: String, val reason: String = "")

    fun reset() {
        rpm = 0f; speed = 0f; gear = 0; engineOn = false
        throttle = 0f; clutch = 0f; brake = 0f; lean = 0f
        dist = 0f; posX = 0f; heading = 0f; stalled = false
        cranking = 0f; wheelRpm = 0f; lockedRpm = 0f; clutchEngage = 1f; accel = 0f
        events.clear()
    }

    private fun torqueAt(r: Float): Float = when {
        r < 900f -> 3.2f
        r < 2200f -> 4.0f + (r - 900f) / 1300f * 2.4f
        r < 6200f -> 6.4f + (r - 2200f) / 4000f * 2.8f
        r < 8800f -> 9.2f - (r - 6200f) / 2600f * 1.9f
        else -> max(2.2f, 7.3f - (r - 8800f) / 1000f * 4.2f)
    }

    fun shiftUp() {
        if (gear >= 5) { events.add(Ev("deny", "أعلى غيار")); return }
        applyShift(gear + 1)
    }

    fun shiftDown() {
        if (gear <= 0) { events.add(Ev("deny", "أول غيار")); return }
        applyShift(gear - 1)
    }

    private fun applyShift(g: Int) {
        val hasClutch = clutch > 0.5f
        gear = g
        if (!engineOn) { events.add(Ev("shift", "silent")); return }
        if (hasClutch) {
            events.add(Ev("shift", "ok"))
            val target = speed / WHEEL_C * 60f * RATIO[g]
            if (g > 0 && target > rpm + 700f) rpm = min(MAXRPM, target)
        } else {
            events.add(Ev("shift", "grind"))
            rpm = max(500f, rpm - 420f)
            val target = if (g == 0) IDLE else speed / WHEEL_C * 60f * RATIO[g]
            if (g != 0 && target < STALL_RPM) stall("بدّلت من غير دبرياج والغيار عالي على السرعة")
        }
    }

    fun stall(reason: String) {
        if (!engineOn) return
        engineOn = false
        stalled = true
        rpm = 0f
        events.add(Ev("stall", reason))
    }

    fun pressStart() {
        if (engineOn) { events.add(Ev("deny", "الموتور شغال")); return }
        val canCrank = gear == 0 || clutch > 0.65f
        cranking = 0.001f
        events.add(Ev("crank", if (canCrank) "ok" else "gear"))
        if (!canCrank) {
            speed = max(speed, 0.7f)
            stalled = true
            events.add(Ev("lurch"))
        }
    }

    fun releaseStart() { cranking = 0f }

    fun update(dt0: Float, inThrottle: Float, inClutch: Float, inBrake: Float, inLean: Float) {
        val dt = min(dt0, 0.05f)
        throttle = inThrottle; clutch = inClutch; brake = inBrake; lean = inLean

        val ratio = RATIO[gear]
        wheelRpm = speed / WHEEL_C * 60f
        lockedRpm = if (gear == 0) 0f else wheelRpm * ratio
        clutchEngage = 1f - clutch

        if (cranking > 0f) {
            cranking += dt
            val canCrank = gear == 0 || clutch > 0.65f
            if (cranking > 0.55f && canCrank && !engineOn) {
                engineOn = true
                stalled = false
                rpm = 1500f
                cranking = 0f
                events.add(Ev("fire"))
            } else if (cranking > 2.2f) {
                cranking = 0f
                events.add(Ev("crankfail"))
            }
        }

        if (engineOn) {
            val freeTarget = IDLE + throttle * (MAXRPM - IDLE) * 0.98f
            when {
                gear == 0 || clutchEngage < 0.03f -> {
                    val rate = if (freeTarget > rpm) 7.5f else 4.6f
                    rpm += (freeTarget - rpm) * min(1f, dt * rate)
                }
                clutchEngage < 0.93f -> {
                    val blended = freeTarget * (1f - clutchEngage) + max(lockedRpm, 0f) * clutchEngage
                    rpm += (blended - rpm) * min(1f, dt * 9f)
                    if (rpm < 700f) stall("سِبت الدبرياج بسرعة والموتور لسه مشدش")
                }
                else -> {
                    if (lockedRpm < STALL_RPM) {
                        rpm = max(0f, lockedRpm)
                        stall("سِبت الدبرياج مرة واحدة على غيار والمكنة واقفة")
                    } else {
                        rpm += (lockedRpm - rpm) * min(1f, dt * 12f)
                        if (rpm > MAXRPM + 200f) { rpm = MAXRPM; events.add(Ev("redline")) }
                    }
                }
            }
        } else {
            rpm = max(0f, rpm - dt * 5200f)
        }

        var force = 0f
        if (engineOn && gear != 0 && clutchEngage >= 0.03f) {
            val slip = max(0f, rpm - lockedRpm)
            val grip = min(1f, 0.35f + slip / 1400f)
            val eff = if (clutchEngage >= 0.93f) 1f else clutchEngage * grip
            var tq = torqueAt(rpm) * (0.06f + throttle * 0.94f)
            if (throttle < 0.06f && clutchEngage >= 0.93f) tq = -2.4f * min(1f, rpm / 3000f)
            force = tq * ratio * 0.9f / 0.29f * eff
        }

        val drag = 0.185f * speed * speed
        val roll = if (speed > 0.05f) 36f else 0f
        val brakeForce = 1450f * brake
        val res = drag + roll + brakeForce
        var a = (force - res * (if (speed > 0f) 1f else -1f)) / MASS
        if (speed <= 0.02f && a < 0f) a = 0f
        accel = a
        speed = max(0f, speed + a * dt)
        if (speed > 34f) speed = 34f

        wheelRpm = speed / WHEEL_C * 60f
        lockedRpm = if (gear == 0) 0f else wheelRpm * ratio

        if (engineOn && gear != 0 && clutchEngage > 0.85f && speed < 0.35f && lockedRpm < STALL_RPM) {
            stall("فرملت لحد ما وقفت والدبرياج سايب")
        }

        posX += lean * 2.2f * dt * min(1f, speed / 6f)
        posX = max(-14f, min(14f, posX))
        heading = lean * 0.055f
        dist += speed * dt
        if (abs(posX) > 3.3f && speed > 1f) speed = max(0f, speed - 2.6f * dt)
    }

    fun kmh(): Float = speed * 3.6f
    fun gearLabel(): String = if (gear == 0) "N" else Fmt.num(gear)
}

object Fmt {
    private val AR = charArrayOf('٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩')
    fun num(n: Int): String {
        val s = n.toString()
        val sb = StringBuilder()
        for (c in s) {
            if (c in '0'..'9') sb.append(AR[c - '0']) else sb.append(c)
        }
        return sb.toString()
    }
}
