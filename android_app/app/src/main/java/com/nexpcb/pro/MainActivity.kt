package com.nexpcb.pro

import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.os.StrictMode
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.nexpcb.pro.ui.DashboardScreen
import com.nexpcb.pro.ui.WorkspaceScreen
import com.nexpcb.pro.ui.theme.PocketTheme
import com.nexpcb.pro.util.PedLocalization

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PedLocalization.init(applicationContext)
        if ((applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectDiskReads()
                    .detectDiskWrites()
                    .detectNetwork()
                    .detectCustomSlowCalls()
                    .penaltyLog()
                    .build()
            )
            StrictMode.setVmPolicy(
                StrictMode.VmPolicy.Builder()
                    .detectLeakedClosableObjects()
                    .penaltyLog()
                    .build()
            )
        }
        enableEdgeToEdge()
        val windowInsetsController = WindowCompat.getInsetsController(window, window.decorView)
        windowInsetsController.isAppearanceLightStatusBars = false
        windowInsetsController.isAppearanceLightNavigationBars = false
        windowInsetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        setContent {
            PocketTheme {
                var currentProject by rememberSaveable { mutableStateOf<String?>(null) }

                LaunchedEffect(currentProject) {
                    if (currentProject != null) {
                        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        windowInsetsController.hide(WindowInsetsCompat.Type.systemBars())
                    } else {
                        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        windowInsetsController.show(WindowInsetsCompat.Type.systemBars())
                    }
                }

                if (currentProject == null) {
                    DashboardScreen(
                        onOpenProject = { projectName ->
                            currentProject = projectName
                        }
                    )
                } else {
                    WorkspaceScreen(
                        projectName = currentProject!!,
                        onClose = {
                            currentProject = null
                        }
                    )
                }
            }
        }
    }
}