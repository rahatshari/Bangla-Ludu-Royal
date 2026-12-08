package com.ludu.game.updater

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

enum class ApkDownloadStage {
    IDLE,
    CHECKING,
    DOWNLOADING,
    READY_TO_INSTALL,
    NEEDS_INSTALL_PERMISSION,
    ERROR,
}

@Serializable
data class RemoteVersionManifest(
    val versionCode: Int = 0,
    val versionName: String = "",
    val apkUrl: String = ApkDownloadManager.DEFAULT_APK_URL,
    val notesBn: String = "",
    val notesEn: String = "",
)

/**
 * Built-in In-App APK Download & Package Install Manager.
 * Uses Android's system [DownloadManager] (with HTTPS streaming fallback) and [FileProvider]
 * so APK updates can be downloaded with live MB/% progress and installed directly inside the app.
 */
class ApkDownloadManager(
    private val appContext: Context,
    private val scope: CoroutineScope,
) {
    companion object {
        const val DEFAULT_APK_URL =
            "https://github.com/rahatshari/Bangla-Ludu-Royal/releases/latest/download/Bangla-Ludu-Royal.apk"
        const val DEFAULT_VERSION_URL =
            "https://raw.githubusercontent.com/rahatshari/Bangla-Ludu-Royal/main/dist/version.json"
        private const val APK_FILE_NAME = "ludu-royal-update.apk"
        private const val MIN_VALID_APK_BYTES = 100_000L

        private val lenientJson = Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

        /** Verifies that [file] exists, exceeds minimum APK size, and starts with ZIP/APK magic bytes `PK\x03\x04`. */
        internal fun isValidApkFile(file: File?): Boolean {
            if (file == null || !file.isFile || file.length() < MIN_VALID_APK_BYTES) return false
            return try {
                val header = ByteArray(4)
                val read = FileInputStream(file).use { it.read(header) }
                read == 4 &&
                    header[0] == 0x50.toByte() &&
                    header[1] == 0x4B.toByte() &&
                    header[2] == 0x03.toByte() &&
                    header[3] == 0x04.toByte()
            } catch (_: Exception) {
                false
            }
        }

        internal fun parseVersionManifest(rawJson: String): RemoteVersionManifest? = try {
            val parsed = lenientJson.decodeFromString(RemoteVersionManifest.serializer(), rawJson)
            if (parsed.versionCode > 0 && parsed.apkUrl.startsWith("https://")) parsed else null
        } catch (_: Exception) {
            null
        }
    }

    val installedVersionName: String
    val installedVersionCode: Int

    var stage by mutableStateOf(ApkDownloadStage.IDLE); private set
    var apkUrlInput by mutableStateOf(DEFAULT_APK_URL); private set
    var progressFraction by mutableFloatStateOf(0f); private set
    var downloadedBytes by mutableLongStateOf(0L); private set
    var totalBytes by mutableLongStateOf(0L); private set
    var remoteManifest by mutableStateOf<RemoteVersionManifest?>(null); private set
    var errorMessage by mutableStateOf(""); private set
    var downloadedApkFile by mutableStateOf<File?>(null); private set

    private var activeDownloadId: Long = -1L
    private var activeJob: Job? = null
    private var pendingInstallAfterPermission = false

    init {
        val pkgInfo = try {
            appContext.packageManager.getPackageInfo(appContext.packageName, 0)
        } catch (_: Exception) {
            null
        }
        installedVersionName = pkgInfo?.versionName ?: "2.3.0"
        installedVersionCode = pkgInfo?.let { PackageInfoCompat.getLongVersionCode(it).toInt() } ?: 3
        refreshExistingDownloadedApk()
    }

    val isUpdateAvailable: Boolean
        get() = (remoteManifest?.versionCode ?: 0) > installedVersionCode

    fun updateApkUrl(url: String) {
        apkUrlInput = url.trim()
    }

    fun resetToDefaultUrl() {
        apkUrlInput = remoteManifest?.apkUrl?.takeIf { it.startsWith("https://") } ?: DEFAULT_APK_URL
    }

    fun refreshExistingDownloadedApk() {
        val extFile = externalTargetFile()
        val cacheFile = cacheTargetFile()
        val existing = listOfNotNull(extFile, cacheFile)
            .filter { isValidApkFile(it) }
            .maxByOrNull { it.lastModified() }

        downloadedApkFile = existing
        if (existing != null && stage != ApkDownloadStage.DOWNLOADING) {
            downloadedBytes = existing.length()
            totalBytes = existing.length()
            progressFraction = 1f
            stage = if (canInstallPackages()) {
                ApkDownloadStage.READY_TO_INSTALL
            } else if (stage == ApkDownloadStage.NEEDS_INSTALL_PERMISSION) {
                ApkDownloadStage.NEEDS_INSTALL_PERMISSION
            } else {
                ApkDownloadStage.READY_TO_INSTALL
            }
        }
    }

    fun onAppResumed() {
        if (stage == ApkDownloadStage.NEEDS_INSTALL_PERMISSION && canInstallPackages()) {
            val file = downloadedApkFile
            if (isValidApkFile(file)) {
                stage = ApkDownloadStage.READY_TO_INSTALL
                if (pendingInstallAfterPermission) {
                    pendingInstallAfterPermission = false
                    installDownloadedApk()
                }
            }
        } else if (stage != ApkDownloadStage.DOWNLOADING) {
            refreshExistingDownloadedApk()
        }
    }

    fun checkLatestVersion() {
        if (stage == ApkDownloadStage.DOWNLOADING || stage == ApkDownloadStage.CHECKING) return
        activeJob?.cancel()
        stage = ApkDownloadStage.CHECKING
        errorMessage = ""
        activeJob = scope.launch {
            try {
                val manifest = withContext(Dispatchers.IO) {
                    val conn = (URL(DEFAULT_VERSION_URL).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 8_000
                        readTimeout = 8_000
                        instanceFollowRedirects = true
                        requestMethod = "GET"
                        setRequestProperty("Accept", "application/json")
                        setRequestProperty("Cache-Control", "no-cache")
                    }
                    try {
                        if (conn.responseCode !in 200..299) return@withContext null
                        val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                        parseVersionManifest(body)
                    } finally {
                        conn.disconnect()
                    }
                }
                if (manifest != null) {
                    remoteManifest = manifest
                    apkUrlInput = manifest.apkUrl
                }
                stage = if (isValidApkFile(downloadedApkFile)) {
                    ApkDownloadStage.READY_TO_INSTALL
                } else {
                    ApkDownloadStage.IDLE
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                stage = if (isValidApkFile(downloadedApkFile)) ApkDownloadStage.READY_TO_INSTALL else ApkDownloadStage.ERROR
                errorMessage = e.localizedMessage ?: "Connection failed"
            }
        }
    }

    fun startApkDownload(customUrl: String = apkUrlInput) {
        if (stage == ApkDownloadStage.DOWNLOADING) return
        val targetUrl = customUrl.trim().ifEmpty { DEFAULT_APK_URL }
        if (!targetUrl.startsWith("https://") && !targetUrl.startsWith("http://")) {
            stage = ApkDownloadStage.ERROR
            errorMessage = "Invalid APK URL"
            return
        }
        apkUrlInput = targetUrl
        activeJob?.cancel()
        errorMessage = ""
        progressFraction = 0f
        downloadedBytes = 0L
        totalBytes = 0L
        stage = ApkDownloadStage.DOWNLOADING

        activeJob = scope.launch {
            try {
                val file = downloadViaSystemManagerOrFallback(targetUrl)
                if (file != null && isValidApkFile(file)) {
                    downloadedApkFile = file
                    downloadedBytes = file.length()
                    totalBytes = file.length()
                    progressFraction = 1f
                    stage = ApkDownloadStage.READY_TO_INSTALL
                } else {
                    file?.delete()
                    downloadedApkFile = null
                    stage = ApkDownloadStage.ERROR
                    errorMessage = "Invalid or incomplete APK file"
                }
            } catch (ce: CancellationException) {
                cleanupActiveSystemDownload()
                stage = ApkDownloadStage.IDLE
                throw ce
            } catch (e: Exception) {
                cleanupActiveSystemDownload()
                stage = ApkDownloadStage.ERROR
                errorMessage = e.localizedMessage ?: "Download failed"
            }
        }
    }

    fun cancelDownload() {
        activeJob?.cancel()
        activeJob = null
        cleanupActiveSystemDownload()
        stage = if (isValidApkFile(downloadedApkFile)) ApkDownloadStage.READY_TO_INSTALL else ApkDownloadStage.IDLE
    }

    fun deleteDownloadedApk() {
        cancelDownload()
        try {
            externalTargetFile()?.delete()
        } catch (_: Exception) {}
        try {
            cacheTargetFile().delete()
        } catch (_: Exception) {}
        downloadedApkFile = null
        downloadedBytes = 0L
        totalBytes = 0L
        progressFraction = 0f
        errorMessage = ""
        stage = ApkDownloadStage.IDLE
    }

    fun canInstallPackages(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            appContext.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openUnknownSourcesSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${appContext.packageName}"),
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                appContext.startActivity(intent)
            } catch (_: Exception) {
                try {
                    val fallback = Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    appContext.startActivity(fallback)
                } catch (_: Exception) {}
            }
        }
    }

    /** Launches the Android system Package Installer directly for [downloadedApkFile] via [FileProvider]. */
    fun installDownloadedApk(): Boolean {
        val file = downloadedApkFile
        if (!isValidApkFile(file) || file == null) {
            refreshExistingDownloadedApk()
            val rechecked = downloadedApkFile
            if (!isValidApkFile(rechecked) || rechecked == null) {
                stage = ApkDownloadStage.ERROR
                errorMessage = "APK file not found"
                return false
            }
            return installFileInternal(rechecked)
        }
        return installFileInternal(file)
    }

    private fun installFileInternal(file: File): Boolean {
        if (!canInstallPackages()) {
            pendingInstallAfterPermission = true
            stage = ApkDownloadStage.NEEDS_INSTALL_PERMISSION
            openUnknownSourcesSettings()
            return false
        }
        return try {
            val contentUri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                file,
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(installIntent)
            stage = ApkDownloadStage.READY_TO_INSTALL
            true
        } catch (e: Exception) {
            stage = ApkDownloadStage.ERROR
            errorMessage = e.localizedMessage ?: "Installer launch failed"
            false
        }
    }

    private suspend fun downloadViaSystemManagerOrFallback(targetUrl: String): File? {
        val dm = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
        val extTarget = externalTargetFile()
        if (dm != null && extTarget != null) {
            try {
                if (extTarget.exists()) extTarget.delete()
                val req = DownloadManager.Request(Uri.parse(targetUrl))
                    .setTitle("বাংলা লুডু রয়্যাল APK")
                    .setDescription("Downloading APK update…")
                    .setMimeType("application/vnd.android.package-archive")
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setAllowedOverMetered(true)
                    .setAllowedOverRoaming(true)
                    .setDestinationInExternalFilesDir(appContext, Environment.DIRECTORY_DOWNLOADS, APK_FILE_NAME)

                val id = withContext(Dispatchers.IO) { dm.enqueue(req) }
                activeDownloadId = id

                while (scope.isActive) {
                    val snapshot = withContext(Dispatchers.IO) { querySystemDownload(dm, id) }
                    if (snapshot == null) {
                        break
                    }
                    downloadedBytes = snapshot.downloaded.coerceAtLeast(0L)
                    totalBytes = snapshot.total.coerceAtLeast(0L)
                    progressFraction = if (snapshot.total > 0L) {
                        (snapshot.downloaded.toFloat() / snapshot.total.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    when (snapshot.status) {
                        DownloadManager.STATUS_SUCCESSFUL -> {
                            activeDownloadId = -1L
                            if (isValidApkFile(extTarget)) return extTarget
                            break
                        }
                        DownloadManager.STATUS_FAILED -> {
                            activeDownloadId = -1L
                            break
                        }
                    }
                    delay(280L)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                cleanupActiveSystemDownload()
            }
        }
        // Seamless direct HTTPS streaming fallback (handles GitHub raw -> objects.githubusercontent.com redirects)
        return downloadDirectHttpsStream(targetUrl)
    }

    private data class DmSnapshot(val status: Int, val downloaded: Long, val total: Long)

    private fun querySystemDownload(dm: DownloadManager, id: Long): DmSnapshot? {
        val query = DownloadManager.Query().setFilterById(id)
        return dm.query(query)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
            val downIdx = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
            val totIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
            DmSnapshot(
                status = if (statusIdx >= 0) cursor.getInt(statusIdx) else DownloadManager.STATUS_RUNNING,
                downloaded = if (downIdx >= 0) cursor.getLong(downIdx) else 0L,
                total = if (totIdx >= 0) cursor.getLong(totIdx) else -1L,
            )
        }
    }

    private suspend fun downloadDirectHttpsStream(initialUrl: String): File = withContext(Dispatchers.IO) {
        val outFile = cacheTargetFile()
        outFile.parentFile?.mkdirs()
        if (outFile.exists()) outFile.delete()

        var currentUrl = initialUrl
        var redirects = 0
        var conn: HttpURLConnection? = null
        try {
            while (redirects < 6) {
                val c = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 20_000
                    instanceFollowRedirects = false
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "BanglaLuduRoyal-Updater/2.3")
                }
                val code = c.responseCode
                if (code in 301..308) {
                    val loc = c.getHeaderField("Location")
                    c.disconnect()
                    if (loc.isNullOrBlank()) throw IllegalStateException("Redirect missing Location")
                    currentUrl = URL(URL(currentUrl), loc).toString()
                    redirects++
                    continue
                }
                conn = c
                break
            }
            val activeConn = conn ?: throw IllegalStateException("Too many redirects")
            if (activeConn.responseCode !in 200..299) {
                throw IllegalStateException("HTTP ${activeConn.responseCode}")
            }
            val contentLen = activeConn.contentLengthLong
            totalBytes = contentLen.coerceAtLeast(0L)

            activeConn.inputStream.use { input ->
                FileOutputStream(outFile).use { output ->
                    val buf = ByteArray(16 * 1024)
                    var sum = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        sum += n
                        downloadedBytes = sum
                        if (contentLen > 0L) {
                            progressFraction = (sum.toFloat() / contentLen.toFloat()).coerceIn(0f, 1f)
                        }
                    }
                    output.fd.sync()
                }
            }
            outFile
        } finally {
            conn?.disconnect()
        }
    }

    private fun cleanupActiveSystemDownload() {
        val id = activeDownloadId
        activeDownloadId = -1L
        if (id != -1L) {
            try {
                val dm = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
                dm?.remove(id)
            } catch (_: Exception) {}
        }
    }

    private fun externalTargetFile(): File? = try {
        val dir = appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        dir?.let { File(it, APK_FILE_NAME) }
    } catch (_: Exception) {
        null
    }

    private fun cacheTargetFile(): File = File(File(appContext.cacheDir, "updates"), APK_FILE_NAME)
}
