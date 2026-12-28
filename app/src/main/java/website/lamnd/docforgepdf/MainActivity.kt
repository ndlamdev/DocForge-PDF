package website.lamnd.docforgepdf

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.flow.MutableStateFlow
import website.lamnd.docforgepdf.core.ui.navigation.NavigationScaffold
import website.lamnd.docforgepdf.core.ui.theme.DocForgePDFTheme
import website.lamnd.docforgepdf.core.ui.theme.ThemeState
import website.lamnd.docforgepdf.ui.reader.ReaderScreen
import website.lamnd.docforgepdf.utils.helper.FileHelper

class MainActivity : ComponentActivity() {
    private data class ExternalPdfRequest(val uri: Uri, val token: Long)

    private val _externalPdf = MutableStateFlow<ExternalPdfRequest?>(null)
    private var requestToken = 0L
    private var hasPromptedAllFilesAccess = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PDFBoxResourceLoader.init(applicationContext)
        enableEdgeToEdge()

        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        } else {
            hasPromptedAllFilesAccess = savedInstanceState.getBoolean(KEY_PROMPTED_STORAGE, false)
            requestToken = savedInstanceState.getLong(KEY_REQUEST_TOKEN, 0L)
            savedInstanceState.getString(KEY_EXTERNAL_PDF_URI)?.let { savedUri ->
                _externalPdf.value = ExternalPdfRequest(savedUri.toUri(), requestToken)
            }
        }

        setContent {
            val externalPdf by _externalPdf.collectAsState()

            DocForgePDFTheme(themeMode = ThemeState.themeMode) {
                val request = externalPdf
                if (request != null) {
                    ReaderScreen(
                        initialUri = request.uri,
                        reloadKey = request.token,
                        onBack = {
                            _externalPdf.value = null
                            finish()
                        },
                        onOpenDrawer = {
                            _externalPdf.value = null
                        },
                        isReadOnlyMode = true
                    )
                } else {
                    NavigationScaffold()
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_PROMPTED_STORAGE, hasPromptedAllFilesAccess)
        outState.putLong(KEY_REQUEST_TOKEN, requestToken)
        _externalPdf.value?.uri?.let { uri ->
            outState.putString(KEY_EXTERNAL_PDF_URI, uri.toString())
        }
    }

    override fun onResume() {
        super.onResume()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (Environment.isExternalStorageManager()) {
                FileHelper.getDocForgeOutputDir()
            } else if (_externalPdf.value == null && !hasPromptedAllFilesAccess) {
                hasPromptedAllFilesAccess = true
                requestAllFilesAccessSafely()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)

        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val uri = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data ?: intent.firstClipDataUri()
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(
                intent,
                Intent.EXTRA_STREAM,
                Uri::class.java
            ) ?: intent.firstClipDataUri()
            else -> null
        } ?: return

        _externalPdf.value = ExternalPdfRequest(uri, ++requestToken)
    }

    private fun Intent.firstClipDataUri(): Uri? =
        clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri

    private fun requestAllFilesAccessSafely() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        try {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    "package:${applicationContext.packageName}".toUri()
                )
            )
        } catch (_: ActivityNotFoundException) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            } catch (_: Exception) {
                // Restricted OEM / Android Go devices may not expose this settings screen.
            }
        }
    }

    companion object {
        private const val KEY_EXTERNAL_PDF_URI = "external_pdf_uri"
        private const val KEY_REQUEST_TOKEN = "external_pdf_request_token"
        private const val KEY_PROMPTED_STORAGE = "prompted_all_files_access"
    }
}
