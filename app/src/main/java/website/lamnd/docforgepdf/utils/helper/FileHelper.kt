package website.lamnd.docforgepdf.utils.helper

import android.content.Context
import android.os.Environment
import java.io.File


class FileHelper {
    companion object {
        fun getDocForgeOutputDir(): File {
            val externalDir = Environment.getExternalStorageDirectory()
            val appFolder = File(externalDir, "DocForgePDF")
            if (!appFolder.exists() || !appFolder.isDirectory) {
                appFolder.mkdirs()
            }
            return appFolder
        }

        fun getCacheDir(context: Context): File {
            val shareDir = File(context.cacheDir, "project_shares")
            if (!shareDir.exists() || !shareDir.isDirectory) {
                shareDir.mkdirs()
            }

            return shareDir
        }
    }
}