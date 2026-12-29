package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import com.example.ui.PowerEngineApp
import com.example.ui.theme.PowerEngineTheme
import com.example.viewmodel.PowerEngineViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        val app = application as PowerEngineApplication
        val viewModel = ViewModelProvider(
            this,
            PowerEngineViewModel.Factory(app.container)
        )[PowerEngineViewModel::class.java]

        setContent {
            PowerEngineTheme {
                PowerEngineApp(viewModel = viewModel)
            }
        }
    }
}
