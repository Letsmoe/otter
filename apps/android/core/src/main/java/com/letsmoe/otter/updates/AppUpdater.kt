package com.letsmoe.otter.updates

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import com.letsmoe.otter.AppScope
import com.letsmoe.otter.core.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.cancellation.CancellationException

private const val TAG = "OtterUpdater"
private const val TIMEOUT_MILLISECONDS = 15_000
// A TV keeps the app running for weeks, so once per start is not enough there.
private const val CHECK_INTERVAL_MILLISECONDS = 6 * 60 * 60_000L
private const val UPDATES_DIRECTORY = "updates"
private const val APK_FILE = "otter-update.apk"

/** A published release with an APK attached; [build] is the APK's versionCode when its name tells it. */
data class AppRelease(
    val version: String,
    val build: Int?,
    val apkUrl: String,
    val apkSize: Long,
    val channel: UpdateChannel,
) {
    /** "0.0.4" for releases, "nightly build 61" for nightly builds. */
    fun displayName(): String {
        if (channel == UpdateChannel.NIGHTLY && build != null) {
            return "nightly build $build"
        }
        return version.removePrefix("v")
    }
}

sealed interface UpdateState {
    data object None : UpdateState
    data class Available(val release: AppRelease) : UpdateState
    data class Downloading(val release: AppRelease, val progress: Float) : UpdateState
    data class ReadyToInstall(val release: AppRelease, val apk: File) : UpdateState
    data class Failed(val release: AppRelease, val message: String) : UpdateState
}

enum class UpdateCheck { NEWER, CURRENT, UNREACHABLE }

/**
 * Installs new versions from the repository's GitHub releases: checks the chosen channel when the
 * app opens, downloads its APK on request and hands it to Android's package installer.
 */
object AppUpdater {

    private val mutableState = MutableStateFlow<UpdateState>(UpdateState.None)
    val state: StateFlow<UpdateState> = mutableState

    /** False for a local build (no CI build number): it has the debug key, so no published APK installs over it. */
    val canUpdate: Boolean get() = BuildConfig.BUILD_NUMBER != 0

    private var checkedAt: Long? = null

    /** Looks for an update unless one is already on its way or GitHub answered a few hours ago. */
    fun checkForUpdate() {
        val lastCheck = checkedAt
        if (!canUpdate || mutableState.value != UpdateState.None) {
            return
        }
        if (lastCheck != null && SystemClock.elapsedRealtime() - lastCheck < CHECK_INTERVAL_MILLISECONDS) {
            return
        }
        AppScope.launch { checkNow() }
    }

    /** Looks for an update right away and offers it through [state]. */
    suspend fun checkNow(): UpdateCheck {
        val release = fetchNewest(UpdateSettings.channel) ?: return UpdateCheck.UNREACHABLE
        checkedAt = SystemClock.elapsedRealtime()
        if (!isNewerThanInstalled(release, BuildConfig.BUILD_NUMBER, BuildConfig.VERSION_NAME)) {
            return UpdateCheck.CURRENT
        }
        mutableState.value = UpdateState.Available(release)
        return UpdateCheck.NEWER
    }

    /** The newest build on [channel]; null when there is none or GitHub can't be reached. */
    suspend fun fetchNewest(channel: UpdateChannel): AppRelease? = withContext(Dispatchers.IO) {
        try {
            val connection = openConnection("${BuildConfig.UPDATE_API}/${channel.releasePath}")
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                connection.disconnect()
                return@withContext null
            }
            val body = connection.inputStream.bufferedReader().use { reader -> reader.readText() }
            connection.disconnect()
            parseRelease(JSONObject(body), channel)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Log.w(TAG, "update check failed", error)
            null
        }
    }

    fun dismiss() {
        mutableState.value = UpdateState.None
    }

    fun downloadAndInstall(context: Context, release: AppRelease) {
        val applicationContext = context.applicationContext
        AppScope.launch {
            mutableState.value = UpdateState.Downloading(release, 0f)
            try {
                val apk = downloadApk(applicationContext, release)
                mutableState.value = UpdateState.ReadyToInstall(release, apk)
                install(applicationContext, apk)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Log.w(TAG, "update download failed", error)
                mutableState.value = UpdateState.Failed(release, "Download failed")
            }
        }
    }

    /**
     * Opens the system installer. Without the "install unknown apps" permission it opens that
     * setting instead; the banner keeps the downloaded APK so the user can try again.
     */
    fun install(context: Context, apk: File) {
        if (!context.packageManager.canRequestPackageInstalls()) {
            openInstallPermission(context)
            return
        }
        val apkUri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        val installer = Intent(Intent.ACTION_VIEW)
            .setDataAndType(apkUri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(installer)
    }

    /** Opens the setting for this app; a TV may only have the list of all apps, or neither. */
    private fun openInstallPermission(context: Context) {
        val screens = listOf(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")),
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES),
            Intent(Settings.ACTION_SETTINGS),
        )
        for (screen in screens) {
            try {
                context.startActivity(screen.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (error: ActivityNotFoundException) {
                Log.w(TAG, "no screen for ${screen.action}", error)
            }
        }
    }

    private suspend fun downloadApk(context: Context, release: AppRelease): File = withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, UPDATES_DIRECTORY)
        directory.mkdirs()
        val target = File(directory, APK_FILE)
        val partial = File(directory, "$APK_FILE.part")
        val connection = openConnection(release.apkUrl)
        if (connection.responseCode != HttpURLConnection.HTTP_OK) {
            connection.disconnect()
            throw IllegalStateException("HTTP ${connection.responseCode}")
        }
        connection.inputStream.use { input ->
            partial.outputStream().use { output -> copyWithProgress(input, output, release) }
        }
        connection.disconnect()
        if (!partial.renameTo(target)) {
            throw IllegalStateException("could not move the download into place")
        }
        target
    }

    private fun copyWithProgress(input: java.io.InputStream, output: java.io.OutputStream, release: AppRelease) {
        val buffer = ByteArray(64 * 1024)
        var copied = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) {
                return
            }
            output.write(buffer, 0, read)
            copied += read
            reportProgress(release, copied)
        }
    }

    private fun reportProgress(release: AppRelease, copied: Long) {
        if (release.apkSize <= 0) {
            return
        }
        // Whole percent steps only: the banner doesn't need an update per buffer.
        val progress = (copied * 100 / release.apkSize).coerceIn(0, 100) / 100f
        val current = mutableState.value
        if (current is UpdateState.Downloading && current.progress == progress) {
            return
        }
        mutableState.value = UpdateState.Downloading(release, progress)
    }

    private fun openConnection(url: String): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MILLISECONDS
        connection.readTimeout = TIMEOUT_MILLISECONDS
        connection.instanceFollowRedirects = true
        return connection
    }
}

/** The release's tag and this app's APK; null for releases without one. */
private fun parseRelease(release: JSONObject, channel: UpdateChannel): AppRelease? {
    val assets = release.optJSONArray("assets") ?: return null
    for (index in 0 until assets.length()) {
        val asset = assets.getJSONObject(index)
        val name = asset.optString("name")
        if (UpdateSettings.app.owns(name)) {
            return AppRelease(
                version = release.getString("tag_name"),
                build = buildNumberOf(name),
                apkUrl = asset.getString("browser_download_url"),
                apkSize = asset.optLong("size"),
                channel = channel,
            )
        }
    }
    return null
}
