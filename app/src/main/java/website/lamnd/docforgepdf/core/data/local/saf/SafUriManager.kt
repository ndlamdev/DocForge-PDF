package website.lamnd.docforgepdf.core.data.local.saf

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

class SafUriManager(private val context: Context) {

    fun getDisplayName(uri: Uri): String {
        var name = "document.pdf"
        if (uri.scheme == "content") {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex != -1) {
                        val displayName = cursor.getString(nameIndex)
                        if (!displayName.isNull_or_empty()) {
                            name = displayName
                        }
                    }
                }
            }
        } else if (uri.scheme == "file") {
            uri.lastPathSegment?.let {
                if (it.isNotBlank()) name = it
            }
        }
        return name
    }

    private fun String?.isNull_or_empty(): Boolean {
        return this.isNullOrEmpty()
    }

    fun getFileSize(uri: Uri): Long {
        var size = 0L
        if (uri.scheme == "content") {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex != -1 && !cursor.isNull(sizeIndex)) {
                        size = cursor.getLong(sizeIndex)
                    }
                }
            }
        } else if (uri.scheme == "file") {
            uri.path?.let {
                val file = File(it)
                if (file.exists()) size = file.length()
            }
        }
        return size
    }

    fun copyUriToTempFile(uri: Uri, prefix: String = "doc_", suffix: String? = null): File? {
        return try {
            val extension = suffix ?: getExtensionFromUri(uri) ?: ".tmp"
            val tempFile = File.createTempFile(prefix, if (extension.startsWith(".")) extension else ".$extension", context.cacheDir)
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                FileOutputStream(tempFile).use { outputStream ->
                    inputStream.copyTo(outputStream)
                }
            }
            tempFile
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun openInputStream(uri: Uri): InputStream? {
        return try {
            context.contentResolver.openInputStream(uri)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun openOutputStream(uri: Uri): OutputStream? {
        return try {
            context.contentResolver.openOutputStream(uri)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun copyStream(inputStream: InputStream, outputStream: OutputStream): Long {
        return inputStream.copyTo(outputStream)
    }

    private fun getExtensionFromUri(uri: Uri): String? {
        val name = getDisplayName(uri)
        val dotIndex = name.lastIndexOf('.')
        return if (dotIndex >= 0 && dotIndex < name.length - 1) {
            name.substring(dotIndex)
        } else null
    }
}
