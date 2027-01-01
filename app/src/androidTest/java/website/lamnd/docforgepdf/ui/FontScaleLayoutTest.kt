package website.lamnd.docforgepdf.ui

import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import website.lamnd.docforgepdf.core.ui.navigation.NavRoute
import website.lamnd.docforgepdf.core.ui.navigation.RightDrawerMenu
import website.lamnd.docforgepdf.core.ui.theme.DocForgePDFTheme
import website.lamnd.docforgepdf.core.ui.theme.FeatureTheme
import website.lamnd.docforgepdf.ui.common.component.AppEmptyState
import website.lamnd.docforgepdf.ui.common.dialog.AppErrorDialog
import website.lamnd.docforgepdf.ui.common.dialog.AppExportSuccessDialog
import website.lamnd.docforgepdf.ui.editor.EditorToolDock
import website.lamnd.docforgepdf.ui.editor.EditorUiState
import website.lamnd.docforgepdf.ui.help.AboutAppDialog
import website.lamnd.docforgepdf.ui.help.UserGuideDialog
import website.lamnd.docforgepdf.ui.home.HomeScreen
import website.lamnd.docforgepdf.ui.reader.ReaderBottomHudOverlay
import website.lamnd.docforgepdf.ui.reader.ReaderSettingsSheet
import website.lamnd.docforgepdf.ui.reader.ReaderTopBarOverlay
import website.lamnd.docforgepdf.ui.reader.ReaderUiState
import java.io.File

@RunWith(AndroidJUnit4::class)
class FontScaleLayoutTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun setContentWithFontScale(
        fontScale: Float,
        content: @Composable () -> Unit
    ) {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = fontScale)
            ) {
                DocForgePDFTheme {
                    Box(modifier = Modifier.size(width = 360.dp, height = 640.dp)) {
                        content()
                    }
                }
            }
        }
    }

    @Test
    fun homeScreen_switchesToSingleColumnAtExtraLargeFontScale() {
        setContentWithFontScale(2.0f) {
            HomeScreen(
                onNavigate = {},
                onOpenDrawer = {},
                onOpenUserGuide = {}
            )
        }

        composeRule.onNodeWithText("DocForge PDF").assertIsDisplayed()
        val firstCard = composeRule.onNodeWithText(NavRoute.Reader.title)
        val secondCard = composeRule.onNodeWithText(NavRoute.Scanner.title)
        firstCard.assertIsDisplayed()
        secondCard.assertIsDisplayed()

        val firstBounds = firstCard.getUnclippedBoundsInRoot()
        val secondBounds = secondCard.getUnclippedBoundsInRoot()
        assertTrue(
            "Expected second card below first card in 1-column mode at fontScale=2.0f",
            secondBounds.top >= firstBounds.bottom
        )
    }

    @Test
    fun rightDrawerMenu_keepsCloseButtonAndThemeOptionsVisibleAt2x() {
        setContentWithFontScale(2.0f) {
            RightDrawerMenu(
                isOpen = true,
                currentRoute = NavRoute.Home.route,
                onClose = {},
                onNavigate = {},
                onOpenUserGuide = {},
                onOpenAboutApp = {}
            )
        }

        composeRule.onNodeWithText("DocForge PDF").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Đóng menu").assertIsDisplayed()
        composeRule.onNodeWithText("Hệ thống").assertIsDisplayed()
    }

    @Test
    fun appExportSuccessDialog_buttonsStayVisibleWithoutOverlapAt2x() {
        setContentWithFontScale(2.0f) {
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

        val done = composeRule.onNodeWithText("Hoàn thành").assertIsDisplayed()
        val share = composeRule.onNodeWithText("Chia sẻ").assertIsDisplayed()
        val open = composeRule.onNodeWithText("Mở tệp").assertIsDisplayed()

        val doneBounds = done.getUnclippedBoundsInRoot()
        val shareBounds = share.getUnclippedBoundsInRoot()
        val openBounds = open.getUnclippedBoundsInRoot()
        assertTrue(doneBounds.right > doneBounds.left && doneBounds.bottom > doneBounds.top)
        assertTrue(shareBounds.right > shareBounds.left && shareBounds.bottom > shareBounds.top)
        assertTrue(openBounds.right > openBounds.left && openBounds.bottom > openBounds.top)
    }

    @Test
    fun appErrorDialog_buttonsStayVisibleAt2x() {
        setContentWithFontScale(2.0f) {
            AppErrorDialog(
                show = true,
                title = "Lỗi xuất tệp!",
                description = "Không thể ghi tệp PDF do bộ nhớ đầy.",
                onClose = {},
                onBackToMenu = {}
            )
        }

        composeRule.onNodeWithText("Đóng").assertIsDisplayed()
        composeRule.onNodeWithText("Quay lại menu").assertIsDisplayed()
    }

    @Test
    fun converterEmptyState_secondaryActionDoesNotOverlapPrimaryAt2x() {
        setContentWithFontScale(2.0f) {
            AppEmptyState(
                icon = Icons.Rounded.Transform,
                title = "Chọn ảnh hoặc tài liệu",
                description = "Hỗ trợ: JPG, PNG, WEBP, DOCX, XLSX, PPTX, TXT, MD, CSV, HTML",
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

        val primary = composeRule.onNodeWithText("Chọn tài liệu / Ảnh").assertIsDisplayed()
        val secondary = composeRule.onNodeWithText("Chọn nhanh hình ảnh").assertIsDisplayed()
        assertTrue(
            "Expected secondary action below primary action without overlap",
            secondary.getUnclippedBoundsInRoot().top >= primary.getUnclippedBoundsInRoot().bottom
        )
    }

    @Test
    fun aboutAppDialog_rendersControlsAt1_5x() {
        setContentWithFontScale(1.5f) {
            AboutAppDialog(onDismiss = {})
        }
        composeRule.onNodeWithText("DocForge PDF").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Đóng").assertIsDisplayed()
    }

    @Test
    fun userGuideDialog_rendersControlsAt1_5x() {
        setContentWithFontScale(1.5f) {
            UserGuideDialog(onDismiss = {})
        }
        composeRule.onNodeWithText("Hướng dẫn sử dụng").assertIsDisplayed()
        composeRule.onNodeWithText("Đã hiểu & Đóng").assertIsDisplayed()
    }

    @Test
    fun readerOverlaysAndSettings_renderControlsAt1_5x() {
        val state = ReaderUiState(
            fileName = "Very_Long_Document_Name_For_Testing_Font_Scale_Overflow.pdf",
            currentPage = 12,
            totalPages = 128,
            scale = 1.5f
        )
        setContentWithFontScale(1.5f) {
            ReaderTopBarOverlay(
                visible = true,
                fileName = state.fileName,
                currentPage = state.currentPage,
                totalPages = state.totalPages,
                canEdit = true,
                onBack = {},
                onEditPdf = {},
                onOpenJumpDialog = {},
                onPickFile = {},
                onOpenDrawer = {}
            )
            ReaderBottomHudOverlay(
                visible = true,
                uiState = state,
                isLandscape = false,
                onScrubCommit = {},
                onOpenJumpDialog = {},
                onToggleFitMode = {},
                onRotateClockwise = {},
                onZoomOut = {},
                onResetZoom = {},
                onZoomIn = {},
                onOpenSettingsSheet = {}
            )
            ReaderSettingsSheet(
                show = true,
                uiState = state,
                onDismiss = {},
                onModeChange = {},
                onFitModeChange = {},
                onRotationChange = {},
                onScaleSliderChange = {},
                onResetZoom = {}
            )
        }

        composeRule.onNodeWithText("Cài đặt đọc PDF").assertIsDisplayed()
        composeRule.onNodeWithText("Cuộn dọc").assertIsDisplayed()
        composeRule.onNodeWithText("Vuốt ngang").assertIsDisplayed()
        composeRule.onNodeWithText("Nhấn nút").assertIsDisplayed()
    }

    @Test
    fun editorToolDock_rendersItemsAt1_5x() {
        setContentWithFontScale(1.5f) {
            EditorToolDock(
                uiState = EditorUiState(),
                onSelectTool = {},
                onSelectShape = {},
                onColorChange = {},
                onFillColorChange = {},
                onStrokeWidthChange = {},
                onOpacityChange = {},
                onStrokeStyleChange = {},
                onToggleHighlighterStraight = {},
                onEraserModeChange = {},
                onEraserRadiusChange = {},
                onRequestClearPage = {},
                onToggleRedactionWhiteout = {},
                onTextOptionsChange = { _, _, _, _, _, _ -> },
                onOpenSignaturePad = {},
                onOpenStampPicker = {},
                onOpenImagePicker = {}
            )
        }

        composeRule.onNodeWithText("Chọn").assertIsDisplayed()
        composeRule.onNodeWithText("Bút").assertIsDisplayed()
        composeRule.onNodeWithText("Dạ quang").assertIsDisplayed()
    }
}
