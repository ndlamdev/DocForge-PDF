package website.lamnd.docforgepdf.ui.common.dialog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import website.lamnd.docforgepdf.core.ui.theme.FeatureTheme
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DialogActionFlow(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        content()
    }
}

@Composable
fun AppExportSuccessDialog(
    show: Boolean,
    pdfFile: File,
    fileName: String,
    pageCount: Int,
    fileSize: Long,
    onShare: () -> Unit,
    openFile: () -> Unit,
    onDone: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!show) return

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = FeatureTheme.Scanner.primary
            )
        },
        title = { Text("Tệp PDF đã được tạo thành công!", fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(text = "Tên file: $fileName")
                Spacer(modifier = Modifier.height(4.dp))
                Text(text = "Tổng số trang: $pageCount")
                Spacer(modifier = Modifier.height(4.dp))
                Text(text = "Kích thước file: ${fileSize / 1024} KB")
                Spacer(modifier = Modifier.height(8.dp))
                Text(text = "Lưu tại: ${pdfFile.parentFile?.name ?: ""}")
            }
        },
        confirmButton = {
            DialogActionFlow {
                OutlinedButton(onClick = onDone) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircleOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Hoàn thành", maxLines = 1, softWrap = false)
                }
                OutlinedButton(onClick = onShare) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Chia sẻ", maxLines = 1, softWrap = false)
                }
                Button(onClick = openFile) {
                    Icon(
                        imageVector = Icons.Rounded.FileOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Mở tệp", maxLines = 1, softWrap = false)
                }
            }
        }
    )
}

@Composable
fun AppExportingProgressDialog(
    show: Boolean,
    title: String = "Đang xuất PDF...",
    message: String = "Đang xuất tài liệu PDF. Vui lòng đợi..."
) {
    if (!show) return

    AlertDialog(
        onDismissRequest = {},
        confirmButton = {},
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Row(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator()
                Spacer(modifier = Modifier.width(16.dp))
                Text(message, modifier = Modifier.weight(1f))
            }
        }
    )
}

@Composable
fun AppConfirmDeleteDialog(
    show: Boolean,
    title: String = "Xác nhận xóa",
    message: String = "Bạn có chắc chắn muốn xóa trang này không?",
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!show) return

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Delete,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(message)
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text("Xóa", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Hủy", maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
fun AppErrorDialog(
    show: Boolean,
    title: String = "Lỗi",
    description: String,
    onClose: () -> Unit,
    onBackToMenu: () -> Unit
) {
    if (!show) return

    AlertDialog(
        onDismissRequest = onClose,
        icon = {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = FeatureTheme.Scanner.primary
            )
        },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.error
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(text = description)
            }
        },
        confirmButton = {
            Button(onClick = onClose) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Đóng", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onBackToMenu) {
                Icon(
                    imageVector = Icons.Rounded.Menu,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Quay lại menu", maxLines = 1, softWrap = false)
            }
        }
    )
}
