package com.otium.zoet

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import coil.imageLoader
import com.krmzi.app.RustApi
import com.otium.zoet.ui.ZoetAppShell
import com.otium.zoet.ui.ZoetViewModel
import com.otium.zoet.ui.theme.ZoetTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val viewModel: ZoetViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                ZoetTheme {
                    ZoetAppShell(viewModel = viewModel)
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            runCatching { imageLoader.memoryCache?.trimMemory(level) }
        }
        if (level >= TRIM_MEMORY_BACKGROUND) {
            runCatching { imageLoader.memoryCache?.clear() }
            lifecycleScope.launch(Dispatchers.IO) {
                runCatching { RustApi.trimMemory() }
            }
        }
    }
}
