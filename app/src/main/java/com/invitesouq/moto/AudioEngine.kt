package com.invitesouq.moto

import android.content.Context
import android.media.AudioFormat
import android.media.SoundPool
import java.io.File
import android.media.AudioManager
import android.media.AudioTrack
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/**
 * صوت الموتور: تسجيل حقيقي لموتوسيكل (Yamaha RX-100، CC BY-SA 4.0) بيلف في لوب
 * وسرعته بتتغير مع اللفات، وفوقه المارش والخبطات المتولّدة بـ AudioTrack.
 */
class AudioEngine {

    @Volatile var rpm = 0f
    @Volatile var throttle = 0f
    @Volatile var speed = 0f
    @Volatile var engineOn = false
    @Volatile var cranking = false
    @Volatile var muted = false

    private val sr = 44100
    private var track: AudioTrack? = null
    private var running = false
    private var worker: Thread? = null

    private var phase = 0f
    private var subPhase = 0f
    private var lp1 = 0f
    private var lp2 = 0f
    private var noiseEnv = 0f
    private var crankPhase = 0f
    private var fxPhase = 0f
    private var fxAmp = 0f
    private var fxFreq = 90f
    private var lastPhase = 0f

    private var pool: SoundPool? = null
    private var loopId = 0
    private var loopStream = 0
    private var loopReady = false
    private var loopPlaying = false
    private var synthMix = 1f

    /** يحمّل تسجيل الموتور الحقيقي من assets (مرة واحدة) */
    fun loadEngineLoop(ctx: Context) {
        if (pool != null) return
        try {
            val f = File(ctx.cacheDir, "engine.ogg")
            if (!f.exists() || f.length() < 1000L) {
                ctx.assets.open("engine.ogg").use { input ->
                    f.outputStream().use { out -> input.copyTo(out) }
                }
            }
            val sp = SoundPool(2, android.media.AudioManager.STREAM_MUSIC, 0)
            sp.setOnLoadCompleteListener { _, _, status ->
                if (status == 0) { loopReady = true; synthMix = 0f }
            }
            loopId = sp.load(f.absolutePath, 1)
            pool = sp
        } catch (e: Throwable) {
            pool = null
            loopReady = false
            synthMix = 1f
        }
    }

    private fun updateLoop() {
        val sp = pool ?: return
        if (!loopReady) return
        if (engineOn && !muted) {
            val rate = (0.55f + min(1f, rpm / 9000f) * 1.15f).coerceIn(0.5f, 2.0f)
            val vol = (0.30f + throttle * 0.55f + min(0.15f, rpm / 40000f)).coerceIn(0f, 1f)
            if (!loopPlaying) {
                loopStream = sp.play(loopId, vol, vol, 1, -1, rate)
                loopPlaying = true
            } else {
                sp.setRate(loopStream, rate)
                sp.setVolume(loopStream, vol, vol)
            }
        } else if (loopPlaying) {
            sp.stop(loopStream)
            loopPlaying = false
        }
    }

    fun start() {
        if (running) return
        val minBuf = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val bufSize = max(minBuf, 4096)
        try {
            @Suppress("DEPRECATION")
            val t = AudioTrack(
                AudioManager.STREAM_MUSIC, sr,
                AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                bufSize, AudioTrack.MODE_STREAM
            )
            t.play()
            track = t
        } catch (e: Throwable) {
            track = null
            return
        }
        running = true
        worker = thread(name = "moto-audio", isDaemon = true) {
            val n = 1024
            val buf = ShortArray(n)
            while (running) {
                try { updateLoop() } catch (e: Throwable) { }
                fill(buf, n)
                try { track?.write(buf, 0, n) } catch (e: Throwable) { }
            }
        }
    }

    fun stop() {
        running = false
        try { pool?.autoPause() } catch (e: Throwable) { }
        loopPlaying = false
        try { worker?.join(300) } catch (e: Throwable) { }
        try { track?.stop(); track?.release() } catch (e: Throwable) { }
        track = null
    }

    fun clunk(power: Float) {
        fxAmp = max(fxAmp, 0.45f * power)
        fxFreq = 95f
    }

    fun tick() {
        fxAmp = max(fxAmp, 0.12f)
        fxFreq = 2200f
    }

    private fun fill(out: ShortArray, n: Int) {
        val rnd = Random(System.nanoTime())
        val eng = if (engineOn) 1f else 0f
        val thr = throttle
        val sp = speed
        val firing = max(2f, rpm / 120f)
        val amp = eng * (0.30f + thr * 0.45f + min(0.2f, rpm / 30000f)) * synthMix
        val fc = 260f + rpm * 0.10f + thr * 900f
        val k = (1.0 - exp(-2.0 * PI * fc / sr)).toFloat()
        val crankAmp = if (cranking) 0.16f else 0f
        val windAmp = min(0.10f, sp * sp * 0.00016f)
        val tyreAmp = min(0.05f, sp * 0.0035f)

        for (i in 0 until n) {
            lastPhase = phase
            phase += firing / sr
            if (phase >= 1f) { phase -= 1f; noiseEnv = 1f }
            subPhase += (firing * 0.5f) / sr
            if (subPhase >= 1f) subPhase -= 1f

            val e = exp((-phase * 4.2f).toDouble()).toFloat()
            val w = (sin((phase * 2.0 * PI).toFloat()) * 0.55f +
                    sin((phase * 4.0 * PI).toFloat()) * 0.30f +
                    sin((phase * 6.0 * PI).toFloat()) * 0.16f) * e

            val noise = (rnd.nextFloat() * 2f - 1f)
            val burst = noise * noiseEnv * 0.35f
            noiseEnv *= 0.9955f

            var s = (w * 1.15f + burst) * amp
            s += sin((subPhase * 2.0 * PI).toFloat()) * 0.12f * amp

            // مارش
            if (crankAmp > 0f) {
                crankPhase += 46f / sr
                if (crankPhase >= 1f) crankPhase -= 1f
                val cw = (crankPhase * 2f - 1f) * 0.5f + noise * 0.35f
                s += cw * crankAmp
            }

            // هوا وكاوتش
            val n2 = rnd.nextFloat() * 2f - 1f
            lp2 += (n2 - lp2) * 0.08f
            s += lp2 * (windAmp + tyreAmp)

            // خبطات (غيار/فرامل/إبطال)
            if (fxAmp > 0.0005f) {
                fxPhase += fxFreq / sr
                if (fxPhase >= 1f) fxPhase -= 1f
                s += sin((fxPhase * 2.0 * PI).toFloat()) * fxAmp
                s += (rnd.nextFloat() * 2f - 1f) * fxAmp * 0.35f
                fxAmp *= 0.9993f
            }

            s = tanh(s * 1.9f)
            lp1 += (s - lp1) * k
            var v = lp1 * 0.85f
            if (muted) v = 0f
            v = max(-1f, min(1f, v))
            out[i] = (v * 22000f).toInt().toShort()
        }
    }
}
