package dev.dariondong.railtrail

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.dariondong.railtrail.ui.RailTrailSplash
import dev.dariondong.railtrail.ui.RailwayViewModel
import dev.dariondong.railtrail.ui.RootScreen
import dev.dariondong.railtrail.ui.RpTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: RailwayViewModel = viewModel()
            var showSplash by rememberSaveable { mutableStateOf(true) }
            LaunchedEffect(showSplash, vm.theme) {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                val lightIcons = !showSplash && vm.theme == RpTheme.LIGHT
                controller.isAppearanceLightStatusBars = lightIcons
                controller.isAppearanceLightNavigationBars = lightIcons
            }
            val base = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(base.density, fontScale = vm.fontScale)
            ) {
                Box(Modifier.fillMaxSize()) {
                    RootScreen(vm)
                    AnimatedVisibility(
                        visible = showSplash,
                        exit = fadeOut(tween(420)),
                    ) {
                        RailTrailSplash(onFinished = { showSplash = false })
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        SubscriptionNotifier.refresh(this)
    }
}
