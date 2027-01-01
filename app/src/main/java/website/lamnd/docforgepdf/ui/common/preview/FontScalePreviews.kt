package website.lamnd.docforgepdf.ui.common.preview

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.unit.dp
import website.lamnd.docforgepdf.core.ui.navigation.NavRoute
import website.lamnd.docforgepdf.core.ui.navigation.RightDrawerMenu
import website.lamnd.docforgepdf.core.ui.theme.DocForgePDFTheme
import website.lamnd.docforgepdf.core.ui.theme.FeatureTheme
import website.lamnd.docforgepdf.ui.common.component.AppEmptyState
import website.lamnd.docforgepdf.ui.common.dialog.AppExportSuccessDialog
import website.lamnd.docforgepdf.ui.home.HomeScreen
import java.io.File

@PreviewFontScale
@Composable
private fun HomeScreenFontScalePreview() {
    DocForgePDFTheme {
        HomeScreen(
            onNavigate = {},
            onOpenDrawer = {},
            onOpenUserGuide = {}
        )
    }
}

@PreviewFontScale
@Composable
private fun RightDrawerFontScalePreview() {
    DocForgePDFTheme {
        RightDrawerMenu(
            isOpen = true,
            currentRoute = NavRoute.Home.route,
            onClose = {},
            onNavigate = {},
            onOpenUserGuide = {},
            onOpenAboutApp = {}
        )
    }
}

@PreviewFontScale
@Composable
private fun ConverterEmptyStateFontScalePreview() {
    DocForgePDFTheme {
        AppEmptyState(
            icon = Icons.Rounded.Transform,
            title = "Chọn ảnh hoặc tài liệu",
            description = "Hỗ trợ: JPG, PNG, WEBP, BMP, GIF, HEIC, DOCX, XLSX, PPTX, TXT, MD, CSV, HTML",
            buttonText = "Chọn tài liệu / Ảnh",
            onButtonClick = {},
            containerColor = FeatureTheme.Converter.containerColor(),
            onContainerColor = FeatureTheme.Converter.onContainerColor(),
            buttonColor = FeatureTheme.Converter.primary,
            secondaryAction = {
                OutlinedButton(
                    onClick = {},
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddPhotoAlternate,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Chọn nhanh hình ảnh",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        )
    }
}

@PreviewFontScale
@Composable
private fun ExportSuccessDialogFontScalePreview() {
    DocForgePDFTheme {
        AppExportSuccessDialog(
            show = true,
            pdfFile = File("/storage/emulated/0/DocForgePDF/sample.pdf"),
            fileName = "sample.pdf",
            pageCount = 12,
            fileSize = 204800L,
            onShare = {},
            openFile = {},
            onDone = {},
            onDismiss = {}
        )
    }
}
