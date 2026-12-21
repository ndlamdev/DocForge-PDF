package website.lamnd.docforgepdf.core.share

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import website.lamnd.docforgepdf.utils.helper.FileHelper
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ProjectShareEngine {
    fun sharePdfFile(context: Context, file: File) {
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Chia sẻ tệp PDF đã hợp nhất"))
        } catch (e: Exception) {
            Toast.makeText(context, "Không thể chia sẻ tệp: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }


    suspend fun compressFolder(
        context: Context,
        folderName: String,
        onProgress: (progress: Float, currentFileName: String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            cleanupTempShareFiles(context)

            val folder = File(FileHelper.getDocForgeOutputDir(), folderName)

            if (!folder.exists() || !folder.isDirectory) return@withContext Result.failure(
                IllegalStateException("Thư mục không tồn tại hoặc rỗng. Vui lòng tạo hoặc lưu ít nhất 1 tệp trước khi chia sẻ.")
            )

            val allFiles = getAllFilesRecursively(folder)

            if (allFiles.isEmpty()) {
                return@withContext Result.failure(
                    IllegalStateException("Thư mục DocForgePDF rỗng. Vui lòng tạo hoặc lưu ít nhất 1 tệp trước khi chia sẻ.")
                )
            }

            val totalBytes = allFiles.sumOf { it.length() }.coerceAtLeast(1L)

            val shareDir = FileHelper.getCacheDir(context)

            val zipFile = File(shareDir, "DocForgePDF_${folder.nameWithoutExtension}.zip")

            var bytesProcessed = 0L
            val buffer = ByteArray(64 * 1024)

            ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { zos ->
                for (file in allFiles) {
                    currentCoroutineContext().ensureActive()

                    val relativePath = folder.toURI().relativize(file.toURI()).path
                    val entryName = relativePath.ifEmpty { file.name }

                    val zipEntry = ZipEntry(entryName)
                    zos.putNextEntry(zipEntry)

                    BufferedInputStream(FileInputStream(file)).use { fis ->
                        var read: Int
                        while (fis.read(buffer).also { read = it } != -1) {
                            currentCoroutineContext().ensureActive()
                            zos.write(buffer, 0, read)
                            bytesProcessed += read

                            val progress =
                                (bytesProcessed.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                            onProgress(progress, file.name)
                        }
                    }

                    zos.closeEntry()
                }
            }

            Result.success(zipFile)
        } catch (e: Exception) {
            e.printStackTrace()
            Result.failure(e)
        }
    }

    fun launchShareIntent(context: Context, zipFile: File): Boolean {
        return try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                zipFile
            )

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            val chooserIntent =
                Intent.createChooser(shareIntent, "Chia sẻ dự án DocForgePDF").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }

            if (shareIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(chooserIntent)
                true
            } else {
                context.startActivity(chooserIntent)
                true
            }
        } catch (_: ActivityNotFoundException) {
            false
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    fun cleanupTempShareFiles(context: Context) {
        try {
            val shareDir = FileHelper.getCacheDir(context)
            if (shareDir.exists()) {
                shareDir.listFiles()?.forEach { file ->
                    file.delete()
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun getAllFilesRecursively(dir: File): List<File> {
        val fileList = mutableListOf<File>()
        val files = dir.listFiles() ?: return fileList
        for (file in files) {
            if (file.isDirectory) {
                fileList.addAll(getAllFilesRecursively(file))
            } else if (file.isFile && !file.name.startsWith(".")) {
                fileList.add(file)
            }
        }
        return fileList
    }
}
