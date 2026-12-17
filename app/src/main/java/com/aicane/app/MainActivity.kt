package com.aicane.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.aicane.app.nav.NavGraph
import com.aicane.app.ui.theme.AiCaneTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @javax.inject.Inject lateinit var sos: CaneSos

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        sos.watch(this)
        setContent {
            AiCaneTheme {
                androidx.compose.runtime.CompositionLocalProvider(LocalCaneSos provides sos) {
                    NavGraph()
                    SosDialog(sos)
                }
            }
        }
    }
}
