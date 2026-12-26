package com.example.studymask

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.example.studymask.ui.StudyMaskScreen
import com.example.studymask.ui.theme.StudyMaskTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    /**
     * Incremented on every resume so Compose can re-read permissions after the
     * user returns from a system settings screen.
     */
    private val resumeTick = MutableStateFlow(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AutomationSettingsStore.init(applicationContext)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )

        setContent {
            val tick by resumeTick.collectAsState()
            StudyMaskTheme {
                StudyMaskScreen(resumeTick = tick)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick.value += 1
    }
}
