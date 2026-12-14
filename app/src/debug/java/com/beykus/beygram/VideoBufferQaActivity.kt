package com.beykus.beygram

import android.os.Bundle
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.ComponentActivity
import java.util.concurrent.CountDownLatch

/** QA branch only: a real, visible video output without entering a chat or signing in. */
class VideoBufferQaActivity : ComponentActivity() {
    val surfaceReady = CountDownLatch(1)
    @Volatile var output: Surface? = null
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val view = SurfaceView(this)
        view.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                output = holder.surface
                surfaceReady.countDown()
            }
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
            override fun surfaceDestroyed(holder: SurfaceHolder) { output = null }
        })
        setContentView(view)
    }
}
