package com.ludu.game.updater

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.ludu.game.data.Prefs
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
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
 * Built-in Auto-Update & In-App APK Package Install Manager.
 * Automatically checks GitHub Releases / remote version manifest when [autoUpdateEnabled] is ON,
 * triggers an in-app 3D update popup ([showUpdatePopup]) without exposing any raw URL fields,
 * and downloads + launches the Android Package Installer directly via [FileProvider].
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
        const val GITHUB_LATEST_RELEASE_API =
            "https://api.github.com/repos/rahatshari/Bangla-Ludu-Royal/releases/latest"

        private const val APK_FILE_NAME = "ludu-royal-update.apk"
        private const val MIN_VALID_APK_BYTES = 100_000L
        private const val AUTO_CHECK_COOLDOWN_MS = 15 * 60_000L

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
            if ((parsed.versionCode > 0 || parsed.versionName.isNotBlank()) && parsed.apkUrl.startsWith("https://")) {
                parsed.copy(versionName = parsed.versionName.removePrefix("v").removePrefix("V"))
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }

        /** Parses GitHub's public `releases/latest` JSON so tag-based GitHub Releases work automatically. */
        internal fun parseGitHubReleaseJson(rawJson: String): RemoteVersionManifest? {
            return try {
                val root = lenientJson.parseToJsonElement(rawJson).jsonObject
                val draft = root["draft"]?.jsonPrimitive?.content?.toBooleanStrictOrNull() ?: false
                val prerelease = root["prerelease"]?.jsonPrimitive?.content?.toBooleanStrictOrNull() ?: false
                if (draft || prerelease) return null

                val rawTag = root["tag_name"]?.jsonPrimitive?.content?.trim().orEmpty()
                val cleanVer = rawTag.removePrefix("v").removePrefix("V").trim()
                if (cleanVer.isEmpty()) return null

                val body = root["body"]?.jsonPrimitive?.content?.trim().orEmpty()
                val assets = root["assets"]?.jsonArray
                var chosenUrl: String? = null
                if (assets != null) {
                    for (el in assets) {
                        val obj = el.jsonObject
                        val name = obj["name"]?.jsonPrimitive?.content.orEmpty()
                        val url = obj["browser_download_url"]?.jsonPrimitive?.content.orEmpty()
                        if (url.startsWith("https://") && name.endsWith(".apk", ignoreCase = true)) {
                            if (name.equals("Bangla-Ludu-Royal.apk", ignoreCase = true) || chosenUrl == null) {
                                chosenUrl = url
                            }
                        }
                    }
                }
                val finalUrl = chosenUrl ?: DEFAULT_APK_URL
                if (!finalUrl.startsWith("https://")) return null

                RemoteVersionManifest(
                    versionCode = 0,
                    versionName = cleanVer,
                    apkUrl = finalUrl,
                    notesBn = body,
                    notesEn = body,
                )
            } catch (_: Exception) {
                null
            }
        }

        /** Compares semantic version strings such as `"2.4.0"` vs `"2.3.0"` (`> 0` when `a > b`). */
        internal fun compareVersionNames(a: String, b: String): Int {
            val pa = a.trim().removePrefix("v").removePrefix("V")
                .split('.', '-', '_')
                .mapNotNull { it.toIntOrNull() }
            val pb = b.trim().removePrefix("v").removePrefix("V")
                .split('.', '-', '_')
                .mapNotNull { it.toIntOrNull() }
            if (pa.isEmpty() || pb.isEmpty()) return 0
            val maxLen = maxOf(pa.size, pb.size)
            for (i in 0 until maxLen) {
                val va = pa.getOrElse(i) { 0 }
                val vb = pb.getOrElse(i) { 0 }
                if (va != vb) return va.compareTo(vb)
            }
            return 0
        }

        internal fun isNewerVersion(
            remote: RemoteVersionManifest?,
            installedCode: Int,
            installedName: String,
        ): Boolean {
            if (remote == null) return false
            if (remote.versionCode > installedCode) return true
            if (remote.versionName.isNotBlank() && compareVersionNames(remote.versionName, installedName) > 0) {
                return true
            }
            return false
        }
    }

    private val prefs = Prefs(appContext)

    val installedVersionName: String
    val installedVersionCode: Int

    var autoUpdateEnabled by mutableStateOf(prefs.autoUpdateEnabled); private set
    var showUpdatePopup by mutableStateOf(false); private set
    var checkedUpToDateNotice by mutableStateOf(false); private set

    var stage by mutableStateOf(ApkDownloadStage.IDLE); private set
    var progressFraction by mutableFloatStateOf(0f); private set
    var downloadedBytes by mutableLongStateOf(0L); private set
    var totalBytes by mutableLongStateOf(0L); private set
    var remoteManifest by mutableStateOf<RemoteVersionManifest?>(null); private set
    var errorMessage by mutableStateOf(""); private set
    var downloadedApkFile by mutableStateOf<File?>(null); private set

    private var activeDownloadId: Long = -1L
    private var activeJob: Job? = null
    private var pendingInstallAfterPermission = false
    private var autoInstallWhenReady = false
    private var dismissedVersionKey: String = ""
    private var lastAutoCheckElapsedMs: Long = 0L

    init {
        val pkgInfo = try {
            appContext.packageManager.getPackageInfo(appContext.packageName, 0)
        } catch (_: Exception) {
            null
        }
        installedVersionName = pkgInfo?.versionName ?: "2.5.0"
        installedVersionCode = pkgInfo?.let { PackageInfoCompat.getLongVersionCode(it).toInt() } ?: 20500
        refreshExistingDownloadedApk()
        if (autoUpdateEnabled) {
            checkLatestVersion(silent = true, force = true)
        }
    }

    val isUpdateAvailable: Boolean
        get() = isNewerVersion(remoteManifest, installedVersionCode, installedVersionName)

    private fun currentRemoteVersionKey(manifest: RemoteVersionManifest? = remoteManifest): String {
        if (manifest == null) return ""
        return "${manifest.versionCode}:${manifest.versionName}"
    }

    private fun resolvedDownloadUrl(): String =
        remoteManifest?.apkUrl?.takeIf { it.startsWith("https://") } ?: DEFAULT_APK_URL

    fun setAutoUpdate(enabled: Boolean) {
        autoUpdateEnabled = enabled
        prefs.autoUpdateEnabled = enabled
        if (enabled) {
            dismissedVersionKey = ""
            if (isUpdateAvailable) {
                showUpdatePopup = true
            } else {
                checkLatestVersion(silent = true, force = true)
            }
        } else {
            showUpdatePopup = false
        }
    }

    fun dismissUpdatePopup() {
        val key = currentRemoteVersionKey()
        if (key.isNotEmpty()) {
            dismissedVersionKey = key
        }
        autoInstallWhenReady = false
        showUpdatePopup = false
    }

    fun refreshExistingDownloadedApk() {
        val candidates = listOfNotNull(externalTargetFile(), cacheTargetFile()).filter { isValidApkFile(it) }
        val validUpgrades = candidates.filter { file -> isArchiveNewerThanInstalled(file) }

        // Clean up any leftover APK files from versions that have already been installed
        (candidates - validUpgrades.toSet()).forEach { stale ->
            try { stale.delete() } catch (_: Exception) {}
        }

        val existing = validUpgrades.maxByOrNull { it.lastModified() }
        downloadedApkFile = existing
        if (existing != null && stage != ApkDownloadStage.DOWNLOADING) {
            downloadedBytes = existing.length()
            totalBytes = existing.length()
            progressFraction = 1f
            stage = if (stage == ApkDownloadStage.NEEDS_INSTALL_PERMISSION && !canInstallPackages()) {
                ApkDownloadStage.NEEDS_INSTALL_PERMISSION
            } else {
                ApkDownloadStage.READY_TO_INSTALL
            }
        } else if (existing == null && stage == ApkDownloadStage.READY_TO_INSTALL) {
            stage = ApkDownloadStage.IDLE
        }
    }

    private fun isArchiveNewerThanInstalled(file: File): Boolean = try {
        val archiveInfo = appContext.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
        if (archiveInfo == null) {
            true
        } else {
            val archCode = PackageInfoCompat.getLongVersionCode(archiveInfo).toInt()
            val archName = archiveInfo.versionName.orEmpty()
            archCode > installedVersionCode ||
                (archName.isNotBlank() && compareVersionNames(archName, installedVersionName) > 0)
        }
    } catch (_: Exception) {
        true
    }

    fun onAppResumed() {
        if (stage == ApkDownloadStage.NEEDS_INSTALL_PERMISSION && canInstallPackages()) {
            val file = downloadedApkFile
            if (file != null && isValidApkFile(file)) {
                stage = ApkDownloadStage.READY_TO_INSTALL
                if (pendingInstallAfterPermission) {
                    pendingInstallAfterPermission = false
                    installDownloadedApk()
                    return
                }
            }
        } else if (stage != ApkDownloadStage.DOWNLOADING) {
            refreshExistingDownloadedApk()
        }

        if (autoUpdateEnabled && stage != ApkDownloadStage.DOWNLOADING && stage != ApkDownloadStage.CHECKING) {
            val now = SystemClock.elapsedRealtime()
            if (lastAutoCheckElapsedMs == 0L || now - lastAutoCheckElapsedMs >= AUTO_CHECK_COOLDOWN_MS) {
                checkLatestVersion(silent = true, force = false)
            }
        }
    }

    fun checkLatestVersion(silent: Boolean = false, force: Boolean = true) {
        if (stage == ApkDownloadStage.DOWNLOADING || stage == ApkDownloadStage.CHECKING) return
        val now = SystemClock.elapsedRealtime()
        if (silent && !force && lastAutoCheckElapsedMs > 0L && now - lastAutoCheckElapsedMs < AUTO_CHECK_COOLDOWN_MS) {
            return
        }
        lastAutoCheckElapsedMs = now
        checkedUpToDateNotice = false
        if (!silent) {
            stage = ApkDownloadStage.CHECKING
            errorMessage = ""
        }

        activeJob?.cancel()
        activeJob = scope.launch {
            try {
                val manifest = withContext(Dispatchers.IO) { fetchLatestRemoteManifest() }
                if (manifest != null) {
                    remoteManifest = manifest
                }
                val newer = isNewerVersion(remoteManifest, installedVersionCode, installedVersionName)
                stage = if (downloadedApkFile != null && isValidApkFile(downloadedApkFile)) {
                    ApkDownloadStage.READY_TO_INSTALL
                } else {
                    ApkDownloadStage.IDLE
                }

                if (newer) {
                    val key = currentRemoteVersionKey()
                    if (!silent || (autoUpdateEnabled && key != dismissedVersionKey)) {
                        showUpdatePopup = true
                    }
                } else if (!silent) {
                    checkedUpToDateNotice = true
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                if (!silent) {
                    stage = if (isValidApkFile(downloadedApkFile)) ApkDownloadStage.READY_TO_INSTALL else ApkDownloadStage.ERROR
                    errorMessage = e.localizedMessage ?: "Connection failed"
                }
            }
        }
    }

    private fun fetchLatestRemoteManifest(): RemoteVersionManifest? {
        val fromManifestJson = fetchJsonUrl(DEFAULT_VERSION_URL)?.let(::parseVersionManifest)
        val fromGitHubRelease = fetchJsonUrl(GITHUB_LATEST_RELEASE_API)?.let(::parseGitHubReleaseJson)
        return when {
            fromManifestJson != null && fromGitHubRelease != null -> {
                if (compareVersionNames(fromGitHubRelease.versionName, fromManifestJson.versionName) > 0) {
                    fromGitHubRelease
                } else {
                    fromManifestJson
                }
            }
            fromManifestJson != null -> fromManifestJson
            else -> fromGitHubRelease
        }
    }

    private fun fetchJsonUrl(url: String): String? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8_000
            readTimeout = 8_000
            instanceFollowRedirects = true
            requestMethod = "GET"
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Cache-Control", "no-cache")
            setRequestProperty("User-Agent", "BanglaLuduRoyal-Updater/2.4")
        }
        return try {
            if (conn.responseCode !in 200..299) null
            else conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }

    /** Starts downloading the official Release APK and automatically opens the installer upon completion. */
    fun startUpdateAndInstall() {
        if (stage == ApkDownloadStage.READY_TO_INSTALL && isValidApkFile(downloadedApkFile)) {
            installDownloadedApk()
            return
        }
        autoInstallWhenReady = true
        startApkDownload()
    }

    fun startApkDownload() {
        if (stage == ApkDownloadStage.DOWNLOADING) return
        val targetUrl = resolvedDownloadUrl()
        activeJob?.cancel()
        checkedUpToDateNotice = false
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
                    if (autoInstallWhenReady) {
                        autoInstallWhenReady = false
                        installDownloadedApk()
                    }
                } else {
                    file?.delete()
                    downloadedApkFile = null
                    autoInstallWhenReady = false
                    stage = ApkDownloadStage.ERROR
                    errorMessage = "Invalid or incomplete APK file"
                }
            } catch (ce: CancellationException) {
                cleanupActiveSystemDownload()
                autoInstallWhenReady = false
                stage = ApkDownloadStage.IDLE
                throw ce
            } catch (e: Exception) {
                cleanupActiveSystemDownload()
                autoInstallWhenReady = false
                stage = ApkDownloadStage.ERROR
                errorMessage = e.localizedMessage ?: "Download failed"
            }
        }
    }

    fun cancelDownload() {
        autoInstallWhenReady = false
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

    @Suppress("DEPRECATION")
    private fun hasMatchingSignatureWithInstalled(file: File): Boolean = try {
        val pm = appContext.packageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val installedInfo = pm.getPackageInfo(appContext.packageName, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)
            val archiveInfo = pm.getPackageArchiveInfo(file.absolutePath, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)
            val instCerts = installedInfo.signingInfo?.apkContentsSigners?.map { it.toByteArray().contentHashCode() }?.toSet()
            val archCerts = archiveInfo?.signingInfo?.apkContentsSigners?.map { it.toByteArray().contentHashCode() }?.toSet()
            if (instCerts.isNullOrEmpty() || archCerts.isNullOrEmpty()) true else instCerts.intersect(archCerts).isNotEmpty()
        } else {
            val installedInfo = pm.getPackageInfo(appContext.packageName, android.content.pm.PackageManager.GET_SIGNATURES)
            val archiveInfo = pm.getPackageArchiveInfo(file.absolutePath, android.content.pm.PackageManager.GET_SIGNATURES)
            val instCerts = installedInfo.signatures?.map { it.toByteArray().contentHashCode() }?.toSet()
            val archCerts = archiveInfo?.signatures?.map { it.toByteArray().contentHashCode() }?.toSet()
            if (instCerts.isNullOrEmpty() || archCerts.isNullOrEmpty()) true else instCerts.intersect(archCerts).isNotEmpty()
        }
    } catch (_: Exception) {
        true
    }

    private fun installFileInternal(file: File): Boolean {
        if (!canInstallPackages()) {
            pendingInstallAfterPermission = true
            stage = ApkDownloadStage.NEEDS_INSTALL_PERMISSION
            openUnknownSourcesSettings()
            return false
        }
        if (!hasMatchingSignatureWithInstalled(file)) {
            stage = ApkDownloadStage.ERROR
            errorMessage = "পুরোনো ভার্সনের সিগনেচার আলাদা — শুধু একবার আগের অ্যাপটি Uninstall করে নতুন APK ইনস্টল করুন (এরপর থেকে সব আপডেট সরাসরি ইনস্টল হবে)।"
            return false
        }
        return try {
            val contentUri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                file,
            )
            @Suppress("DEPRECATION")
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
                addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP,
                )
            }
            appContext.startActivity(installIntent)
            showUpdatePopup = false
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
                    .setTitle("বাংলা লুডু রয়্যাল আপডেট")
                    .setDescription("Downloading update…")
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
                    setRequestProperty("User-Agent", "BanglaLuduRoyal-Updater/2.4")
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
