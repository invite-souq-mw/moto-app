package com.invitesouq.moto

import android.app.Activity
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.View
import android.view.WindowManager

class MainActivity : Activity() {

    private lateinit var view: GameView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        view = GameView(this)
        setContentView(view)
        view.loadTexture()
        goImmersive()
        val target = intent?.getStringExtra("screen")
        if (target != null) {
            val job = intent?.getStringExtra("job")
            val kmh = intent?.getIntExtra("kmh", -1) ?: -1
            val unlock = intent?.getIntExtra("unlock", -1) ?: -1
            val press = intent?.getIntExtra("press", -1) ?: -1
            view.postDelayed({
                if (unlock >= 0) view.debugUnlock(unlock)
                view.debugOpen(target)
                if (kmh > 0) view.postDelayed({ view.debugSpeed(kmh.toFloat()) }, 400)
                if (job != null) view.postDelayed({ view.debugJob(job) }, 600)
                if (press > 0) view.postDelayed({ view.debugPress(press) }, 700)
            }, 900)
        }
        view.postDelayed({ view.startAudio() }, 300)
    }

    override fun onResume() {
        super.onResume()
        goImmersive()
        if (this::view.isInitialized) view.post { view.startAudio() }
    }

    override fun onPause() {
        super.onPause()
        if (this::view.isInitialized) view.stopAudio()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) goImmersive()
    }

    @Suppress("DEPRECATION")
    private fun goImmersive() {
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                or View.SYSTEM_UI_FLAG_FULLSCREEN
                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            )
    }
}
