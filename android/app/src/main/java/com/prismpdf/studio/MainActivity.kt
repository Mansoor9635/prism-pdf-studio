package com.prismpdf.studio

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.mutableStateOf
import com.prismpdf.studio.ui.PrismPdfRoot

data class IncomingSharePayload(
    val uris: List<Uri>,
    val mimeType: String
)

class MainActivity : ComponentActivity() {
    private val pendingShare = mutableStateOf<IncomingSharePayload?>(null)

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingShare.value = extractSharePayload(intent)

        setContent {
            val sizeClass = calculateWindowSizeClass(this)
            val isTablet = sizeClass.widthSizeClass != WindowWidthSizeClass.Compact
            PrismPdfRoot(
                isTabletWidth = isTablet,
                incomingShare = pendingShare.value,
                onIncomingShareConsumed = { pendingShare.value = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractSharePayload(intent)?.let { pendingShare.value = it }
    }

    private fun extractSharePayload(intent: Intent?): IncomingSharePayload? {
        if (intent == null) return null
        val mime = intent.type.orEmpty().lowercase()
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.data?.let {
                IncomingSharePayload(listOf(it), mime.ifBlank { "application/pdf" })
            }
            Intent.ACTION_SEND -> {
                val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                uri?.let { IncomingSharePayload(listOf(it), mime) }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                uris?.takeIf { it.isNotEmpty() }?.let { IncomingSharePayload(it, mime) }
            }
            else -> null
        }
    }
}
