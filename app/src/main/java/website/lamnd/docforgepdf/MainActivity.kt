package website.lamnd.docforgepdf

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
import androidx.core.net.toUri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import website.lamnd.docforgepdf.core.ui.navigation.NavigationScaffold
import website.lamnd.docforgepdf.core.ui.theme.DocForgePDFTheme
import website.lamnd.docforgepdf.core.ui.theme.ThemeState
import website.lamnd.docforgepdf.ui.reader.ReaderScreen
import website.lamnd.docforgepdf.utils.helper.FileHelper

class MainActivity : ComponentActivity() {
    private val _pdfUri = MutableStateFlow<Uri?>(null)
    val pdfUri = _pdfUri.asStateFlow()


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PDFBoxResourceLoader.init(applicationContext)
        enableEdgeToEdge()

        handleIncomingIntent(intent)

        setContent {
            val uri by pdfUri.collectAsState()

            DocForgePDFTheme(themeMode = ThemeState.themeMode) {
                if (uri != null) {
                    ReaderScreen(
                        initialUri = uri,
                        onBack = {
                            _pdfUri.value = null
                        },
                        onOpenDrawer = {
                            _pdfUri.value = null
                        }
                    )
                } else {
                    NavigationScaffold()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    "package:${applicationContext.packageName}".toUri()
                )

                startActivity(intent)
            }

            FileHelper.getDocForgeOutputDir()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)

        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val pdfUri = intent.data ?: return

            _pdfUri.value = pdfUri
        }
    }
}
