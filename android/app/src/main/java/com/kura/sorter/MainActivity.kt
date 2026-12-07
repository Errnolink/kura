package com.kura.sorter

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import com.kura.sorter.ui.KuraApp
import com.kura.sorter.ui.KuraViewModel
import com.kura.sorter.ui.theme.KuraTheme

class MainActivity : FragmentActivity() {

    private val vm: KuraViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        window.isNavigationBarContrastEnforced = false
        requestHighestRefreshRate()
        setContent {
            val settings by vm.settings.collectAsState()
            KuraTheme(variant = settings.uiVariant) {
                KuraApp(vm = vm)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        startService(Intent(this, TaskRemovalService::class.java))
    }

    override fun onResume() {
        super.onResume()
        vm.refreshSystemHealth()
        vm.syncExistingKuraFiles()
    }

    private fun requestHighestRefreshRate() {
        val display = display ?: return
        val current = display.mode
        val best = display.supportedModes
            .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
            .maxByOrNull { it.refreshRate } ?: return
        window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            vm.setEcchiUnlocked(false)
        }
    }
}
