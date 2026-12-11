package com.music.bitchord.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.music.bitchord.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

/**
 * Auva ships as a sideloaded APK off GitHub Releases rather than through
 * a store, so there's nothing to push an update notice on its own — this
 * polls the repo's "latest release" once per launch and compares its tag
 * against the running build.
 *
 * The update itself is also handled here: the release's `.apk` asset is
 * downloaded into the app's cache and handed to the system package installer,
 * so the whole round trip stays inside the app instead of bouncing out to a
 * browser.
 */
object AppUpdateChecker {

    data class UpdateInfo(
        val version: String,
        val releaseUrl: String,
        val apkUrl: String?,
        /** SHA-256 GitHub published for the asset, without the `sha256:` prefix. */
        val apkSha256: String? = null,
        val apkSize: Long? = null,
        /** The release's own Markdown body, shown as this update's "what's new". */
        val notes: String?,
    )

    internal data class UpdateAsset(
        val name: String,
        val url: String,
        val sha256: String?,
        val size: Long?,
    )

    private const val CACHE_SUBDIR = "updates"

    private const val RELEASES_URL =
        "https://api.github.com/repos/zeen112/Auva/releases?per_page=10"
    private val RAW_BASE =
        "https://raw.githubusercontent.com/zeen112/Auva/${BuildConfig.UPDATE_CHANNEL}"
    private val VERSION_FILE_URL = "$RAW_BASE/build.gradle.kts"
    /** A hand-published manifest: versionCode is authoritative when present. */
    private val VERSION_MANIFEST_URL = "$RAW_BASE/version.json"
    private const val ACTIONS_URL =
        "https://github.com/zeen112/Auva/actions/workflows/android.yml"

    private val json = Json { ignoreUnknownKeys = true }

    private val _available = MutableStateFlow<UpdateInfo?>(null)
    val available = _available.asStateFlow()

    /** Where this update's APK download currently stands, for the dialog's progress row. */
    sealed interface DownloadState {
        data object Idle : DownloadState
        data class Downloading(val fraction: Float) : DownloadState
        data class Ready(val file: File) : DownloadState
        data class Failed(val message: String) : DownloadState
    }

    private val _download = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val download = _download.asStateFlow()

    /** Set from the UI thread when the user cancels; polled between network reads. */
    @Volatile
    private var downloadCancelled = false

    suspend fun check() = withContext(Dispatchers.IO) {
        runCatching {
            // Releases are the only place an APK is publicly downloadable, so
            // they are read first. `latest` answers 404 while the repo has no
            // release at all, which the old code treated as "up to date" by
            // silence; now an absent release falls through to the version
            // file instead of pretending there is nothing newer.
            val releases = fetchJson(RELEASES_URL)?.let { element ->
                (element as? kotlinx.serialization.json.JsonArray)
                    ?.mapNotNull { it as? JsonObject }
                    .orEmpty()
            }.orEmpty()
            val best = releases
                .mapNotNull { release ->
                    val tag = release["tag_name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    val version = tag.removePrefix("v")
                    // A release tag ends in the build's versionCode (see the
                    // android workflow), so the installed build is compared by
                    // the same number Android uses rather than by name alone.
                    val code = Regex("""\.(\d{6,})$""").find(version)
                        ?.groupValues?.get(1)?.toLongOrNull()
                    Triple(version, release, code)
                }
                .filter { (version, _, code) ->
                    if (code != null) code > BuildConfig.VERSION_CODE
                    else isNewer(version, BuildConfig.VERSION_NAME)
                }
                .maxByOrNull { (version, _, code) ->
                    code ?: parseVersion(version).parts.fold(0L) { acc, part -> acc * 1000 + part }
                }
            if (best != null) {
                val (version, release, code) = best
                val url = release["html_url"]?.jsonPrimitive?.contentOrNull ?: ACTIONS_URL
                val asset = selectUpdateApk(release, Build.SUPPORTED_ABIS.toList(), BuildConfig.UPDATE_APK_PREFIX)
                _available.value = UpdateInfo(
                    version = if (code != null) version.substringBeforeLast('.') else version,
                    releaseUrl = url,
                    apkUrl = asset?.url,
                    apkSha256 = asset?.sha256,
                    apkSize = asset?.size,
                    notes = release["body"]?.jsonPrimitive?.contentOrNull,
                )
                return@runCatching
            }
            // No release (or none newer): a published version manifest is the
            // next signal. versionCode is the one number that changes with
            // every shipped build, so it can't go stale the way a version
            // name does; apkUrl is optional and may point anywhere public.
            val manifest = fetchJson(VERSION_MANIFEST_URL) as? JsonObject
            if (manifest != null) {
                val code = manifest["versionCode"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
                if (code > BuildConfig.VERSION_CODE) {
                    val name = manifest["versionName"]?.jsonPrimitive?.contentOrNull
                        ?.takeIf { it.isNotBlank() }
                        ?: code.toString()
                    _available.value = UpdateInfo(
                        version = name,
                        releaseUrl = manifest["releaseUrl"]?.jsonPrimitive?.contentOrNull ?: ACTIONS_URL,
                        apkUrl = manifest["apkUrl"]?.jsonPrimitive?.contentOrNull,
                        apkSha256 = manifest["apkSha256"]?.jsonPrimitive?.contentOrNull,
                        apkSize = manifest["apkSize"]?.jsonPrimitive?.contentOrNull?.toLongOrNull(),
                        notes = manifest["notes"]?.jsonPrimitive?.contentOrNull
                            ?: "Versi $name sudah tersedia.",
                    )
                    return@runCatching
                }
            }
            // Still nothing: the version in the source is the last signal.
            // versionCode is compared too, because many builds share one
            // versionName and a name-only check would call them all current.
            val raw = fetchText(VERSION_FILE_URL) ?: return@runCatching
            val declaredCode = Regex("""bitchordVersionCode"\]\s*=\s*(\d+)""")
                .find(raw)?.groupValues?.get(1)?.toLongOrNull()
            val declaredName = Regex("""bitchordVersionName"\]\s*=\s*"([^"]+)"""")
                .find(raw)?.groupValues?.get(1)
            val currentCode = BuildConfig.VERSION_CODE.toLong()
            val newer = when {
                declaredCode != null && declaredCode > currentCode -> true
                declaredCode == currentCode && declaredName != null ->
                    isNewer(declaredName, BuildConfig.VERSION_NAME)
                declaredCode == null && declaredName != null ->
                    isNewer(declaredName, BuildConfig.VERSION_NAME)
                else -> false
            }
            if (newer) {
                val declared = declaredName ?: "code ${declaredCode ?: 0}"
                _available.value = UpdateInfo(
                    version = declared,
                    releaseUrl = ACTIONS_URL,
                    apkUrl = null,
                    notes = "Versi $declared sudah ada di repo. Unduh APK terbaru dari halaman build.",
                )
            } else {
                _available.value = null
            }
        }
    }

    private fun fetchJson(url: String): kotlinx.serialization.json.JsonElement? {
        val body = fetchText(url) ?: return null
        return runCatching { json.parseToJsonElement(body) }.getOrNull()
    }

    private fun fetchText(url: String): String? = runCatching {
        val request = Request.Builder().url(url)
            .header("Accept", "application/vnd.github+json")
            .build()
        Http.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) null else response.body?.string()
        }
    }.getOrNull()

    /**
     * Wipes any APK left over from a previous run. Called once at cold start
     * so a downloaded update is only ever "Install Now" for the session that
     * downloaded it — the next launch starts clean rather than trying to work
     * out whether a leftover file is still good.
     */
    suspend fun clearCache(context: Context) = withContext(Dispatchers.IO) {
        File(context.cacheDir, CACHE_SUBDIR).listFiles()?.forEach { it.delete() }
    }

    /**
     * Pick this device's APK: its own ABI split first, then the universal file.
     * A release with neither leaves [UpdateInfo.apkUrl] null, so the UI falls
     * back to the releases page instead of downloading an APK this device
     * cannot install. Every asset's published digest and size travel with it
     * so the download can be verified before the installer sees it.
     */
    internal fun selectUpdateApk(
        release: JsonObject,
        supportedAbis: List<String>,
        prefix: String,
    ): UpdateAsset? {
        val apks = release["assets"]?.jsonArray
            ?.mapNotNull { it as? JsonObject }
            ?.mapNotNull { asset ->
                val name = asset["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val url = asset["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                // Match by what the file IS, not only by its prefix: the
                // phone APK is shipped as "Uva-prod-arm64-v8a.apk" by hand
                // and "app-prod-...-release.apk" by CI, and the old
                // startsWith("Auva-") filter silently dropped both. TV
                // builds are the ones excluded by name.
                val looksLikeApk = name.endsWith(".apk", ignoreCase = true)
                val isTv = name.contains("tv", ignoreCase = true)
                val ours = looksLikeApk && !isTv &&
                    asset["state"]?.jsonPrimitive?.contentOrNull == "uploaded"
                if (!ours) return@mapNotNull null
                val digest = asset["digest"]?.jsonPrimitive?.contentOrNull
                    ?.removePrefix("sha256:")
                    ?.takeIf { it.length == 64 }
                val size = asset["size"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                UpdateAsset(name, url, digest, size)
            }
            .orEmpty()

        for (abi in supportedAbis) {
            apks.firstOrNull {
                it.name.startsWith(prefix, ignoreCase = true) &&
                    it.name.contains(abi, ignoreCase = true)
            }?.let { return it }
        }
        for (abi in supportedAbis) {
            apks.firstOrNull { it.name.contains(abi, ignoreCase = true) }?.let { return it }
        }
        return apks.firstOrNull { asset ->
            KNOWN_ABIS.none { asset.name.contains(it, ignoreCase = true) } &&
                asset.name.substringBeforeLast('.').substringAfter(prefix).none { it == '_' }
        }
    }

    private val KNOWN_ABIS = listOf(
        "arm64-v8a", "armeabi-v7a", "armeabi", "x86_64", "x86", "riscv64", "mips",
    )

    /**
     * Streams the current update's APK into the app cache, reporting progress
     * through [download]. A finished file survives a cancelled dialog: until
     * the state is reset, "Install Now" comes straight back without a second
     * download.
     */
    suspend fun downloadApk(context: Context): Unit = withContext(Dispatchers.IO) {
        if (_download.value is DownloadState.Downloading) return@withContext
        val info = _available.value ?: return@withContext
        val url = info.apkUrl ?: return@withContext
        downloadCancelled = false
        _download.value = DownloadState.Downloading(0f)

        runCatching {
            val dir = File(context.cacheDir, CACHE_SUBDIR).apply { mkdirs() }
            // Drop anything left over from an earlier attempt.
            dir.listFiles()?.forEach { it.delete() }
            val safeVersion = info.version.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val target = File(dir, "Auva-$safeVersion.apk")

            val request = Request.Builder().url(url).build()
            val digest = MessageDigest.getInstance("SHA-256")
            var readTotal = 0L
            Http.client.newCall(request).execute().use { response ->
                check(response.isSuccessful) { "Download failed: HTTP ${response.code}" }
                val body = response.body ?: error("Empty download body")
                val total = body.contentLength().takeIf { it > 0 }

                body.byteStream().use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            if (downloadCancelled) {
                                target.delete()
                                _download.value = DownloadState.Idle
                                return@withContext
                            }
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            readTotal += read
                            total?.let {
                                _download.value =
                                    DownloadState.Downloading((readTotal.toFloat() / it).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
            val expectedSize = info.apkSize
            val failure = when {
                expectedSize != null && readTotal != expectedSize -> "Downloaded APK size does not match the release"
                info.apkSha256 != null && !info.apkSha256.equals(actual, ignoreCase = true) ->
                    "Downloaded APK failed its SHA-256 check"
                else -> null
            }
            if (failure != null) {
                // Never leave a file that failed verification where a later
                // install could pick it up.
                target.delete()
                error(failure)
            }
            if (downloadCancelled) {
                target.delete()
                _download.value = DownloadState.Idle
                return@withContext
            }
            _download.value = DownloadState.Ready(target)
        }.onFailure { error ->
            _download.value = if (downloadCancelled) {
                DownloadState.Idle
            } else {
                DownloadState.Failed(error.message ?: "Download failed")
            }
        }
    }

    /** Stops an in-flight download; the next read loop sees this and bails. */
    fun cancelDownload() {
        downloadCancelled = true
    }

    /** Back to square one after a failure, so the dialog offers Download again. */
    fun resetDownload() {
        _download.value = DownloadState.Idle
    }

    /**
     * Hands a downloaded APK to the system installer.
     *
     * Sideloaded apps need the user's blessing per app ("install unknown apps");
     * without it the installer intent silently does nothing on most ROMs, so
     * the user is sent to that one switch first and taps Install again after.
     * Some TV builds have no such settings screen; there the installer is
     * launched anyway and shows its own "not allowed" prompt with a way in.
     */
    fun installApk(context: Context, file: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val opened = runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                        .setData(Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }.isSuccess || runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }.isSuccess
            if (opened) return
        }
        // Digest and size are checked before this point; also refuse an APK
        // that is a different package, which would otherwise hand the user a
        // silent failed install after a 100 MB download.
        //
        // Reported through the download state, never thrown: both the phone
        // and TV dialogs call this straight from a click handler, so an
        // exception here would crash the app (e.g. a dev build offered the
        // release package).
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val archive = runCatching {
            context.packageManager.getPackageArchiveInfo(file.absolutePath, flags)
        }.getOrNull()
        if (!isExpectedPackage(archive?.packageName, context.packageName)) {
            file.delete()
            _download.value = DownloadState.Failed("Downloaded APK is not ${context.packageName}")
            return
        }
        val installed = runCatching {
            context.packageManager.getPackageInfo(context.packageName, flags)
        }.getOrNull()
        val archiveCode = archive?.versionCodeLong() ?: -1L
        val installedCode = installed?.versionCodeLong() ?: -1L
        if (archiveCode <= installedCode) {
            file.delete()
            _download.value = DownloadState.Failed("Downloaded APK is not newer than the installed one")
            return
        }
        val archiveSigs = archive?.signingCertificates()
        val installedSigs = installed?.signingCertificates()
        if (archiveSigs.isNullOrEmpty() || installedSigs.isNullOrEmpty() || archiveSigs != installedSigs) {
            file.delete()
            _download.value = DownloadState.Failed("Downloaded APK is signed with a different key")
            return
        }
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull()
        if (uri == null) {
            _download.value = DownloadState.Failed("APK tidak bisa dibagikan ke pemasang")
            return
        }
        val started = runCatching {
            context.startActivity(
                Intent(Intent.ACTION_INSTALL_PACKAGE)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
                    .putExtra(Intent.EXTRA_RETURN_RESULT, true)
                    .addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_ACTIVITY_NEW_TASK,
                    ),
            )
        }.isSuccess
        if (!started) {
            _download.value = DownloadState.Failed("Tidak ada pemasang APK di perangkat ini")
        }
    }

    /** Whether a downloaded APK's package is the one installed; an unreadable archive is not. */
    internal fun isExpectedPackage(archivePackage: String?, ownPackage: String): Boolean =
        archivePackage != null && archivePackage == ownPackage

    private fun PackageInfo.versionCodeLong(): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            longVersionCode
        } else {
            @Suppress("DEPRECATION")
            versionCode.toLong()
        }

    private fun PackageInfo.signingCertificates(): Set<Signature>? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            signingInfo?.apkContentsSigners?.toSet()
        } else {
            @Suppress("DEPRECATION")
            signatures?.toSet()
        }

    /** A version split into its numeric dotted parts and whether it carries a "-suffix" (e.g. "-beta2"). */
    private data class ParsedVersion(val parts: List<Int>, val isPreRelease: Boolean)

    private fun parseVersion(raw: String): ParsedVersion {
        val dash = raw.indexOf('-')
        val base = if (dash >= 0) raw.substring(0, dash) else raw
        return ParsedVersion(base.split(".").map { it.toIntOrNull() ?: 0 }, dash >= 0)
    }

    /**
     * Numeric, dot-separated comparison — "1.10" outranks "1.9" — with one
     * extra rule: a "-betaN" build (see the debug build type's
     * `versionNameSuffix` in app/build.gradle.kts) is treated as older than a
     * plain release of the same numbers, since the beta by definition predates
     * the tag it was testing toward. Without this, a beta and the release it
     * matches compare equal and testers never get nudged onto the real build.
     */
    private fun isNewer(latest: String, current: String): Boolean {
        val l = parseVersion(latest)
        val c = parseVersion(current)
        for (i in 0 until maxOf(l.parts.size, c.parts.size)) {
            val a = l.parts.getOrElse(i) { 0 }
            val b = c.parts.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return c.isPreRelease && !l.isPreRelease
    }
}
