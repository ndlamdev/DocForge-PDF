package website.lamnd.docforgepdf

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import website.lamnd.docforgepdf.core.ui.navigation.NavigationScaffold
import website.lamnd.docforgepdf.core.ui.theme.DocForgePDFTheme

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
}
