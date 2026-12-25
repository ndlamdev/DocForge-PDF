package website.lamnd.docforgepdf.core.data.local.saf

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

data class ResolvedPdfFile(
    val file: File,
    val displayName: String,
    val isOwnedTempFile: Boolean
)

class SafUriManager(private val context: Context) {

    fun getDisplayName(uri: Uri): String {
        var name = "document.pdf"
        if (uri.scheme == "content") {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex != -1) {
                        val displayName = cursor.getString(nameIndex)
                        if (!displayName.isNullOrEmpty()) {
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
                    inputStream.copyTo(outputStream, bufferSize = DEFAULT_BUFFER_SIZE_BYTES)
                }
            }
            tempFile
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    suspend fun openReadOnlyDescriptor(uri: Uri): ParcelFileDescriptor? = withContext(Dispatchers.IO) {
        try {
            if (uri.scheme == "file") {
                val path = uri.path ?: return@withContext null
                val file = File(path)
                if (!file.exists() || !file.canRead()) return@withContext null
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            } else {
                context.contentResolver.openFileDescriptor(uri, "r")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun copyUriToTempFileSuspend(
        uri: Uri,
        prefix: String = "doc_",
        suffix: String? = ".pdf",
        bufferSize: Int = DEFAULT_BUFFER_SIZE_BYTES
    ): Result<File> = withContext(Dispatchers.IO) {
        var tempFile: File? = null
        try {
            val extension = suffix ?: getExtensionFromUri(uri) ?: ".tmp"
            val normalizedExt = if (extension.startsWith(".")) extension else ".$extension"
            val target = File.createTempFile(prefix, normalizedExt, context.cacheDir)
            tempFile = target
            val input = context.contentResolver.openInputStream(uri)
                ?: throw java.io.FileNotFoundException("Cannot open input stream for $uri")
            input.use { inputStream ->
                FileOutputStream(target).use { outputStream ->
                    val buffer = ByteArray(bufferSize.coerceAtLeast(8 * 1024))
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = inputStream.read(buffer)
                        if (read < 0) break
                        outputStream.write(buffer, 0, read)
                    }
                    outputStream.flush()
                }
            }
            Result.success(target)
        } catch (e: CancellationException) {
            tempFile?.delete()
            throw e
        } catch (e: Exception) {
            tempFile?.delete()
            Result.failure(e)
        }
    }

    suspend fun resolveReadableFile(
        uri: Uri,
        tempPrefix: String = "doc_",
        suffix: String = ".pdf"
    ): Result<ResolvedPdfFile> = withContext(Dispatchers.IO) {
        val displayName = getDisplayName(uri)
        if (uri.scheme == "file") {
            val localFile = uri.path?.let(::File)?.takeIf { it.exists() && it.canRead() }
            if (localFile != null) {
                return@withContext Result.success(
                    ResolvedPdfFile(
                        file = localFile,
                        displayName = displayName,
                        isOwnedTempFile = false
                    )
                )
            }
        }
        copyUriToTempFileSuspend(uri, prefix = tempPrefix, suffix = suffix).map { file ->
            ResolvedPdfFile(
                file = file,
                displayName = displayName,
                isOwnedTempFile = true
            )
        }
    }

    companion object {
        private const val DEFAULT_BUFFER_SIZE_BYTES = 64 * 1024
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
