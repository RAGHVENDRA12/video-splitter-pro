package com.example.media

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.R
import com.example.model.ExportedClip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ExportStorageManager(private val context: Context) {

    fun getExportsRootDir(): File {
        val dir = File(context.filesDir, "exports")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun createJobOutputDir(): File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val jobDir = File(getExportsRootDir(), "job_$stamp")
        if (!jobDir.exists()) jobDir.mkdirs()
        return jobDir
    }

    suspend fun loadSavedClips(): List<ExportedClip> = withContext(Dispatchers.IO) {
        val root = getExportsRootDir()
        val files = root.walkTopDown()
            .filter { it.isFile && it.extension.equals("mp4", ignoreCase = true) && it.length() > 0L }
            .sortedByDescending { it.lastModified() }
            .toList()

        files.map { file ->
            val (durationMs, width, height) = VideoMetadataHelper.extractFileMetadata(file)
            ExportedClip(
                id = file.absolutePath,
                filePath = file.absolutePath,
                displayName = file.name,
                durationMs = durationMs,
                width = width,
                height = height,
                sizeBytes = file.length(),
                createdAtMs = file.lastModified()
            )
        }
    }

    suspend fun deleteClip(clip: ExportedClip): Boolean = withContext(Dispatchers.IO) {
        val file = File(clip.filePath)
        val deleted = file.delete()
        val parent = file.parentFile
        if (parent != null && parent != getExportsRootDir() && parent.listFiles().isNullOrEmpty()) {
            parent.delete()
        }
        deleted
    }

    suspend fun clearAllClips() = withContext(Dispatchers.IO) {
        getExportsRootDir().listFiles()?.forEach { child ->
            child.deleteRecursively()
        }
    }

    fun getShareUri(file: File): Uri {
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    fun shareClip(activityContext: Context, clip: ExportedClip) {
        val file = File(clip.filePath)
        if (!file.exists()) return
        val uri = getShareUri(file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(
            intent,
            activityContext.getString(R.string.share_chooser_title)
        )
        activityContext.startActivity(chooser)
    }

    fun shareAllClips(activityContext: Context, clips: List<ExportedClip>) {
        val uris = ArrayList<Uri>(
            clips.mapNotNull { clip ->
                val f = File(clip.filePath)
                if (f.exists()) getShareUri(f) else null
            }
        )
        if (uris.isEmpty()) return
        if (uris.size == 1) {
            shareClip(activityContext, clips.first())
            return
        }
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "video/mp4"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(
            intent,
            activityContext.getString(R.string.share_chooser_title)
        )
        activityContext.startActivity(chooser)
    }
}
