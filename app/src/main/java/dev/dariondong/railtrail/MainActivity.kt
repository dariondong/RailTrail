package dev.dariondong.railtrail

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.dariondong.railtrail.ui.RailwayViewModel
import dev.dariondong.railtrail.ui.RootScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: RailwayViewModel = viewModel()
            RootScreen(vm)
        }
    }

    override fun onStart() {
        super.onStart()
        SubscriptionNotifier.refresh(this)
    }
}
