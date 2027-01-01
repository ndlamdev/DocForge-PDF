package website.lamnd.docforgepdf.ui.reader

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@Composable
fun JumpToPageDialog(
    show: Boolean,
    currentPage: Int,
    totalPages: Int,
    onConfirm: (targetPage: Int) -> Unit,
    onDismiss: () -> Unit
) {
    if (!show) return

    var inputText by remember(currentPage, show) { mutableStateOf(currentPage.toString()) }
    val focusRequester = remember { FocusRequester() }

    val parsedPage = inputText.toIntOrNull()
    val isValid = parsedPage != null && parsedPage in 1..totalPages.coerceAtLeast(1)

    LaunchedEffect(show) {
        if (show) focusRequester.requestFocus()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nhảy đến trang", fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = "Nhập số trang bạn muốn di chuyển tới (1 - $totalPages):",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it.filter { char -> char.isDigit() } },
                    singleLine = true,
                    label = { Text("Số trang") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = inputText.isNotBlank() && !isValid,
                    supportingText = {
                        if (inputText.isNotBlank() && !isValid) {
                            Text(
                                text = "Vui lòng nhập số từ 1 đến $totalPages",
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )
            }
        },
        confirmButton = {
            Button(
                enabled = isValid,
                onClick = {
                    if (parsedPage != null && isValid) {
                        onConfirm(parsedPage)
                    }
                }
            ) {
                Text("Đi đến trang", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Hủy", maxLines = 1, softWrap = false)
            }
        }
    )
}
