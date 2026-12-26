package com.example.core

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Environment
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object MediaUtils {

    fun recordingsDir(context: Context): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
        val dir = File(base, if (base == context.filesDir) "recordings" else "ParkWatch")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun createRecordingFile(context: Context, tag: String): File {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return File(recordingsDir(context), "PW_${tag.uppercase()}_$stamp.mp4")
    }

    fun shareToWhatsApp(context: Context, filePath: String, caption: String): Result<String> {
        val file = File(filePath)
        if (!file.exists()) {
            return Result.failure(IllegalStateException("Recording file was not found on this device."))
        }
        return runCatching {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "video/mp4"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, caption)
                clipData = ClipData.newRawUri("ParkWatch Clip", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            val pm = context.packageManager
            val hasWhatsApp = isPackageInstalled(pm, "com.whatsapp")
            val hasWhatsAppBusiness = isPackageInstalled(pm, "com.whatsapp.w4b")

            when {
                hasWhatsApp -> {
                    intent.setPackage("com.whatsapp")
                    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    "Opened WhatsApp share"
                }
                hasWhatsAppBusiness -> {
                    intent.setPackage("com.whatsapp.w4b")
                    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    "Opened WhatsApp Business share"
                }
                else -> {
                    val chooser = Intent.createChooser(intent, "Share CCTV Clip")
                    context.startActivity(chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    "WhatsApp not found — opened system share sheet"
                }
            }
        }
    }

    private fun isPackageInstalled(pm: PackageManager, pkg: String): Boolean {
        return runCatching {
            pm.getPackageInfo(pkg, 0)
            true
        }.getOrDefault(false)
    }

    fun formatFileSize(bytes: Long): String {
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
            else -> "$bytes B"
        }
    }

    fun formatDuration(seconds: Int): String {
        val m = seconds / 60
        val s = seconds % 60
        return String.format(Locale.US, "%02d:%02d", m, s)
    }

    fun formatTimestamp(ms: Long): String {
        val fmt = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())
        return fmt.format(Date(ms))
    }
}
