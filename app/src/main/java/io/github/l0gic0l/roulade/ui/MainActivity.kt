package io.github.l0gic0l.roulade.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import io.github.l0gic0l.roulade.ui.motion.AnimationSpeed
import io.github.l0gic0l.roulade.work.Workshop
import io.github.l0gic0l.roulade.work.WorkshopService

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AnimationSpeed.refresh(this)
        // The same recomposer setContent would make, except that animations run at the app's own speed.
        val recomposer = window.decorView.createLifecycleAwareWindowRecomposer(AnimationSpeed, lifecycle)
        setContent(parent = recomposer) { RouladeApp() }
    }

    override fun onStart() {
        super.onStart()
        AnimationSpeed.refresh(this)
        Workshop.watched = true
        WorkshopService.forget(this)
    }

    override fun onStop() {
        super.onStop()
        Workshop.watched = false
    }
}
