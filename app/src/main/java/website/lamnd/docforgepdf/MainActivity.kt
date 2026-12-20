package website.lamnd.docforgepdf

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.net.toUri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import website.lamnd.docforgepdf.core.ui.navigation.NavigationScaffold
import website.lamnd.docforgepdf.core.ui.theme.DocForgePDFTheme
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PDFBoxResourceLoader.init(applicationContext)
        enableEdgeToEdge()
        setContent {
            DocForgePDFTheme {
                NavigationScaffold()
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

            val root = Environment.getExternalStorageDirectory()

            val appFolder = File(root, "DocForgePDF")

            if (!appFolder.exists()) {
                appFolder.mkdirs()
            }
        }
    }
}
