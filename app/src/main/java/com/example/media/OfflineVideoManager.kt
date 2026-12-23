package com.example.media

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.AesCipherDataSink
import androidx.media3.datasource.AesCipherDataSource
import androidx.media3.datasource.DataSink
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.FileDataSource
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.drm.DrmSessionEventListener
import androidx.media3.exoplayer.drm.OfflineLicenseHelper
import androidx.media3.exoplayer.offline.DefaultDownloadIndex
import androidx.media3.exoplayer.offline.DefaultDownloaderFactory
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadHelper
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadNotificationHelper
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import com.example.model.Lecture
import com.example.notifications.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

enum class VaultDownloadStatus {
    NOT_DOWNLOADED,
    QUEUED,
    DOWNLOADING,
    COMPLETED,
    FAILED
}

data class VaultDownloadInfo(
    val lectureId: String,
    val courseId: String = "",
    val status: VaultDownloadStatus,
    val percentDownloaded: Float = 0f,
    val bytesDownloaded: Long = 0L,
    val hasWidevineOfflineKey: Boolean = false,
)

/**
 * Manages protected streaming and AES-256 encrypted internal-storage offline lesson downloads for Repeateck.
 * Downloads remain strictly inside context.filesDir/vault_cache_v2 (never exposed to Gallery or Share).
 */
@OptIn(UnstableApi::class)
class OfflineVideoManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val cryptoManager = VaultCryptoManager(context)
    val isCacheEncryptionActive: Boolean = true

    private val mediaCacheKey: ByteArray by lazy {
        cryptoManager.getOrCreateMediaCacheKey()
    }

    val databaseProvider: StandaloneDatabaseProvider by lazy {
        StandaloneDatabaseProvider(context.applicationContext)
    }

    val vaultCacheDir: File by lazy {
        File(context.applicationContext.filesDir, "vault_cache_v2").apply { mkdirs() }
    }

    val downloadCache: SimpleCache by lazy {
        SimpleCache(vaultCacheDir, NoOpCacheEvictor(), databaseProvider)
    }

    val httpDataSourceFactory: DefaultHttpDataSource.Factory by lazy {
        DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(15_000)
    }

    private val encryptedCacheReadDataSourceFactory: DataSource.Factory by lazy {
        DataSource.Factory {
            AesCipherDataSource(mediaCacheKey, FileDataSource())
        }
    }

    private val encryptedCacheWriteDataSinkFactory: DataSink.Factory by lazy {
        val rawCacheSinkFactory = CacheDataSink.Factory()
            .setCache(downloadCache)
            .setFragmentSize(CacheDataSink.DEFAULT_FRAGMENT_SIZE)
        DataSink.Factory {
            AesCipherDataSink(mediaCacheKey, rawCacheSinkFactory.createDataSink())
        }
    }

    private val encryptedCacheDataSourceFactory: CacheDataSource.Factory by lazy {
        CacheDataSource.Factory()
            .setCache(downloadCache)
            .setUpstreamDataSourceFactory(httpDataSourceFactory)
            .setCacheReadDataSourceFactory(encryptedCacheReadDataSourceFactory)
            .setCacheWriteDataSinkFactory(encryptedCacheWriteDataSinkFactory)
    }

    val playbackDataSourceFactory: DataSource.Factory by lazy {
        CacheDataSource.Factory()
            .setCache(downloadCache)
            .setUpstreamDataSourceFactory(httpDataSourceFactory)
            .setCacheReadDataSourceFactory(encryptedCacheReadDataSourceFactory)
            .setCacheWriteDataSinkFactory(null)
    }

    val downloadNotificationHelper: DownloadNotificationHelper by lazy {
        DownloadNotificationHelper(context.applicationContext, NotificationHelper.DOWNLOADS_CHANNEL_ID)
    }

    val downloadManager: DownloadManager by lazy {
        val downloadIndex = DefaultDownloadIndex(databaseProvider)
        val executor = Executors.newFixedThreadPool(3)
        val downloaderFactory = DefaultDownloaderFactory(encryptedCacheDataSourceFactory, executor)
        DownloadManager(
            context.applicationContext,
            downloadIndex,
            downloaderFactory
        ).apply {
            maxParallelDownloads = 2
            addListener(object : DownloadManager.Listener {
                override fun onDownloadChanged(
                    downloadManager: DownloadManager,
                    download: Download,
                    finalException: Exception?
                ) {
                    refreshDownloadsSnapshot()
                }

                override fun onDownloadRemoved(downloadManager: DownloadManager, download: Download) {
                    refreshDownloadsSnapshot()
                }
            })
        }
    }

    private val _downloads = MutableStateFlow<Map<String, VaultDownloadInfo>>(emptyMap())
    val downloads: StateFlow<Map<String, VaultDownloadInfo>> = _downloads.asStateFlow()

    init {
        scope.launch {
            runCatching {
                val legacyDir = File(context.applicationContext.filesDir, "vault_cache")
                if (legacyDir.exists()) {
                    legacyDir.deleteRecursively()
                }
            }
            refreshDownloadsSnapshot()
            while (isActive) {
                val hasActive = _downloads.value.values.any {
                    it.status == VaultDownloadStatus.DOWNLOADING || it.status == VaultDownloadStatus.QUEUED
                }
                delay(if (hasActive) 600L else 2500L)
                if (hasActive) {
                    refreshDownloadsSnapshot()
                }
            }
        }
    }

    fun refreshDownloadsSnapshot() {
        val map = mutableMapOf<String, VaultDownloadInfo>()
        runCatching {
            val cursor = downloadManager.downloadIndex.getDownloads()
            cursor.use {
                while (it.moveToNext()) {
                    val dl = it.download
                    val status = when (dl.state) {
                        Download.STATE_COMPLETED -> VaultDownloadStatus.COMPLETED
                        Download.STATE_DOWNLOADING -> VaultDownloadStatus.DOWNLOADING
                        Download.STATE_QUEUED, Download.STATE_RESTARTING -> VaultDownloadStatus.QUEUED
                        Download.STATE_FAILED -> VaultDownloadStatus.FAILED
                        else -> VaultDownloadStatus.NOT_DOWNLOADED
                    }
                    map[dl.request.id] = VaultDownloadInfo(
                        lectureId = dl.request.id,
                        courseId = courseIdForLecture(dl.request.id),
                        status = status,
                        percentDownloaded = dl.percentDownloaded.coerceIn(0f, 100f),
                        bytesDownloaded = dl.bytesDownloaded,
                        hasWidevineOfflineKey = dl.request.keySetId != null
                    )
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "Unable to query DownloadIndex: ${err.message}")
        }
        _downloads.value = map
    }

    suspend fun downloadLectureToVault(
        lecture: Lecture,
        userId: String,
        onVaultCompleted: suspend (Boolean) -> Unit = {},
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val loc = com.example.i18n.LanguageManager.localizedContext(context)
        if (!lecture.allowOfflineVault) {
            return@withContext Result.failure(
                IllegalStateException(loc.getString(com.example.R.string.msg_offline_disabled_for_lesson))
            )
        }
        val resolvedUrl = resolvePlayableVideoUrl(lecture.videoUrl)
        if (resolvedUrl.isBlank()) {
            return@withContext Result.failure(
                IllegalArgumentException(loc.getString(com.example.R.string.msg_video_url_empty))
            )
        }

        return@withContext runCatching {
            val resolvedLecture = if (resolvedUrl == lecture.videoUrl) lecture else lecture.copy(videoUrl = resolvedUrl)
            val mediaItem = buildMediaItem(resolvedLecture, userId, forOffline = false)
            var keySetId: ByteArray? = null

            val isAdaptive = resolvedUrl.contains(".mpd", ignoreCase = true) ||
                resolvedUrl.contains(".m3u8", ignoreCase = true)

            val baseRequest: DownloadRequest = if (isAdaptive) {
                prepareAdaptiveDownloadRequest(resolvedLecture, mediaItem).also { req ->
                    keySetId = req.keySetId
                }
            } else {
                DownloadRequest.Builder(lecture.id, Uri.parse(resolvedUrl)).build()
            }
            val request = baseRequest
            rememberLectureCourse(lecture.id, lecture.courseId)

            cryptoManager.saveVaultLicense(
                lectureId = lecture.id,
                userId = userId,
                drmScheme = lecture.drmScheme,
                keySetId = keySetId
            )

            DownloadService.sendAddDownload(
                context.applicationContext,
                LessonDownloadService::class.java,
                request,
                false
            )
            refreshDownloadsSnapshot()
            onVaultCompleted(true)
        }.onFailure { err ->
            Log.e(TAG, "Offline download failed for ${lecture.id}", err)
        }
    }

    private suspend fun prepareAdaptiveDownloadRequest(
        lecture: Lecture,
        mediaItem: MediaItem
    ): DownloadRequest {
        return kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            val helper = DownloadHelper.Factory()
                .setRenderersFactory(DefaultRenderersFactory(context.applicationContext))
                .setDataSourceFactory(httpDataSourceFactory)
                .create(mediaItem)

            helper.prepare(object : DownloadHelper.Callback {
                override fun onPrepared(helper: DownloadHelper, tracksInfoInitialized: Boolean) {
                    var keySetId: ByteArray? = null
                    val licenseUrl = lecture.drmLicenseUrl
                    if (!licenseUrl.isNullOrBlank()) {
                        runCatching {
                            val format = (0 until helper.periodCount).firstNotNullOfOrNull { period ->
                                val groups = helper.getTrackGroups(period)
                                (0 until groups.length).firstNotNullOfOrNull { g ->
                                    val group = groups.get(g)
                                    (0 until group.length).firstNotNullOfOrNull { t ->
                                        val fmt = group.getFormat(t)
                                        if (fmt.drmInitData != null) fmt else null
                                    }
                                }
                            }
                            if (format != null) {
                                val offlineLicenseHelper = OfflineLicenseHelper.newWidevineInstance(
                                    licenseUrl,
                                    httpDataSourceFactory,
                                    DrmSessionEventListener.EventDispatcher()
                                )
                                try {
                                    keySetId = offlineLicenseHelper.downloadLicense(format)
                                } finally {
                                    offlineLicenseHelper.release()
                                }
                            }
                        }.onFailure { err ->
                            Log.w(TAG, "Offline license acquisition fallback: ${err.message}")
                        }
                    }

                    val baseRequest = helper.getDownloadRequest(lecture.id, null)
                    val finalRequest = if (keySetId != null) {
                        baseRequest.copyWithKeySetId(keySetId)
                    } else {
                        baseRequest
                    }
                    helper.release()
                    if (cont.isActive) {
                        cont.resumeWith(Result.success(finalRequest))
                    }
                }

                override fun onPrepareError(helper: DownloadHelper, e: IOException) {
                    helper.release()
                    Log.w(TAG, "DownloadHelper prepare fallback to direct request: ${e.message}")
                    if (cont.isActive) {
                        cont.resumeWith(
                            Result.success(
                                DownloadRequest.Builder(lecture.id, Uri.parse(lecture.videoUrl)).build()
                            )
                        )
                    }
                }
            })
        }
    }

    fun removeLectureFromVault(lectureId: String) {
        DownloadService.sendRemoveDownload(
            context.applicationContext,
            LessonDownloadService::class.java,
            lectureId,
            false
        )
        cryptoManager.removeVaultLicense(lectureId)
        courseMapPrefs.edit().remove(lectureId).apply()
        refreshDownloadsSnapshot()
    }

    private val courseMapPrefs by lazy {
        context.applicationContext.getSharedPreferences("vault_lecture_courses", Context.MODE_PRIVATE)
    }

    private fun rememberLectureCourse(lectureId: String, courseId: String) {
        if (courseId.isNotBlank()) {
            courseMapPrefs.edit().putString(lectureId, courseId).apply()
        }
    }

    private fun courseIdForLecture(lectureId: String): String =
        courseMapPrefs.getString(lectureId, "").orEmpty()

    /** Remove every download belonging to a deleted course. */
    fun purgeCourseDownloads(courseId: String) {
        if (courseId.isBlank()) return
        refreshDownloadsSnapshot()
        _downloads.value.values
            .filter { it.courseId == courseId }
            .forEach { removeLectureFromVault(it.lectureId) }
    }

    /** Remove downloads whose course no longer exists / is not enrolled. */
    fun purgeDownloadsNotInCourses(validCourseIds: Set<String>) {
        refreshDownloadsSnapshot()
        _downloads.value.values
            .filter { it.courseId.isNotBlank() && it.courseId !in validCourseIds }
            .forEach { removeLectureFromVault(it.lectureId) }
    }

    fun buildMediaItem(lecture: Lecture, userId: String, forOffline: Boolean = true): MediaItem {
        val download = runCatching {
            downloadManager.downloadIndex.getDownload(lecture.id)
        }.getOrNull()

        if (forOffline && download != null && download.state == Download.STATE_COMPLETED) {
            val baseItem = download.request.toMediaItem()
            val storedKeySetId = download.request.keySetId
                ?: cryptoManager.readVaultLicenseKeySetId(lecture.id, userId)
            return if (!lecture.drmLicenseUrl.isNullOrBlank() && storedKeySetId != null) {
                baseItem.buildUpon()
                    .setDrmConfiguration(
                        MediaItem.DrmConfiguration.Builder(C.WIDEVINE_UUID)
                            .setLicenseUri(lecture.drmLicenseUrl)
                            .setKeySetId(storedKeySetId)
                            .build()
                    )
                    .build()
            } else {
                baseItem
            }
        }

        val resolvedUrl = resolvePlayableVideoUrl(lecture.videoUrl)
        val builder = MediaItem.Builder()
            .setMediaId(lecture.id)
            .setUri(resolvedUrl)

        if (!lecture.drmLicenseUrl.isNullOrBlank()) {
            val drmBuilder = MediaItem.DrmConfiguration.Builder(C.WIDEVINE_UUID)
                .setLicenseUri(lecture.drmLicenseUrl)
                .setMultiSession(true)
            val savedKeySetId = cryptoManager.readVaultLicenseKeySetId(lecture.id, userId)
            if (savedKeySetId != null) {
                drmBuilder.setKeySetId(savedKeySetId)
            }
            builder.setDrmConfiguration(drmBuilder.build())
        }

        return builder.build()
    }

    fun isVaultReadyForUser(lectureId: String, userId: String): Boolean {
        val info = _downloads.value[lectureId]
        return info?.status == VaultDownloadStatus.COMPLETED &&
            cryptoManager.hasValidVaultLicense(lectureId, userId)
    }

    fun getTotalVaultBytes(): Long {
        return _downloads.value.values.sumOf { it.bytesDownloaded }
    }

    companion object {
        private const val TAG = "OfflineVideoManager"

        private val LEGACY_PLACEHOLDER_STREAM_MAP = mapOf(
            "https://cdn.repeateck.com/lessons/home-row-posture.mp4" to
                "https://ik.imagekit.io/Reapetech/sample-video.mp4?updatedAt=1797697520667",
            "https://cdn.repeateck.com/lessons/top-bottom-reaches.mp4" to
                "https://ik.imagekit.io/Reapetech/sample-video.mp4?updatedAt=1797697520667",
            "https://cdn.repeateck.com/lessons/steady-rhythm.mp4" to
                "https://ik.imagekit.io/Reapetech/sample-video.mp4?updatedAt=1797697520667",
            "https://cdn.repeateck.com/lessons/common-word-drills.mp4" to
                "https://ik.imagekit.io/Reapetech/sample-video.mp4?updatedAt=1797697520667",
            "https://cdn.repeateck.com/lessons/accuracy-muscle-memory.mp4" to
                "https://ik.imagekit.io/Reapetech/sample-video.mp4?updatedAt=1797697520667",
        )

        private const val DEFAULT_FALLBACK_STREAM =
            "https://ik.imagekit.io/Reapetech/sample-video.mp4?updatedAt=1797697520667"

        fun resolvePlayableVideoUrl(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return ""
            return LEGACY_PLACEHOLDER_STREAM_MAP[trimmed]
                ?: if (trimmed.startsWith("https://cdn.repeateck.com/", ignoreCase = true) ||
                    trimmed.startsWith("http://cdn.repeateck.com/", ignoreCase = true)
                ) {
                    DEFAULT_FALLBACK_STREAM
                } else {
                    trimmed
                }
        }
    }
}
