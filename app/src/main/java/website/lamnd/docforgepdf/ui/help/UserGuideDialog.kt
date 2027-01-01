package website.lamnd.docforgepdf.ui.help

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Merge
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import website.lamnd.docforgepdf.core.ui.theme.FontScaleDefaults
import website.lamnd.docforgepdf.core.ui.theme.ProvideCappedFontScale

data class GuideTabItem(
    val title: String,
    val icon: ImageVector,
    val headerTitle: String,
    val description: String,
    val steps: List<String>,
    val tip: String
)

@Composable
fun UserGuideDialog(
    onDismiss: () -> Unit
) {
    val tabs = remember {
        listOf(
            GuideTabItem(
                title = "Quét PDF",
                icon = Icons.Rounded.DocumentScanner,
                headerTitle = "Công cụ Quét tài liệu PDF (Scanner)",
                description = "Biến camera điện thoại thành máy quét tài liệu sắc nét với thuật toán nhận diện khung viền tự động.",
                steps = listOf(
                    "Mở công cụ Quét tài liệu từ Trang chủ hoặc Menu.",
                    "Đưa camera hướng vào tài liệu, ứng dụng tự động cân chỉnh góc.",
                    "Chỉnh sửa 4 góc viền và áp dụng bộ lọc màu (Grayscale/Color/B&W).",
                    "Bấm 'Lưu PDF' để xuất ra file tài liệu chất lượng cao."
                ),
                tip = "Mẹo: Đặt tài liệu trên bề mặt tương phản để nhận diện góc chính xác nhất."
            ),
            GuideTabItem(
                title = "Quản lý trang",
                icon = Icons.Rounded.Folder,
                headerTitle = "Quản lý & Sắp xếp trang (Organizer)",
                description = "Thay đổi thứ tự, xoay góc hoặc xóa bớt các trang trong file PDF dễ dàng.",
                steps = listOf(
                    "Mở công cụ Quản lý trang và chọn file PDF từ thiết bị.",
                    "Các trang PDF sẽ hiển thị dạng lưới trực quan.",
                    "Bấm biểu tượng Xoay 🔄 để xoay trang 90 độ.",
                    "Bấm biểu tượng Xóa 🗑️ để bỏ trang không mong muốn.",
                    "Bấm 'Lưu PDF' để ghi nhận tệp mới."
                ),
                tip = "Mẹo: Xem trước thumbnail hình ảnh trực tiếp trước khi quyết định lưu."
            ),
            GuideTabItem(
                title = "Tách PDF",
                icon = Icons.AutoMirrored.Rounded.CallSplit,
                headerTitle = "Công cụ Tách file PDF (Split)",
                description = "Chia tệp PDF lớn thành nhiều tệp nhỏ theo khoảng trang hoặc vị trí tách tùy chọn.",
                steps = listOf(
                    "Chọn file PDF cần chia tách.",
                    "Xem danh sách lưới trang hiển thị trên màn hình.",
                    "Chạm vào các vị trí trang để đánh dấu đường tách (Điểm tách).",
                    "Bấm 'Tách PDF' để nhận các file kết quả riêng biệt."
                ),
                tip = "Mẹo: Đường cắt màu đỏ thể hiện vị trí file PDF mới sẽ được tách ra."
            ),
            GuideTabItem(
                title = "Gộp PDF",
                icon = Icons.Rounded.Merge,
                headerTitle = "Công cụ Gộp file PDF (Merge)",
                description = "Kết hợp nhiều file PDF rải rác thành một tập tin duy nhất duy nhất.",
                steps = listOf(
                    "Bấm nút 'Thêm file PDF' để tải lên danh sách các tệp.",
                    "Sử dụng nút mũi tên ⬆️⬇️ để thay đổi thứ tự gộp file.",
                    "Xóa bỏ tệp dư thừa khỏi danh sách nếu cần.",
                    "Bấm 'Gộp PDF' để tạo ra file tổng hợp mới."
                ),
                tip = "Mẹo: Thứ tự từ trên xuống dưới tương ứng với thứ tự xuất hiện trong file mới."
            ),
            GuideTabItem(
                title = "Chuyển đổi",
                icon = Icons.Rounded.Transform,
                headerTitle = "Chuyển đổi Ảnh & Tài liệu sang PDF",
                description = "Chuyển ảnh (JPG, PNG, WEBP, BMP, GIF, HEIC) và tài liệu (DOCX, XLSX, PPTX, TXT, MD, CSV, HTML) thành PDF kèm báo cáo cảnh báo sai lệch hiển thị.",
                steps = listOf(
                    "Chọn 1 hoặc nhiều ảnh/tài liệu (ứng dụng tự kiểm tra định dạng hợp lệ và từ chối tệp lỗi/mã hóa).",
                    "Sắp xếp thứ tự tệp bằng nút mũi tên Lên/Xuống.",
                    "Tùy chỉnh khổ giấy (A4, Letter, Vừa ảnh), hướng trang và lề.",
                    "Bấm 'Chuyển đổi sang PDF', xem báo cáo độ trung thực và bấm 'Xem trước PDF' để kiểm tra."
                ),
                tip = "Mẹo: Tài liệu Office/HTML/MD chạy chế độ Best-Effort; báo cáo sau chuyển đổi sẽ liệt kê cụ thể font, bảng rộng, ảnh hoặc biểu đồ đã bị thay thế/bỏ qua."
            ),
            GuideTabItem(
                title = "Chỉnh sửa",
                icon = Icons.Rounded.Edit,
                headerTitle = "Chỉnh sửa & Chú thích (Editor)",
                description = "Vẽ bút tự do, tô highlight và ghi chú trực tiếp lên bề mặt PDF.",
                steps = listOf(
                    "Mở file PDF cần ghi chú.",
                    "Chọn công cụ Vẽ/Highlight từ thanh công cụ.",
                    "Tùy chỉnh màu sắc nét vẽ và độ rộng đầu bút.",
                    "Bấm biểu tượng Lưu để ghi đè hoặc lưu file mới."
                ),
                tip = "Mẹo: Dùng công cụ Tẩy để xóa các nét vẽ thừa."
            )
        )
    }

    var selectedTabIndex by remember { mutableIntStateOf(0) }
    val currentTab = tabs[selectedTabIndex]

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.85f),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier.padding(20.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Hướng dẫn sử dụng",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "DocForge PDF User Guide",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    IconButton(onClick = onDismiss) {
                        Icon(imageVector = Icons.Rounded.Close, contentDescription = "Đóng")
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Scrollable Tabs
                SecondaryScrollableTabRow(
                    selectedTabIndex = selectedTabIndex,
                    edgePadding = 0.dp,
                    containerColor = Color.Transparent,
                    divider = {}
                ) {
                    tabs.forEachIndexed { index, tab ->
                        Tab(
                            selected = selectedTabIndex == index,
                            onClick = { selectedTabIndex = index },
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = tab.title,
                                        fontWeight = if (selectedTabIndex == index) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Tab Content Body
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Feature Title & Description
                    Text(
                        text = currentTab.headerTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = currentTab.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // Steps List Card
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        ),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Các bước thực hiện:",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            currentTab.steps.forEachIndexed { stepIdx, stepText ->
                                Row(
                                    verticalAlignment = Alignment.Top
                                ) {
                                    ProvideCappedFontScale(FontScaleDefaults.MAX_BADGE_FONT_SCALE) {
                                        Box(
                                            modifier = Modifier
                                                .defaultMinSize(minWidth = 24.dp, minHeight = 24.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary)
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "${stepIdx + 1}",
                                                color = Color.White,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = stepText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }

                    // Tip Card
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f)
                        ),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = currentTab.tip,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }

                    // Security assurance card
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Mọi thao tác đều được xử lý offline an toàn trên thiết bị của bạn.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Bottom Action
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Đã hiểu & Đóng", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
