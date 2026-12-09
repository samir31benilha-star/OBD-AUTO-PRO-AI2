package com.obdautopro.ai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.obdautopro.ai.navigation.ObdMainApp
import com.obdautopro.ai.services.ObdAppContainer
import com.obdautopro.ai.ui.theme.ObdAutoProAiTheme

class MainActivity : ComponentActivity() {

    private lateinit var appContainer: ObdAppContainer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        appContainer = ObdAppContainer(applicationContext)

        setContent {
            ObdAutoProAiTheme {
                ObdMainApp(container = appContainer)
            }
        }
    }

    override fun onDestroy() {
        if (isFinishing) {
            appContainer.connectionManager.disconnect()
        }
        super.onDestroy()
    }
}
