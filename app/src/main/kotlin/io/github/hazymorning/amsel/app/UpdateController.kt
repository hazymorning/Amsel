package io.github.hazymorning.amsel.app

import co.touchlab.kermit.Logger
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.api.MaJson
import io.github.hazymorning.amsel.data.copyTo
import io.github.hazymorning.amsel.data.fill
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

sealed interface UpdateState {
    data object Unknown : UpdateState

    data object Checking : UpdateState

    data object Newest : UpdateState

    /** [apk] is the download URL; [size] is 0 where GitHub does not say. */
    data class Available(val version: String, val apk: String, val size: Long) : UpdateState

    data class Downloading(val update: Available, val share: Float) : UpdateState

    data object Failed : UpdateState
}

/** Never in the background: only when asked in Settings, and once at the app's start if turned on. */
class UpdateController(
    private val http: OkHttpClient,
    private val current: String,
    private val messages: MessageController,
    private val scope: CoroutineScope,
    private val inFront: StateFlow<Boolean>,
    private val folder: File,
    private val isOurs: (File) -> Boolean,
    private val installApk: (File, String) -> Unit,
) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Unknown)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    @Volatile private var downloaded: Pair<String, File>? = null

    /** A download the previous run left behind is deleted: it is installed by now, or was not wanted. */
    fun checkAtStart(enabled: suspend () -> Boolean) {
        scope.launch {
            withContext(Dispatchers.IO) { folder.deleteRecursively() }
            if (!enabled()) return@launch
            val found = fetchLatest() as? UpdateState.Available ?: return@launch
            val action = MessageAction(R.string.update) {
                messages.show(R.string.update_downloading, found.version)
                install(found)
            }
            messages.post(Message(R.string.update_out, found.version, action))
        }
    }

    fun checkNow() {
        if (_state.value == UpdateState.Checking || _state.value is UpdateState.Downloading) return
        scope.launch { fetchLatest() }
    }

    fun install(update: UpdateState.Available) {
        if (_state.value is UpdateState.Downloading) return
        _state.value = UpdateState.Downloading(update, 0f)
        scope.launch {
            val apk = downloaded?.takeIf { (version, file) -> version == update.version && file.isFile }?.second
                ?: try {
                    download(update).also { downloaded = update.version to it }
                } catch (e: IOException) {
                    log.w(e) { "The update was not downloaded" }
                    null
                }
            _state.value = update
            if (apk == null) {
                messages.show(R.string.update_not_downloaded, update.version) { install(update) }
            } else if (!withContext(Dispatchers.IO) { isOurs(apk) }) {
                // Another app's name or another key: Android would install it beside Amsel, or refuse it.
                downloaded = null
                folder.deleteRecursively()
                messages.show(R.string.update_not_ours, update.version)
            } else {
                inFront.first { it }
                try {
                    withContext(Dispatchers.IO) { installApk(apk, update.version) }
                } catch (e: IOException) {
                    log.w(e) { "The update was not installed" }
                    messages.show(R.string.update_not_installed, update.version) { install(update) }
                }
            }
        }
    }

    fun confirm(open: () -> Boolean) {
        scope.launch {
            inFront.first { it }
            if (!open()) messages.show(R.string.error_no_installer)
        }
    }

    fun notInstalled(version: String) {
        val update = (_state.value as? UpdateState.Available)?.takeIf { it.version == version }
        messages.show(R.string.update_not_installed, version, update?.let { { install(it) } })
    }

    private suspend fun download(update: UpdateState.Available): File = withContext(Dispatchers.IO) {
        if (!isRelease(update.apk)) throw IOException("Not one of Amsel's releases: ${update.apk}")
        folder.deleteRecursively()
        File(folder, "amsel.apk").apply { fill { part -> fetch(update, part) } }
    }

    private suspend fun fetch(update: UpdateState.Available, part: File) =
        http.newCall(Request.Builder().url(update.apk).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("GitHub answered ${response.code}")
            val total = response.body.contentLength().takeIf { it > 0 } ?: update.size
            var told = 0f
            part.outputStream().use { output ->
                response.body.byteStream().copyTo(output) { done ->
                    if (done > MAX_BYTES) throw IOException("The update is larger than an APK can be")
                    val share = if (total > 0) (done.toFloat() / total).coerceAtMost(1f) else 0f
                    if (share - told >= STEP) {
                        told = share
                        _state.value = UpdateState.Downloading(update, share)
                    }
                }
            }
            if (update.size > 0 && part.length() != update.size) {
                throw IOException("Cut short at ${part.length()} of ${update.size} bytes")
            }
        }

    private suspend fun fetchLatest(): UpdateState {
        _state.value = UpdateState.Checking
        val found = try {
            latest()
        } catch (e: IOException) {
            log.w(e) { "The newest version is not known" }
            UpdateState.Failed
        } catch (e: SerializationException) {
            log.w(e) { "The newest version is not known" }
            UpdateState.Failed
        }
        _state.value = found
        return found
    }

    private suspend fun latest(): UpdateState = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(LATEST).header("Accept", "application/vnd.github+json").build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("GitHub answered ${response.code}")
            val release = MaJson.decodeFromString(Release.serializer(), response.body.string())
            val version = release.tag.removePrefix("v")
            val apk = release.assets.firstOrNull { it.name.endsWith(".apk") }
            if (apk != null && isNewer(version, current)) {
                UpdateState.Available(version, apk.url, apk.size)
            } else {
                UpdateState.Newest
            }
        }
    }

    @Serializable
    private data class Release(@SerialName("tag_name") val tag: String, val assets: List<Asset> = emptyList())

    @Serializable
    private data class Asset(val name: String, @SerialName("browser_download_url") val url: String, val size: Long = 0)

    private companion object {
        val log = Logger.withTag("Updates")
        const val REPOSITORY = "hazymorning/Amsel"
        const val LATEST = "https://api.github.com/repos/$REPOSITORY/releases/latest"

        // Compares the parsed path, with dot segments resolved, not the URL text.
        fun isRelease(url: String): Boolean {
            val parsed = url.toHttpUrlOrNull() ?: return false
            return parsed.isHttps && parsed.host == "github.com" &&
                parsed.encodedPath.startsWith("/$REPOSITORY/releases/download/")
        }

        // Far over the 15 MB an APK may take (rule 6): what is larger is not Amsel.
        const val MAX_BYTES = 64L * 1024 * 1024
        const val STEP = 0.02f
    }
}

/** By each number in turn: 1.10 comes after 1.9. */
internal fun isNewer(candidate: String, current: String): Boolean {
    val (a, b) = listOf(candidate, current).map { version -> version.split('.').map { it.toIntOrNull() ?: 0 } }
    for (i in 0 until maxOf(a.size, b.size)) {
        val order = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
        if (order != 0) return order > 0
    }
    return false
}
