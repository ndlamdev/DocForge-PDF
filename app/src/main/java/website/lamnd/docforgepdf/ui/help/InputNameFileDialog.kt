package website.lamnd.docforgepdf.ui.help

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp

@Composable
fun InputNameFileDialog(
    show: Boolean = false,
    title: String = "Xử lý tệp PDF",
    initName: String = "",
    textConfirmButton: String = "Bắt đầu",
    onConfirm: (fileName: String) -> Unit = {},
    onClose: () -> Unit = {}
) {
    var outputName by remember {
        mutableStateOf(
            TextFieldValue(
                text = initName,
                selection = TextRange(initName.length)
            )
        )
    }

    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(show) {
        if (show) focusRequester.requestFocus()
    }

    LaunchedEffect(initName) {
        outputName = TextFieldValue(
            text = initName,
            selection = TextRange(initName.length)
        )
    }

    if (show) {
        AlertDialog(
            onDismissRequest = { onClose() },
            title = { Text(title, fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text("Nhập tên cho tệp PDF đầu ra:")
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = outputName,
                        onValueChange = { outputName = it },
                        singleLine = true,
                        label = { Text(text = "Tên tệp đầu ra") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = outputName.text.isNotBlank(),
                    onClick = {
                        onConfirm(outputName.text)
                    }
                ) {
                    Text(textConfirmButton, maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { onClose() }) {
                    Text("Hủy bỏ", maxLines = 1, softWrap = false)
                }
            }
        )
    }

}