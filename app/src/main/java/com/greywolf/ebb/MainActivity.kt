package com.greywolf.ebb

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.greywolf.ebb.ui.Deeplink
import com.greywolf.ebb.ui.EbbRoot
import com.greywolf.ebb.ui.EbbViewModel
import com.greywolf.ebb.ui.theme.EbbTheme

class MainActivity : ComponentActivity() {
    private val vm: EbbViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge(SystemBarStyle.dark(0x00000000), SystemBarStyle.dark(0x00000000))
        super.onCreate(savedInstanceState)
        handle(intent)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        setContent { EbbTheme { EbbRoot(vm) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) { i?.getStringExtra("route")?.let { Deeplink.route.value = it } }

    override fun onResume() {
        super.onResume()
        vm.onResume()
    }
}
