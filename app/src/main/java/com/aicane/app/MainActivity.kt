package com.aicane.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.aicane.app.ble.CaneBleManager
import com.aicane.app.ble.CaneConnectionState
import com.aicane.app.service.CaneService
import kotlinx.coroutines.launch
import com.aicane.app.nav.NavGraph
import com.aicane.app.ui.theme.AiCaneTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @javax.inject.Inject lateinit var sos: CaneSos
    @javax.inject.Inject lateinit var ble: CaneBleManager

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermission()
        startCaneServiceWhenReady()
        setContent {
            AiCaneTheme {
                androidx.compose.runtime.CompositionLocalProvider(LocalCaneSos provides sos) {
                    NavGraph()
                    SosDialog(sos)
                }
            }
        }
    }

    /** 잠금 화면의 SOS · 연결 끊김 알림에 필요하다. */
    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    /** foreground service는 앱이 화면에 있을 때 시작해야 위치 타입을 쓸 수 있다. */
    private fun startCaneServiceWhenReady() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                ble.state.collect { state ->
                    if (state is CaneConnectionState.Ready) CaneService.start(this@MainActivity)
                }
            }
        }
    }
}
