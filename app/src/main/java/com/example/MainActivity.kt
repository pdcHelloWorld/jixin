package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.OrdersScreen
import com.example.ui.theme.YouxinOrdersTheme
import com.example.viewmodel.OrderViewModel
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        clearStaleWebViewVariationsSeed()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            YouxinOrdersTheme {
                val orderViewModel: OrderViewModel = viewModel()
                OrdersScreen(viewModel = orderViewModel)
            }
        }
    }

    /**
     * Removes stale/empty local Chromium variations_seed files before WebView starts so
     * emulator runs do not reload an unsigned placeholder seed from app_webview/.
     */
    private fun clearStaleWebViewVariationsSeed() {
        runCatching {
            val baseDir = applicationInfo.dataDir?.let { File(it) } ?: filesDir.parentFile ?: return
            baseDir.listFiles { file ->
                file.isDirectory && file.name.startsWith("app_webview")
            }?.forEach { webViewDir ->
                listOf("variations_seed", "variations_seed_new").forEach { name ->
                    val seedFile = File(webViewDir, name)
                    if (seedFile.exists() && seedFile.isFile) {
                        seedFile.delete()
                    }
                }
            }
        }
    }
}
