package com.aimobilecoders.smarttaskagent

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import com.aimobilecoders.smarttaskagent.ui.TaskAgentScreen
import com.aimobilecoders.smarttaskagent.ui.theme.SmartTaskAgentTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // The header is a dark violet gradient, so use light (white) status-bar icons.
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = false
        setContent {
            SmartTaskAgentTheme {
                // The ViewModel is scoped to this Activity; the agent loop runs in
                // viewModelScope and is cancelled automatically when we leave.
                TaskAgentScreen()
            }
        }
    }
}
