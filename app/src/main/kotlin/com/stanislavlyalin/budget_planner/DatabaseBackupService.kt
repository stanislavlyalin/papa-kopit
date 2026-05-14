package com.stanislavlyalin.budget_planner

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter

interface BackupService {
    fun createExportIntent(): Intent
    fun importDatabase(uri: Uri)
}

class DatabaseBackupService(private val context: Context) : BackupService {
    override fun createExportIntent(): Intent {
        val source = context.getDatabasePath(BudgetDatabase.DB_NAME)
        require(source.exists()) { "База данных пока не создана" }

        val backupDir = File(context.cacheDir, BACKUP_DIR).apply { mkdirs() }
        val date = LocalDate.now().format(FILE_DATE_FORMATTER)
        val backupFile = File(backupDir, "${context.getString(R.string.app_name)}_${date}_backup.db")
        source.inputStream().use { input ->
            backupFile.outputStream().use { output -> input.copyTo(output) }
        }

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", backupFile)
        return Intent(Intent.ACTION_SEND).apply {
            type = MIME_DATABASE
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    override fun importDatabase(uri: Uri) {
        val target = context.getDatabasePath(BudgetDatabase.DB_NAME)
        target.parentFile?.mkdirs()
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: error("Не удалось открыть выбранный файл")
        File("${target.path}-wal").delete()
        File("${target.path}-shm").delete()
    }

    companion object {
        private const val BACKUP_DIR = "backups"
        private const val MIME_DATABASE = "application/octet-stream"
        private val FILE_DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy.MM.dd")
    }
}

