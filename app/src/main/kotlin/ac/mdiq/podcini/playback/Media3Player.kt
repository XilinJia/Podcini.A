package ac.mdiq.podcini.playback

import ac.mdiq.podcini.PodciniApp.Companion.appIOScope
import ac.mdiq.podcini.PodciniApp.Companion.getAppContext
import ac.mdiq.podcini.R
import ac.mdiq.podcini.playback.PlaybackService.Companion.isAutoController
import ac.mdiq.podcini.playback.PlaybackService.Companion.isCasting
import ac.mdiq.podcini.playback.PlaybackService.Companion.playbackService
import ac.mdiq.podcini.playback.cast.CastMediaPlayer.buildCastPlayer
import ac.mdiq.podcini.receiver.PodciniWidget
import ac.mdiq.podcini.shared.HTTPAttribs
import ac.mdiq.podcini.shared.PodciniHttpClient.proxyConfig
import ac.mdiq.podcini.shared.ProxyConfig
import ac.mdiq.podcini.shared.nowInMillis
import ac.mdiq.podcini.sourcing.AppGatewayRegistry
import ac.mdiq.podcini.sourcing.SourceGatewayClient
import ac.mdiq.podcini.sourcing.clientByEpisode
import ac.mdiq.podcini.sourcing.download.AVJsonPkg
import ac.mdiq.podcini.storage.database.appPrefsFlow
import ac.mdiq.podcini.storage.database.fastForwardSecs
import ac.mdiq.podcini.storage.database.isSkipSilence
import ac.mdiq.podcini.storage.database.rewindSecs
import ac.mdiq.podcini.storage.database.streamingCacheSizeMB
import ac.mdiq.podcini.storage.database.upsert
import ac.mdiq.podcini.storage.model.Episode
import ac.mdiq.podcini.storage.model.toTranscriptMeta
import ac.mdiq.podcini.storage.model.toWidget
import ac.mdiq.podcini.storage.specs.EpisodeState
import ac.mdiq.podcini.storage.specs.VideoMode
import ac.mdiq.podcini.storage.utils.UnifiedFile
import ac.mdiq.podcini.storage.utils.cacheDir
import ac.mdiq.podcini.storage.utils.div
import ac.mdiq.podcini.storage.utils.durationStringFull
import ac.mdiq.podcini.storage.utils.durationStringShort
import ac.mdiq.podcini.storage.utils.parent
import ac.mdiq.podcini.storage.utils.toAndroidUri
import ac.mdiq.podcini.storage.utils.toSafeUri
import ac.mdiq.podcini.storage.utils.toUF
import ac.mdiq.podcini.utils.BROWSER_USER_AGENT
import ac.mdiq.podcini.utils.Logd
import ac.mdiq.podcini.utils.Loge
import ac.mdiq.podcini.utils.LogeFor
import ac.mdiq.podcini.utils.LogsFor
import ac.mdiq.podcini.utils.Logt
import ac.mdiq.podcini.utils.PODCINI_USER_AGENT
import ac.mdiq.podcini.utils.timeIt
import android.annotation.SuppressLint
import android.content.Context
import android.media.RingtoneManager
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.net.http.HttpEngine
import android.os.Build
import android.os.SystemClock
import android.os.ext.SdkExtensions
import android.util.Base64
import android.util.Pair
import androidx.core.net.toUri
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes.BASE_TYPE_APPLICATION
import androidx.media3.common.MimeTypes.BASE_TYPE_AUDIO
import androidx.media3.common.MimeTypes.BASE_TYPE_VIDEO
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Player.COMMAND_GET_CURRENT_MEDIA_ITEM
import androidx.media3.common.Player.COMMAND_PLAY_PAUSE
import androidx.media3.common.Player.Listener
import androidx.media3.common.Player.PositionInfo
import androidx.media3.common.Player.STATE_BUFFERING
import androidx.media3.common.Player.STATE_ENDED
import androidx.media3.common.Player.STATE_IDLE
import androidx.media3.common.Player.STATE_READY
import androidx.media3.common.Player.State
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences
import androidx.media3.common.Tracks
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.HttpEngineDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.cronet.CronetDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator
import androidx.media3.exoplayer.upstream.DefaultAllocator
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mkv.MatroskaExtractor
import androidx.media3.ui.DefaultTrackNameProvider
import androidx.media3.ui.TrackNameProvider
import io.github.xilinjia.krdb.ext.toRealmList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.Json
import okio.BufferedSink
import okio.ByteString
import okio.buffer
import org.chromium.net.CronetEngine
import org.chromium.net.Proxy
import org.chromium.net.ProxyOptions
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InterruptedIOException
import java.io.UnsupportedEncodingException
import java.lang.reflect.Field
import java.net.Proxy.Type
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class Media3Player(playerId: Int, val lr: Int) : BasePlayer() {
    private var exoPlayer: ExoPlayer? = null

    private var curDataSource: SegmentSavingDataSource? = null
    private var recordingFactory: SegmentSavingDataSourceFactory? = null

    private var loadControl: DynamicLoadControl? = null

    private var mediaSource: MediaSource? = null
    internal var mediaItem: MediaItem? = null
    internal var deferredMediaItem: CompletableDeferred<MediaItem>? = null

    private var exoplayerListener: Listener? = null

    private var exoplayerOffloadListener: ExoPlayer.AudioOffloadListener? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null

    private var trackSelector: DefaultTrackSelector? = null

    private var playbackParameters: PlaybackParameters

    private var speedEnablesOffload = true
    private var silenceEnablesOffload = !isSkipSilence
    private var offloadEnabled = speedEnablesOffload && silenceEnablesOffload
    private var needChangeOffload = false

    private val formats: List<Format>
        get() {
            val formats_: MutableList<Format> = arrayListOf()
            val trackInfo = trackSelector!!.currentMappedTrackInfo ?: return emptyList()
            val trackGroups = trackInfo.getTrackGroups(audioRendererIndex)
            for (i in 0 until trackGroups.length) formats_.add(trackGroups[i].getFormat(0))
            return formats_
        }

    override val audioTracks: List<String>
        get() {
            val trackNames: MutableList<String> = mutableListOf()
            val trackNameProvider: TrackNameProvider = DefaultTrackNameProvider(context.resources)
            for (format in formats) trackNames.add(trackNameProvider.getTrackName(format))
            return trackNames
        }

    private val audioRendererIndex: Int
        get() {
            for (i in 0 until(exoPlayer?.rendererCount?:0)) if (exoPlayer?.getRendererType(i) == C.TRACK_TYPE_AUDIO) return i
            return -1
        }

    init {
        this.playerId = playerId
        timeIt("$TAG start of init")
        if (exoPlayer == null) {
            exoplayerListener = object: Listener {
                private var hasStarted = false
                private var isSeeking = false
                private var wasPlayingBeforeSeek = false
                override fun onPlaybackStateChanged(playbackState: @State Int) {
                    Logd(TAG) { "exoplayerListener onPlaybackStateChanged $playbackState" }
                    Logd(TAG) { "onPlaybackStateChanged state=$playbackState " + "playWhenReady=${exoPlayer?.playWhenReady} " + "isPlaying=${exoPlayer?.isPlaying} " + "position=${exoPlayer?.currentPosition} " + "buffered=${exoPlayer?.bufferedPosition} " + "bufferedDuration=${exoPlayer?.totalBufferedDuration} " + "isLoading=${exoPlayer?.isLoading}" }
                    when (playbackState) {
                        STATE_BUFFERING -> bufferedPercentFlow.update { BUFFERING_STARTED }
                        STATE_READY -> bufferedPercentFlow.update { BUFFERING_ENDED }
                        STATE_ENDED -> {
                            val currentPos = exoPlayer?.currentPosition ?: 0L
                            val totalDuration = exoPlayer?.duration ?: 0L
                            Logd(TAG) { "exoplayerListener onPlaybackStateChanged currentPos: $currentPos totalDuration: $totalDuration" }
                            if (totalDuration > 0 && (totalDuration - currentPos) > 5000) {
                                Logt(TAG, context.getString(R.string.stream_ended_early, currentPos))
//                                exoPlayer?.stop()
//                                val currentMediaItem = exoPlayer?.currentMediaItem
//                                currentMediaItem?.let { item ->
//                                    exoPlayer?.setMediaItem(item, currentPos)
//                                    exoPlayer?.prepare()
//                                    exoPlayer?.play()
//                                }
                            }
                            exoPlayer?.seekTo(C.TIME_UNSET)
                            if (!shouldRepeatFlow.value) endPlayback(hasEnded = true, wasSkipped = false)
                        }
                        STATE_IDLE -> {
                            Logd(TAG) { "exoplayerListener onPlaybackStateChanged STATE_IDLE " }
                            if (isCasting && hasStarted && !isSkipping) endPlayback(hasEnded = true, wasSkipped = false)
                            hasStarted = false
                            isSkipping = false
                        }
                    }
                }
                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    Logd(TAG) { "onPlayWhenReadyChanged value=$playWhenReady reason=$reason state=${exoPlayer?.playbackState} isPlaying=${exoPlayer?.isPlaying}" }
                    playWhenReadyFlow.update { playWhenReady }
                }
                override fun onPositionDiscontinuity(oldPosition: PositionInfo, newPosition: PositionInfo, reason: Int) {
                    Logd(TAG) { "onPositionDiscontinuity ${oldPosition.positionMs} ${newPosition.positionMs} $reason" }
                    if (reason == Player.DISCONTINUITY_REASON_SEEK) isSeeking = true
                }
                override fun onEvents(player: Player, events: Player.Events) {
                    Logd(TAG) { "onEvents events: ${events.size()}" }
                    if (isCasting) {
                        if (events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) || events.contains(Player.EVENT_IS_PLAYING_CHANGED)) {
                            val currentPos = player.currentPosition
                            val totalDuration = player.duration
                            if (player.playbackState == STATE_ENDED && totalDuration > 0 && (totalDuration - currentPos) > 10000) {
                                Logt(TAG, context.getString(R.string.cast_device_disconnect_early, currentPos))
                                val currentItem = player.currentMediaItem
                                currentItem?.let { item ->
                                    player.setMediaItem(item, currentPos)
                                    player.prepare()
                                    player.play()
                                }
                            }
                        }
                    }
                    if (events.contains(Player.EVENT_TIMELINE_CHANGED) || events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                        val duration = player.duration
                        curMediaFlow.value?.let { media->
                            val curDuration = media.duration
                            if (duration != C.TIME_UNSET && duration > 0 && abs(duration - curDuration) > 5000) {
                                appIOScope.launch { upsert(media) { it.duration = duration.toInt() } }
                                Logt(TAG, context.getString(R.string.media_duration_adjusted, durationStringFull(duration.toInt())))
                            }
                        }
                    }
                    if (events.contains(Player.EVENT_IS_LOADING_CHANGED) || events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED)) {
                        bufferedPercentFlow.update { player.bufferedPercentage }
                        Logd(TAG) { "onEvents buffered: ${bufferedPercentFlow.value}" }
                        curMediaFlow.value?.let { media->
                            val curDuration = media.duration
                            val duration = player.duration
                            if (bufferedPercentFlow.value == 100 && duration > 0 && abs(duration - curDuration) > 5000) {
                                appIOScope.launch { upsert(media) { it.duration = curDuration } }
                                Logt(TAG, context.getString(R.string.media_duration_adjusted, durationStringFull(duration.toInt())))
                            }
                        }

                    }
                }
                override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                    curPlayerSpeedFlow.update { playbackParameters.speed }
                }
                override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                    Logd(TAG) { "exoplayerListener onMediaItemTransition $reason" }
                    if (item == null) return
                    if (isAutoController) exoPlayer?.seekTo(curMediaFlow.value!!.position.toLong())
//                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) endPlayback(hasEnded = true, wasSkipped = false)
                }
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    Logd(TAG) { "exoplayerListener onIsPlayingChanged $isPlaying $isSeeking $wasPlayingBeforeSeek" }
                    val media = curMediaFlow.value
                    if (isSeeking) {
                        if (isPlaying) {
                            if (wasPlayingBeforeSeek) {
                                isSeeking = false
                                return
                            }
                            isSeeking = false
                        } else return
                    }
                    if (isPlaying) {
                        hasStarted = true
                        wasPlayingBeforeSeek = true
                        setPlaybackParams()
                        media?.let { onPlaybackStart(it, it.position) }
                    } else {
                        wasPlayingBeforeSeek = false
                        onPlaybackPause(media, getPosition())
                    }
                    handlePlayerStatus(if (isPlaying) PlayerStatus.PLAYING else PlayerStatus.PAUSED, media)
                }
                override fun onPlayerError(error: PlaybackException) {
                    fun handleTerminalError(message: String) {
                        forcePlaybackReset = true
                        curMediaFlow.value?.let { streamsManager.clearSpecs() }
                        LogeFor(TAG, curMediaFlow.value?.id, message)
                        castPlayer?.stop()
                        castPlayer?.clearMediaItems()
                        handlePlayerStatus(PlayerStatus.STOPPED, curMediaFlow.value)
                    }
                    Logd(TAG) { "exoplayerListener onPlayerError: error code: ${error.errorCode}"}
                    when (error.errorCode) {
                        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED -> {
                            exoPlayer?.stop()
                            curMediaFlow.value?.let { appIOScope.launch { getCache().removeResource(it.id.toString()) } }
                            Logt(TAG, context.getString(R.string.corrupted_cache_cleared))
                        }
                        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                        PlaybackException.ERROR_CODE_TIMEOUT -> {
                            Logt(TAG,  "onPlayerError: ${error.localizedMessage}, retrying...")
                            val lastPosition = exoPlayer?.currentPosition ?: 0L
                            forcePlaybackReset = true
                            exoPlayer?.prepare()
                            if (lastPosition > 0) exoPlayer?.seekTo(lastPosition)
                            exoPlayer?.play()
                        }
                        PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> {
                            Logt(TAG, context.getString(R.string.behind_live_window))
                            forcePlaybackReset = true
                            castPlayer?.prepare()
                            castPlayer?.play()
                        }
                        PlaybackException.ERROR_CODE_IO_UNSPECIFIED -> {
                            forcePlaybackReset = true
                            val cause = error.cause
//                            LogtFor(TAG, curMediaFlow.value?.id, "Caught Source Error 2000 (NPE). Attempting a clean recovery...")
                            LogeFor(TAG, curMediaFlow.value?.id,
                                """
                                    onPlayerError IO error:
                                      class=${cause?.javaClass?.name}
                                      message=${cause?.message}
                                      root=${cause?.cause?.javaClass?.name}
                                      rootMessage=${cause?.cause?.message}
                                    """.trimIndent())
//                            when (val cause = error.cause) {
//                                is HttpDataSource.InvalidResponseCodeException -> LogtFor(TAG, curMediaFlow.value?.id, "Server rejected request. HTTP ${cause.responseCode}: ${cause.message}")
//                                is HttpDataSource.HttpDataSourceException -> LogtFor(TAG, curMediaFlow.value?.id, "HTTP Error playing media. Response Code: ${cause.message}")
//                                is java.io.FileNotFoundException -> LogtFor(TAG, curMediaFlow.value?.id, "Local file or cache source missing.")
//                                else -> LogtFor(TAG, curMediaFlow.value?.id, "Generic IO Error stack trace: ${cause?.message}")
//                            }
//                            val currentPosition = exoPlayer?.currentPosition ?: 0L
//                            val currentMediaItem = exoPlayer?.currentMediaItem
//                            if (currentMediaItem != null) {
//                                exoPlayer?.stop()
//                                exoPlayer?.setMediaItem(currentMediaItem)
//                                exoPlayer?.seekTo(currentPosition)
//                                exoPlayer?.prepare()
//                                exoPlayer?.play()
//                            }
                        }
                        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                        PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED -> handleTerminalError("onPlayerError Device media decoder failed. Try restart the app.")
                        PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED,
                        PlaybackException.ERROR_CODE_DRM_PROVISIONING_FAILED -> handleTerminalError("onPlayerError This content is protected and cannot be played.")
                        PlaybackException.ERROR_CODE_DECODING_FAILED,
                        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> handleTerminalError("onPlayerError This device cannot play this file format.")
                        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED-> {
                            curMediaFlow.value?.let { streamsManager.clearSpecs() }
                            forcePlaybackReset = true
                            Logt(TAG, context.getString(R.string.parsing_unsupported))
                        }
                        else -> {
                            val cause = error.cause
//                            LogeFor(TAG, curMediaFlow.value?.id, "Player error: ${error.localizedMessage} ${error.errorCode} ${cause?.message}")
                            when {
                                cause is AudioSink.InitializationException -> {
                                    if (enableFloat) {
                                        Logt(TAG, context.getString(R.string.can_not_handle_float_sampling))
                                        enableFloat = false
                                        playbackService?.switchPlayersMode()
                                    }
                                }
                                error.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND || (cause is HttpDataSource.InvalidResponseCodeException && cause.responseCode == 404) -> handleTerminalError("onPlayerError Episode not found on server (404).")
                                cause is HttpDataSource.InvalidResponseCodeException && cause.responseCode == 403 -> {
                                    curMediaFlow.value?.let { streamsManager.clearSpecs() }
                                    Logt(TAG, context.getString(R.string.access_denied))
                                    Logd(TAG) {
                                        val uri = cause.dataSpec.uri
                                        val nowSec = System.currentTimeMillis() / 1000
                                        val expire = uri.getQueryParameter("expire")?.toLongOrNull()
                                        val client = curClient
                                        val at = attribsFor(client, cause.dataSpec.uri)
                                        buildString {
                                            appendLine("403 ${cause.responseMessage} host=${uri.host}")
                                            appendLine("itag=${uri.getQueryParameter("itag")} c=${uri.getQueryParameter("c")} cver=${uri.getQueryParameter("cver")}")
                                            appendLine("expireIn=${expire?.minus(nowSec)}s ip=${uri.getQueryParameter("ip")} sparams=${uri.getQueryParameter("sparams")}")
                                            appendLine("potLen=${uri.getQueryParameter("pot")?.length} n=${uri.getQueryParameter("n")?.take(6)}… sigPresent=${uri.getQueryParameter("sig") != null}")
                                            appendLine("dataSpec.pos=${cause.dataSpec.position} len=${cause.dataSpec.length} reqHeaders=${cause.dataSpec.httpRequestHeaders}")
                                            appendLine("attribsUA=${at.useragent}")
                                            appendLine("respHeaders=${cause.headerFields}")
                                            appendLine("respBody=${cause.responseBody.decodeToString().take(300)}")
                                        }
                                    }
                                    Logd(TAG) { "onPlayerError Access denied (403) headers=${cause.headerFields} url: ${cause.dataSpec.uri}" }
                                    forcePlaybackReset = true
                                }
                                else -> {
                                    Loge(TAG, "onPlayerError other error code: ${error.errorCode} cause: ${cause?.localizedMessage} ${cause?.message}")
                                    val httpError = error.cause as? HttpDataSource.InvalidResponseCodeException
                                    if (httpError != null) {
                                        val dataSpec = httpError.dataSpec
                                        Loge(TAG, """
                                            HTTP error: ${httpError.responseCode}
                                            URI: ${dataSpec.uri}
                                            Position: ${dataSpec.position}
                                            Length: ${dataSpec.length}
                                            Headers: ${httpError.headerFields}
                                            """.trimIndent()
                                        )
                                    }
                                    forcePlaybackReset = true
                                }
                            }
                        }
                    }
//                    if (wasDownloadBlocked(error)) {
//                        Logpe(TAG, "audioErrorListener: ${getAppContext().getString(R.string.download_error_blocked)}")
//                        setPlayerStatus(PlayerStatus.ERROR, curMediaFlow.value)
//                    } else {
//                        var cause = error.cause
//                        if (cause is HttpDataSourceException && cause.cause != null) cause = cause.cause
//                        if (cause != null && "Source error" == cause.message) cause = cause.cause
//                        Logpe(TAG, "audioErrorListener: ${if (cause != null) cause.message else error.message}")
//                        setPlayerStatus(PlayerStatus.ERROR, curMediaFlow.value)
//                    }
                }
                override fun onAudioSessionIdChanged(audioSessionId: Int) {
                    Logd(TAG) { "exoplayerListener onAudioSessionIdChanged $audioSessionId" }
                    appIOScope.launch {
                        try {
                            val newEnhancer = LoudnessEnhancer(audioSessionId)
                            loudnessEnhancer?.let {
                                newEnhancer.enabled = it.enabled
                                if (it.enabled) newEnhancer.setTargetGain(it.targetGain.toInt())
                                it.release()
                            }
                            loudnessEnhancer = newEnhancer
                        } catch (e: Throwable) { LogsFor(TAG, curMediaFlow.value?.id, e, "Failed to init LoudnessEnhancer") }
                    }
                }
                override fun onTracksChanged(tracks: Tracks) {
                    Logd(TAG) { "exoplayerListener onTracksChanged tracks: ${tracks.groups.size}" }
                    tracks.groups.forEach { group ->
                        for (i in 0 until group.length) {
                            if (group.isTrackSelected(i)) {
                                val format = group.getTrackFormat(i)
                                mimeTypeFlow.update {
                                    when {
                                        format.sampleMimeType.isNullOrBlank() -> ""
                                        format.sampleMimeType!!.contains(BASE_TYPE_AUDIO) -> format.sampleMimeType!!.replace("$BASE_TYPE_AUDIO/", "")
                                        format.sampleMimeType!!.contains(BASE_TYPE_VIDEO) -> format.sampleMimeType!!.replace("$BASE_TYPE_VIDEO/", "")
                                        format.sampleMimeType!!.contains(BASE_TYPE_APPLICATION) -> format.sampleMimeType!!.replace("$BASE_TYPE_APPLICATION/", "")
                                        else -> format.sampleMimeType!!
                                    }
                                }
                                channelCountFlow.update { format.channelCount }
                                Logd(TAG) { "exoplayerListener onTracksChanged $i ${format.averageBitrate} ${format.bitrate}" }
                                if (format.averageBitrate != Format.NO_VALUE) streamsManager.bitrateFlow.value = format.averageBitrate
                                return@forEach
                            }
                        }
                    }
                }
                override fun onDeviceInfoChanged(deviceInfo: DeviceInfo) {
                    Logd(TAG) { "onDeviceInfoChanged $deviceInfo" }
                }
            }
            exoplayerOffloadListener = object: ExoPlayer.AudioOffloadListener {
                override fun onOffloadedPlayback(offloadSchedulingEnabled: Boolean) {
                    Logd(TAG) { "AudioOffloadListener Offload scheduling enabled: $offloadSchedulingEnabled" }
                }
                override fun onSleepingForOffloadChanged(isSleepingForOffload: Boolean) {
                    Logd(TAG) { "AudioOffloadListener CPU is sleeping for offload: $isSleepingForOffload" }
                }
            }
            createNativePlayer()
        }
        playbackParameters = castPlayer!!.playbackParameters
        timeIt("$TAG end of init")
    }

    override suspend fun getPlayerBuffer() {
        if (exoPlayer != null && isPlaying) {
            withContext(Dispatchers.Main) {
                val pct = exoPlayer!!.bufferedPercentage
                if (bufferedPercentFlow.value != pct) {
                    bufferedPercentFlow.update { pct }
                    Logd(TAG) { "getPlayerBuffer updated: ${bufferedPercentFlow.value}" }
                }
            }
        }
    }

    private fun switchOffload() {
        if (!needChangeOffload || exoPlayer == null || isCasting) return

        Logd(TAG) { "switchOffload offloadSpeedEnabled: $speedEnablesOffload offloadSilenceEnabled: $silenceEnablesOffload" }
        val enabled = speedEnablesOffload && silenceEnablesOffload
        if (enabled == offloadEnabled) {
            needChangeOffload = false
            return
        }
        offloadEnabled = enabled
        Logd(TAG) { "switchOffload set audio offload $offloadEnabled" }
        val wasPlaying = castPlayer!!.isPlaying
        castPlayer!!.pause()
        exoPlayer!!.trackSelectionParameters = exoPlayer!!.trackSelectionParameters.buildUpon()
            .setAudioOffloadPreferences(AudioOffloadPreferences.Builder()
                .setAudioOffloadMode(if (offloadEnabled) AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED else AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED).build())
            .build()
        needChangeOffload = false
        if (mediaSource != null) exoPlayer?.setMediaSource(mediaSource!!, curMediaFlow.value!!.position.toLong())
        else if (mediaItem != null) castPlayer?.setMediaItem(mediaItem!!)

        castPlayer!!.prepare()
        if (wasPlaying) castPlayer!!.play()
    }

    abstract class ChannelAudioProcessor : BaseAudioProcessor() {
        override fun onConfigure(inputFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
            return AudioProcessor.AudioFormat(inputFormat.sampleRate, 2, inputFormat.encoding)
        }
        abstract fun setOutputBuffer(outputBuffer: ByteBuffer, mono: Float)
        abstract fun setOutputBuffer(outputBuffer: ByteBuffer, mono: Short)

        override fun queueInput(inputBuffer: ByteBuffer) {
            val encoding = inputAudioFormat.encoding
            val inChannels = inputAudioFormat.channelCount
            val bytesPerSample = if (encoding == C.ENCODING_PCM_FLOAT) 4 else 2
            val frameSize = bytesPerSample * inChannels
            val frameCount = inputBuffer.remaining() / frameSize
            val outputSize = frameCount * 2 * bytesPerSample // always stereo output
            val outputBuffer = replaceOutputBuffer(outputSize)

            if (encoding == C.ENCODING_PCM_FLOAT) {
                while (inputBuffer.remaining() >= frameSize) {
                    val left = inputBuffer.float
                    val right = if (inChannels > 1) inputBuffer.float else left
                    val mono = (left + right) / 2f
                    setOutputBuffer(outputBuffer, mono)
                }
            } else {
                while (inputBuffer.remaining() >= frameSize) {
                    val left = inputBuffer.short.toInt()
                    val right = if (inChannels > 1) inputBuffer.short.toInt() else left
                    val mono = ((left + right) / 2).coerceIn(-32768, 32767).toShort()
                    setOutputBuffer(outputBuffer, mono)
                }
            }
            outputBuffer.flip()
        }
    }

    class LeftChannelAudioProcessor: ChannelAudioProcessor() {
        override fun setOutputBuffer(outputBuffer: ByteBuffer, mono: Float) {
            outputBuffer.putFloat(mono) // L
            outputBuffer.putFloat(0f)   // R
        }
        override fun setOutputBuffer(outputBuffer: ByteBuffer, mono: Short) {
            outputBuffer.putShort(mono) // L
            outputBuffer.putShort(0)   // R
        }
    }
    class RightChannelAudioProcessor : ChannelAudioProcessor() {
        override fun setOutputBuffer(outputBuffer: ByteBuffer, mono: Float) {
            outputBuffer.putFloat(0f) // L
            outputBuffer.putFloat(mono)   // R
        }
        override fun setOutputBuffer(outputBuffer: ByteBuffer, mono: Short) {
            outputBuffer.putShort(0) // L
            outputBuffer.putShort(mono)   // R
        }
    }

    class DynamicLoadControl : LoadControl {
        private val sharedAllocator = DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE)
        private val delegate: DefaultLoadControl = DefaultLoadControl.Builder()
            .setAllocator(sharedAllocator)
            .setBufferDurationsMs(15_000, 50_000, 2500, 5000)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        private val minBufferUsField: Field? = runCatching { DefaultLoadControl::class.java.getDeclaredField("minBufferUs").apply { isAccessible = true } }.getOrNull()
        private val maxBufferUsField: Field? = runCatching { DefaultLoadControl::class.java.getDeclaredField("maxBufferUs").apply { isAccessible = true } }.getOrNull()
        private val bufferForPlaybackUsField: Field? = runCatching { DefaultLoadControl::class.java.getDeclaredField("bufferForPlaybackUs").apply { isAccessible = true } }.getOrNull()
        private val bufferForPlaybackAfterRebufferUsField: Field? = runCatching { DefaultLoadControl::class.java.getDeclaredField("bufferForPlaybackAfterRebufferUs").apply { isAccessible = true } }.getOrNull()
        private val prioritizeTimeOverSizeThresholdsField: Field? = runCatching { DefaultLoadControl::class.java.getDeclaredField("prioritizeTimeOverSizeThresholds").apply { isAccessible = true } }.getOrNull()

        fun updateBufferParameters(minBufferMs: Int, maxBufferMs: Int, playbackMs: Int, rebufferMs: Int, prioritizeTime: Boolean) {
            runCatching {
                minBufferUsField?.set(delegate, minBufferMs * 1000L)
                maxBufferUsField?.set(delegate, maxBufferMs * 1000L)
                bufferForPlaybackUsField?.set(delegate, playbackMs * 1000L)
                bufferForPlaybackAfterRebufferUsField?.set(delegate, rebufferMs * 1000L)
                prioritizeTimeOverSizeThresholdsField?.set(delegate, prioritizeTime)
            }.onFailure { e -> Loge(TAG, e, "Failed to dynamically update buffer parameters ") }
        }

        override fun onPrepared(playerId: PlayerId) = delegate.onPrepared(playerId)
        override fun onStopped(playerId: PlayerId) = delegate.onStopped(playerId)
        override fun getAllocator(playerId: PlayerId): Allocator = sharedAllocator
        override fun getBackBufferDurationUs(playerId: PlayerId): Long = delegate.getBackBufferDurationUs(playerId)
        override fun retainBackBufferFromKeyframe(playerId: PlayerId): Boolean = delegate.retainBackBufferFromKeyframe(playerId)
        override fun onTracksSelected(parameters: LoadControl.Parameters, trackGroups: TrackGroupArray, trackSelections: Array<out ExoTrackSelection?>) = delegate.onTracksSelected(parameters, trackGroups, trackSelections)
        override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean = delegate.shouldContinueLoading(parameters)
        override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean = delegate.shouldStartPlayback(parameters)
        override fun onReleased(playerId: PlayerId) = delegate.onReleased(playerId)
    }

    @SuppressLint("NewApi")
    override fun createNativePlayer() {
        if (exoPlayer != null) return
        timeIt("$TAG createNativePlayer")

        loadControl = DynamicLoadControl()
        val audioOffloadPreferences = AudioOffloadPreferences.Builder()
            .setAudioOffloadMode(if (offloadEnabled) AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED else AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED)
            .build()
        Logd(TAG) { "createNativePlayer creating exoPlayer lr: $lr" }

        runBlocking { initCache() }

        trackSelector = DefaultTrackSelector(context)
        val renderersFactory = object : DefaultRenderersFactory(context) {
            init {
                setEnableAudioOutputPlaybackParameters(false)
            }
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink {
                val builder = DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloat)
                    .setEnableAudioOutputPlaybackParameters(enableAudioTrackPlaybackParams)
                if (lr == -1) builder.setAudioProcessors(arrayOf(LeftChannelAudioProcessor()))
                else if (lr == 1) builder.setAudioProcessors(arrayOf(RightChannelAudioProcessor()))
                return builder.build()
            }
        }

//                val baseHttpDataSourceFactory = OkHttpDataSource.Factory(getOKHttpClient())
//                val upstreamFactory = DefaultDataSource.Factory(context, baseHttpDataSourceFactory)
//                val mediaSourceFactory = DefaultMediaSourceFactory(context).setDataSourceFactory(upstreamFactory)

        val extractorsFactory = DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true).apply {
//            setMp4ExtractorFlags(Mp4Extractor.FLAG_READ_SEF_DATA)
//            setFragmentedMp4ExtractorFlags(FragmentedMp4Extractor.FLAG_ENABLE_EMSG_TRACK)
            setMatroskaExtractorFlags(MatroskaExtractor.FLAG_DISABLE_SEEK_FOR_CUES)
        }
        val httpDataSourceFactory =
            if (httpEngine != null) HttpEngineDataSource.Factory(httpEngine!!, networkExecutor).setConnectionTimeoutMs(8_000).setReadTimeoutMs(8_000)
            else CronetDataSource.Factory(cronetEngine!!, networkExecutor).setConnectionTimeoutMs(8_000).setReadTimeoutMs(8_000)
        val uaFactory = ResolvingDataSource.Factory(httpDataSourceFactory) { dataSpec ->
            val client = curClient
            val at = attribsFor(client, dataSpec.uri)
            Logd(TAG) { "uaFactory curClient: ${curClient!=null} ua: ${at.useragent}"}
            val headers = buildMap {
                if (at.useragent.isNotBlank()) put("User-Agent", at.useragent)
                if (client != null && dataSpec.position == 0L && dataSpec.length == C.LENGTH_UNSET.toLong()) put("Range", "bytes=0-")
            }
            dataSpec.withAdditionalHeaders(headers)
        }
        val upstreamFactory = DefaultDataSource.Factory(context, uaFactory)
        val cacheDataSourceFactory = CacheDataSource.Factory()
            .setCache(getCache())
            .setUpstreamDataSourceFactory(upstreamFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        recordingFactory = SegmentSavingDataSourceFactory(cacheDataSourceFactory)
        val mediaSourceFactory = DefaultMediaSourceFactory(context, extractorsFactory).setDataSourceFactory(recordingFactory!!)

        exoPlayer = ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl!!)
            .setTrackSelector(trackSelector!!)
            .setSeekBackIncrementMs(rewindSecs * 1000L)
            .setSeekForwardIncrementMs(fastForwardSecs * 1000L)
            .build()
        exoPlayer?.setSeekParameters(SeekParameters.DEFAULT)
        exoPlayer?.trackSelectionParameters = exoPlayer!!.trackSelectionParameters.buildUpon().setAudioOffloadPreferences(audioOffloadPreferences).build()

        Logd(TAG) { "createNativePlayer exoplayerListener == null: ${exoplayerListener == null}" }
        exoplayerListener?.let {
            exoPlayer?.removeListener(it)
            exoPlayer?.addListener(it)
        }
        exoplayerOffloadListener?.let {
            exoPlayer?.removeAudioOffloadListener(it)
            exoPlayer?.addAudioOffloadListener(it)
        }
        castPlayer = buildCastPlayer(exoPlayer!!)
        timeIt("$TAG createNativePlayer end")
    }

    private fun release() {
        Logd(TAG) { "release() called" }
        castPlayer?.stop()
        exoPlayer?.stop()
//        castPlayer?.seekTo(0L)
//        castPlayer?.clearMediaItems()
    }

    internal fun configurePlayerForCar(isCarConnected: Boolean) {
        exoPlayer?.trackSelectionParameters = exoPlayer!!.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, isCarConnected).build()
    }

    private data class AttribKey(val client: SourceGatewayClient, val host: String)
    private val attribsCache = ConcurrentHashMap<AttribKey, HTTPAttribs>()
    private val defaultAttribs = HTTPAttribs().apply { useragent = PODCINI_USER_AGENT }

    private fun attribsFor(client: SourceGatewayClient?, uri: Uri): HTTPAttribs {
        if (client == null) return defaultAttribs
        val host = uri.host ?: return HTTPAttribs().apply { useragent = BROWSER_USER_AGENT }
        val key = AttribKey(client, host)
        attribsCache[key]?.let { return it }
        val resolved = try {
            client.withProviderBlocking { it.httpAtribsFor(uri.toString()) }
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException()
        } catch (e: CancellationException) {
            throw InterruptedIOException()
        } catch (e: Exception) {
            Loge(TAG, "httpAtribsFor failed: ${e.message}")
            null
        }
        val result = resolved ?: HTTPAttribs().apply { useragent = BROWSER_USER_AGENT }
        if (resolved != null) attribsCache[key] = result
        return result
    }

    private suspend fun mediaSourceFromClient(needVideo: Boolean): MediaSource? {
        val media = curMediaFlow.value ?: return null
        if (appPrefsFlow!!.value.loadExternalApp) AppGatewayRegistry.awaitReady()
        curClient = clientByEpisode(media)
        if (curClient == null)  return null

        if (curClient!!.attributes?.hasTranscripts == true && media.transcriptMetas.isEmpty() && media.captionCues.isEmpty()) appIOScope.launch {
            val specs = curClient!!.withProvider { it.getCaptionSpecs(media.downloadUrl) }
            if (!specs.isNullOrEmpty()) {
                val tm = specs.map { it.toTranscriptMeta() }.toRealmList()
                upsert(media) { it.transcriptMetas = tm }
            }
        }
        var mSource: MediaSource? = null
        val context = getAppContext()
        val metadata = buildMetadata(media)

        suspend fun setMuxedVideo() {
            streamsManager.chooseVideoSpec(muxed = true)
            if (!streamsManager.curMuxedSpec?.url.isNullOrBlank()) {
                val vSource = DefaultMediaSourceFactory(context).createMediaSource(MediaItem.Builder().setMediaMetadata(metadata).setTag(metadata).setUri(streamsManager.curMuxedSpec!!.url!!.toSafeUri()).build())
                mSource = vSource
                playingVideoFlow.update { true }
                playingMuxedVideo = true
            } else Loge(TAG, "videoStream or url is null or blank")
        }

        Logd(TAG) { "mediaSourceFromClient setting for source needVideo: $needVideo media: ${media.title}" }
        if ((isCasting && needVideo) || playingMuxedVideo) {
            setMuxedVideo()
            return mSource
        }
        if ((curClient?.attributes?.hasSeparateAVs != true || media.feed?.useMuxedVideo == true) && curClient?.attributes?.hasVideo == true) {
            setMuxedVideo()
            return mSource
        }

        Logd(TAG) { "mediaSourceFromClient audioSpecs url: ${media.downloadUrl}" }
        var aSource: MediaSource? = null
        streamsManager.chooseAudioSpec()
        streamsManager.curAudioSpec?.let {
            Logd(TAG) { "mediaSourceFromClient deliveryMethod: ${it.deliveryMethod}" }
            if (!it.url.isNullOrBlank()) aSource = DefaultMediaSourceFactory(recordingFactory!!).createMediaSource(MediaItem.Builder().setMediaMetadata(metadata).setTag(metadata).setUri(it.url!!.toSafeUri()).setCustomCacheKey(media.id.toString()).build())
            else Loge(TAG, "eligible audioStream or its url is null or blank")
        }
        if ((aSource == null || needVideo) && curClient?.attributes?.hasVideo == true) {
            if (aSource == null) {
                Logt(TAG, "Audio stream not available, trying muxed video stream")
                setMuxedVideo()
                return mSource
            }
            streamsManager.chooseVideoSpec(muxed = false)
            if (!streamsManager.curVideoSpec?.url.isNullOrBlank()) {
                val vSource = DefaultMediaSourceFactory(context).createMediaSource(MediaItem.Builder().setMediaMetadata(metadata).setTag(metadata).setUri(streamsManager.curVideoSpec!!.url!!.toSafeUri()).build())
                val mediaSources: MutableList<MediaSource> = mutableListOf()
                mediaSources.add(vSource)
                mediaSources.add(aSource)
                mSource = MergingMediaSource(true, *mediaSources.toTypedArray<MediaSource>())
            } else Loge(TAG, "videoStream or url is null or blank")
        } else mSource = aSource
        return mSource
    }

    @Throws(IllegalArgumentException::class, IllegalStateException::class)
    override suspend fun prepareDataSource(audioOnly: Boolean) {
        val media = curMediaFlow.value ?: return
        Logd(TAG) { "prepareDataSource called ${media.title}" }
        Logd(TAG) { "prepareDataSource url [${media.downloadUrl}]" }
        mediaItem = null
//        deferredMediaItem = CompletableDeferred()
        mediaSource = null
        val url = media.downloadUrl
        if (url.isNullOrBlank()) {
            LogeFor(TAG, media.id, "prepareDataSource: media downloadUrl is null or blank ${media.title}")
            appIOScope.launch { upsert(media) { it.setPlayState(EpisodeState.ERROR) } }
            throw IllegalArgumentException("blank url")
        }
        val feed = media.feed
        val user = feed?.username
        val password = feed?.password
        streamsManager.bitrateFlow.value = 0
        streamsManager.resolutionFlow.value = ""
        curClient = clientByEpisode(media)
        if (curClient != null) {
            mediaSource = mediaSourceFromClient(!isAutoController && !audioOnly && (media.forceVideo || media.feed?.videoModePolicy != VideoMode.AUDIO_ONLY))
            if (mediaSource != null) {
                Logd(TAG) { "prepareDataSource setting with mediaSource" }
                mediaItem = mediaSource!!.mediaItem
                setSourceCredentials(user, password)
            } else {
//                streamsManager.clearSpecs()
                forcePlaybackReset = true
                throw Exception(context.getString(R.string.error_media_not_accessible))
            }
        } else {
            curClient = null
            Logd(TAG) { "prepareDataSource setting date source" }
            prepareDataSource(url, user, password)
        }
        mediaItem?.let { deferredMediaItem?.complete(it) }
    }


    override fun prepareDataSource(mediaUrl: String, user: String?, password: String?) {
        val media = curMediaFlow.value ?: return
        mediaItem = null
//        deferredMediaItem = CompletableDeferred()
        mediaSource = null
        val metadata = buildMetadata(media)
        Logd(TAG) { "prepareDataSource: $mediaUrl" }
        val ext = mediaUrl.substringAfterLast(".")
        if (ext == "json") {
            val uf = mediaUrl.toUF()
            val dir = uf.parent()!!
            appIOScope.launch {
                val json = uf.readString()
                val pkg = Json.decodeFromString<AVJsonPkg>(json)
                val audioUri = (dir / pkg.audio).toAndroidUri()
                val videoUri = (dir / pkg.video).toAndroidUri()
                val audioSource = DefaultMediaSourceFactory(recordingFactory!!).createMediaSource(MediaItem.Builder().setMediaMetadata(metadata).setTag(metadata).setUri(audioUri).setCustomCacheKey(media.id.toString()).build())
                val videoSource = DefaultMediaSourceFactory(context).createMediaSource(MediaItem.Builder().setMediaMetadata(metadata).setTag(metadata).setUri(videoUri).build())
                mediaSource = MergingMediaSource(videoSource, audioSource)
                playingVideoFlow.update { true }
            }
        } else {
            val uri = mediaUrl.toSafeUri()
            Logd(TAG) { "prepareDataSource position: ${media.position} uri: $uri" }
            mediaItem = MediaItem.Builder().setUri(uri).setCustomCacheKey(media.id.toString()).setMediaMetadata(metadata).build()
        }
        setSourceCredentials(user, password)
    }

    private fun setSourceCredentials(user: String?, password: String?) {
        fun encodeCredentials(username: String, password: String, charset: String?): String {
            try {
                val credentials = "$username:$password"
                val bytes = credentials.toByteArray(charset(charset!!))
                val encoded: String = ByteString.of(*bytes).base64()
                return "Basic $encoded"
            } catch (e: UnsupportedEncodingException) { throw AssertionError(e) }
        }
        if (!user.isNullOrEmpty() && !password.isNullOrEmpty()) {
            // TODO: need to check
            mediaItem = mediaItem!!.buildUpon().setTag(encodeCredentials(user, password, "ISO-8859-1")).build()
        }
    }

    override fun shouldSetSource(): Boolean {
        return castPlayer?.playbackState in listOf(STATE_IDLE, STATE_ENDED)
    }

    override fun setSourceToPlayer() {
        Logd(TAG) { "setSource() called isCasting: $isCasting" }
        val media = curMediaFlow.value ?: return
        if (mediaSource == null && mediaItem == null) return
        if (needChangeOffload) {
            val enabled = speedEnablesOffload && silenceEnablesOffload
            if (enabled != offloadEnabled) {
                offloadEnabled = enabled
//                Logt(TAG, "switchOffload set audio offload $offloadEnabled")
                exoPlayer!!.trackSelectionParameters = exoPlayer!!.trackSelectionParameters.buildUpon().setAudioOffloadPreferences(AudioOffloadPreferences.Builder().setAudioOffloadMode(if (offloadEnabled) AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED else AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED).build()).build()
            }
            needChangeOffload = false
        }
        if (isCasting) castPlayer?.setMediaItem(mediaItem!!, media.position.toLong())
        else {
            if (mediaSource != null) exoPlayer?.setMediaSource(mediaSource!!, positionWithRewind(media.position, media.lastPlayedTime).toLong())
            else castPlayer?.setMediaItem(mediaItem!!, positionWithRewind(media.position, media.lastPlayedTime).toLong())
        }
        castPlayer?.prepare()
    }

    private fun setPlaybackParams() {
        castPlayer?.playbackParameters = playbackParameters
        curPlayerSpeedFlow.update { playbackParameters.speed }
    }

    override fun setPlaybackParams(speed: Float, pitch: Float) {
        if (castPlayer == null) return
        resetPosSaverInterval(speed)
        if (abs(castPlayer!!.playbackParameters.speed - speed) < 0.01f) return
        Logd(TAG) { "setPlaybackParams speed=$speed pitch=${playbackParameters.pitch}" }
        val wantsOffload = speed == 1f
        if (wantsOffload != speedEnablesOffload) {
            speedEnablesOffload = wantsOffload
            needChangeOffload = true
            if (isPlaying) switchOffload()
        }
        val basePlaybackMs = 800
        val baseRebufferMs = 2500
        val baseMinBufferMs = 15_000
        val baseMaxBufferMs = 50_000

//        val targetPlaybackMs = (basePlaybackMs * speed).toInt().coerceIn(800, 3000)
        val targetPlaybackMs = basePlaybackMs
        val targetRebufferMs = (baseRebufferMs * speed).toInt().coerceIn(2000, 8000)
        val targetMaxBufferMs = maxOf(baseMaxBufferMs, (baseMinBufferMs * speed).toInt() + 10_000)
        Logd(TAG) { "set player buffer: $baseMinBufferMs $targetMaxBufferMs $targetPlaybackMs $targetRebufferMs" }
        loadControl?.updateBufferParameters(minBufferMs = baseMinBufferMs, maxBufferMs = targetMaxBufferMs, playbackMs = targetPlaybackMs, rebufferMs = targetRebufferMs, true)

        playbackParameters = PlaybackParameters(if (speed <= 0) playbackParameters.speed else speed, if (pitch <= 0f) playbackParameters.pitch else pitch)
        setPlaybackParams()
        Logd(TAG) { "setPlaybackParams offloadEnabled $speedEnablesOffload" }
    }

    override fun setSkipSilence() {
        val skipSilence = skipSilence ?: curMediaFlow.value?.feed?.skipSilence ?: isSkipSilence
        Logd(TAG) { "setSkipSilence skipSilence: $skipSilence" }
        val wantsOffload = !skipSilence
        if (wantsOffload != silenceEnablesOffload) {
            silenceEnablesOffload = wantsOffload
            needChangeOffload = true
            if (isPlaying) switchOffload()
        }
        exoPlayer?.skipSilenceEnabled = skipSilence
        Logd(TAG) { "setSkipSilence offloadEnabled $silenceEnablesOffload" }
    }

    override fun getPlaybackSpeed(): Float {
        var retVal = 1f
        if (isPlaying || isPaused || isInitialized || isPrepared) retVal = playbackParameters.speed
        return retVal
    }

    override fun getPlayerPosition(): Int {
        return if (castPlayer?.isCommandAvailable(COMMAND_GET_CURRENT_MEDIA_ITEM) == true) castPlayer!!.currentPosition.toInt() else Episode.INVALID_TIME
    }

    override fun setCastPlayImmediately() {
        if (castPlayer?.isCommandAvailable(COMMAND_PLAY_PAUSE ) == true) castPlayer?.playWhenReady = true
    }

    override fun playChime() {
        RingtoneManager.getRingtone(context, appPrefsFlow!!.value.ringToneUriString!!.toUri()).play()
    }

    override fun notifyWidget() {
        appIOScope.launch {
            val manager = GlanceAppWidgetManager(getAppContext())
            val glanceId = manager.getGlanceIds(PodciniWidget::class.java).find { it.toString() == widgetId }
            glanceId?.let { id ->
                suspend fun notify() {
                    val episodes = actQueueFlow.value.episodesSorted.take(40).map { it.toWidget() }
                    Logd(TAG) { "notifyWidget: episodes: ${episodes.size} actQueue: ${actQueueFlow.value.name}" }
                    val json = Json.encodeToString(episodes)
                    updateAppWidgetState(context, PreferencesGlanceStateDefinition, id) { prefs ->
                        prefs.toMutablePreferences().apply {
                            this[stringPreferencesKey("episodes")] = json
                            this[intPreferencesKey("queue_size")] = episodes.size
                            this[stringPreferencesKey("update_type")] = "update"
                        }
                    }
                    PodciniWidget().update(context, id)
                }
                notify()
                delay(5.seconds)
                notify()
            }
        }
    }

    override fun setVolume(volumeLeft: Float, volumeRight: Float, adaptionFactor: Float) {
        var volumeLeft = volumeLeft
        var volumeRight = volumeRight
//        Logd(TAG) { "setVolume: $volumeLeft $volumeRight $adaptionFactor" }
        if (adaptionFactor != 1f) {
            volumeLeft *= adaptionFactor
            volumeRight *= adaptionFactor
        }
        Logd(TAG) { "setVolume 1: $volumeLeft $volumeRight" }
        if (volumeLeft > 1) {
            castPlayer?.volume = 1f
            loudnessEnhancer?.enabled = true
            loudnessEnhancer?.setTargetGain((1000 * (volumeLeft - 1)).toInt())
        } else {
            castPlayer?.volume = volumeLeft
            loudnessEnhancer?.enabled = false
        }
        Logd(TAG) { "Media player volume was set to $volumeLeft $volumeRight" }
    }

    override fun shutdown() {
        Logd(TAG) { "shutdown() called" }
        try {
            if (exoPlayer?.isPlaying == true) exoPlayer?.stop()
        } catch (e: Exception) { LogsFor(TAG, curMediaFlow.value?.id, e) }
        release()
        status = PlayerStatus.STOPPED
        playWhenReadyFlow.update { false }
    }

    override fun setAudioTrack(track: Int) {
        val trackGroups = trackSelector!!.currentMappedTrackInfo?.getTrackGroups(audioRendererIndex) ?: return
        val override = TrackSelectionOverride(trackGroups.get(track), 0)
        val params = trackSelector!!.buildUponParameters().addOverride(override).build()
        trackSelector!!.setParameters(params)
    }

    override fun getSelectedAudioTrack(): Int {
        val tracks = exoPlayer?.currentTracks ?: return -1
        val availableFormats = formats
        Logd(TAG) { "selectedAudioTrack called tracks: ${tracks.groups.size} formats: ${availableFormats.size}" }
        for (group in tracks.groups) {
            if (group.isSelected) {
                for (i in 0 until group.length) {
                    if (group.isTrackSelected(i)) {
                        val selectedFormat = group.getTrackFormat(i)
                        val index = availableFormats.indexOf(selectedFormat)
                        if (index != -1) return index
                    }
                }
            }
        }
        return -1
    }

    override fun resetPlayerAttributes() {
        Logd(TAG) { "resetMediaPlayer()" }
        if (curMediaFlow.value == null) {
            release()
            handlePlayerStatus(PlayerStatus.STOPPED, null)
            return
        }
        val contentType = curMediaFlow.value?.feed?.audioType?: C.AUDIO_CONTENT_TYPE_SPEECH
//        val a = exoPlayer!!.audioAttributes
        val b = AudioAttributes.Builder().setContentType(contentType).setUsage(C.USAGE_MEDIA)
        Logd(TAG) { "activeTheatres: ${activeTheatresCount.value}" }
        exoPlayer?.setAudioAttributes(b.build(), activeTheatresCount.value <= 1 && handleAudioFocus)
        Logd(TAG) { "AudioAttributes: usage=${b.build().usage} contentType=${b.build().contentType} handleAudioFocus=${activeTheatresCount.value <= 2}" }
    }

    override suspend fun clearFromCache(key: String?) {
        exoPlayer?.stop()
        castPlayer?.stop()
        withContext(Dispatchers.IO) {
            delay(1.seconds)
            val cache = getCache()
            if (key == null) cache.keys.forEach { key -> cache.removeResource(key) }
            else cache.removeResource(key)
        }
    }

    fun isRangeCached(cache:  SimpleCache, key: String, startByte: Long, endByte: Long): Boolean {
        var coveredUntil = startByte
        //        Logd(TAG) { "isRangeCached cache keys=${cache.keys}" }
        val spans = cache.getCachedSpans(key).sortedBy { it.position }
        Logd(TAG) { "isRangeCached key: $key spans: ${spans.size}" }
        for (span in spans) {
            val spanStart = span.position
            val spanEnd = span.position + span.length
            if (spanEnd <= coveredUntil) continue
            if (spanStart > coveredUntil) return false
            coveredUntil = maxOf(coveredUntil, spanEnd)
            if (coveredUntil >= endByte) return true
        }
        return false
    }

    inner class SegmentSavingDataSource(private val cacheDataSource: CacheDataSource) : DataSource {
        private var currentDataSpec: DataSpec? = null
        private var mediaId: String = ""
        private var clipTempFile: UnifiedFile? = null
        private var clipTempFos: BufferedSink? = null
        private var clipStartByte: Long = 0L
        private var clipBytesWritten: Long = 0L
        private var bitrate: Int = 0
        private var isOpen = false

        override fun open(dataSpec: DataSpec): Long {
            close()
            currentDataSpec = dataSpec
            val t0 = SystemClock.elapsedRealtime()
            val byteToRead = try {
                cacheDataSource.open(dataSpec).also { isOpen = true }
            } catch (e: Throwable) {
                isOpen = false
                try { cacheDataSource.close() } catch (_: Exception) { }
                throw e
            }
            val t1 = SystemClock.elapsedRealtime()
            //        Logd(TAG) { "open requested=${dataSpec.uri} resolved=${cacheDataSource.uri}" }
            Logd(TAG) { "open ${t1 - t0}ms requested=${dataSpec.uri} resolved=${cacheDataSource.uri}" }
            return byteToRead
        }

        private var readCalls = 0L
        private var totalBytesRead = 0L

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            val bytesRead = cacheDataSource.read(buffer, offset, length)
            readCalls++
            if (bytesRead > 0) totalBytesRead += bytesRead
            if (readCalls % 1000 == 0L) Logd(TAG) { "read readCalls=$readCalls totalBytes=$totalBytesRead" }
            if (isRecordingFlow.value) {
                //            if (readCalls % 100 == 0L) Logd(TAG) { "read isRecording readCalls=$readCalls totalBytes=$totalBytesRead" }
                if (bytesRead > 0) {
                    clipTempFos?.write(buffer, offset, bytesRead)
                    clipBytesWritten += bytesRead
                } else if (bytesRead == -1) clipTempFos?.flush()
            }
            return bytesRead
        }

        override fun close() {
            if (!isOpen) return
            try { cacheDataSource.close()
            } finally {
                isOpen = false
                currentDataSpec = null
            }
        }

        fun startRecording(startPositionMs: Long, bitrate: Int, tmpDir: UnifiedFile) {
            if (!isRecordingFlow.value) {
                isRecordingFlow.update { true }
                this.bitrate = bitrate
                clipTempFile = tmpDir / "clip_temp_${nowInMillis()}.tmp"
                clipTempFos = clipTempFile!!.sink().buffer()
                clipStartByte = (startPositionMs * bitrate / 8 / 1000)
                clipBytesWritten = 0L
                Logd(TAG) { "Started recording at byte offset $clipStartByte" }
            } else Loge(TAG, "Cannot start recording: tempDir not set or already recording")
        }

        fun stopRecording(endPositionMs: Long): UnifiedFile? {
            Logd(TAG) { "stopRecording isRecording: ${isRecordingFlow.value}" }
            if (isRecordingFlow.value) {
                isRecordingFlow.update { false }
                clipTempFos?.flush()
                clipTempFos?.close()
                val endByte = (endPositionMs * bitrate / 8 / 1000)
                Logd(TAG) { "stopRecording at byte offset $endByte, written: $clipBytesWritten" }
                return clipTempFile?.takeIf { runBlocking { it.exists() } && clipBytesWritten > 0 }
            }
            return null
        }

        override fun getUri(): Uri? = cacheDataSource.uri
        override fun addTransferListener(transferListener: TransferListener) {
            cacheDataSource.addTransferListener(transferListener)
        }

        override fun getResponseHeaders(): Map<String, List<String>> {
            return cacheDataSource.responseHeaders
        }
    }

    inner class SegmentSavingDataSourceFactory(private val upstreamFactory: CacheDataSource.Factory) : DataSource.Factory {
        @Volatile
        var currentDataSource: SegmentSavingDataSource? = null
            private set

        override fun createDataSource(): DataSource {
            return SegmentSavingDataSource(upstreamFactory.createDataSource()).also { currentDataSource = it }
        }
    }

    override fun recordClip(startPositionMs: Long, endPositionMs: Long?) {
        val mediaItem = exoPlayer!!.currentMediaItem ?: run {
            Loge(TAG, "recordClip failed: No current media item.")
            return
        }
        val uri = mediaItem.localConfiguration?.uri ?: run {
            Loge(TAG, "recordClip failed: No URI in MediaItem.")
            return
        }
        val tracks = exoPlayer!!.currentTracks
        val audioFormat = tracks.groups.asSequence()
            .flatMap { group -> (0 until group.length).map { group.getTrackFormat(it) } }
            .firstOrNull { it.sampleMimeType?.startsWith("audio/") == true }
        if (audioFormat == null) {
            Loge(TAG,  "recordClip failed: No audio track found.")
            return
        }
        val mimeType = audioFormat.sampleMimeType
        Logd(TAG) { "mimeType: [$mimeType]" }
        val ext = getFileExtensionFromMimeType(mimeType)
        if (ext == null) {
            Loge(TAG, "recordClip failed: Audio format not supported for recording: $ext")
            return
        }
        if (endPositionMs == null) {
            if (uri.scheme == "file" || uri.scheme == "content") {
                Logd(TAG) { "uri is file or content, will extract from the file." }
                return
            }
            curDataSource = recordingFactory?.currentDataSource
            curDataSource?.startRecording(startPositionMs, streamsManager.bitrateFlow.value, cacheDir)
            val currentPos = exoPlayer!!.currentPosition
            val seekTarget = (currentPos - 1000L).coerceAtLeast(0L)
            exoPlayer?.seekTo(seekTarget)
            return
        }

        appIOScope.launch {
            val clipname = "${durationStringShort(startPositionMs, false, "m")}-${durationStringShort(endPositionMs, false, "m")}.$ext"
            val outputFile = curMediaFlow.value!!.getClipFile(clipname)
            when {
                uri.scheme == "file" || uri.scheme == "content" -> {
                    val bytesPerSecond = streamsManager.bitrateFlow.value / 8.0
                    val startByte = (startPositionMs * bytesPerSecond / 1000).toLong()
                    val endByte = (endPositionMs * bytesPerSecond / 1000).toLong()
                    val bytesToRead = endByte - startByte
                    val tempFile = cacheDir / "temp_segment.${outputFile.extension}"
                    try {
                        val sourceFile = uri.toUF()
                        val allBytes = sourceFile.readBytes()
                        val segmentBytes = allBytes.sliceArray(startByte.toInt() until (startByte + bytesToRead).toInt())
                        tempFile.writeBytes(segmentBytes)
                        val segment = tempFile.readBytes()
                        if (segment.isNotEmpty()) {
                            val adjustedSegment = when (audioFormat.sampleMimeType) {
                                "audio/mp3" -> adjustMp3Clip(segment)
                                "audio/aac" -> adjustRawAacClip(segment)
                                "audio/ogg" -> adjustLocalOggClip(segment)
                                "audio/mp4" -> adjustLocalMp4Clip(segment)
                                else -> segment
                            }
                            outputFile.writeBytes(adjustedSegment)
                            upsert(curMediaFlow.value!!) { it.clips.add(clipname) }
                            Logd(TAG) { "Saved local clip to: ${outputFile.absPath}" }
                        } else Loge(TAG, "recordClip: Failed to extract segment from local media")
                    } catch (e: Exception) { Loge(TAG, e, "recordClip failed: FileKit operation failed") } finally { tempFile.delete() }
                }
                else -> {   // streaming
                    Logd(TAG) { "curDataSource==null: ${curDataSource==null}" }
                    val tempFileDS = curDataSource?.stopRecording(endPositionMs)
                    val key = curMediaFlow.value!!.id.toString()

                    if (tempFileDS != null) {
                        Logd(TAG) { "Segment not available in cache or full file extraction. Trying with player extract" }
                        val bytesPerSecond = streamsManager.bitrateFlow.value / 8.0
                        val startByte = (startPositionMs * bytesPerSecond / 1000).toLong()
                        val endByte = (endPositionMs * bytesPerSecond / 1000).toLong()
                        val bytesToRead = endByte - startByte
                        val tempOutput = outputFile.parent()!! / "temp_segment.${outputFile.extension}"
                        try {
                            tempFileDS.source().buffer().use { input ->
                                val segmentData = input.readByteArray(bytesToRead)
                                val totalRead = segmentData.size
                                tempOutput.writeBytes(segmentData)
                                Logd(TAG) { "Total written: $totalRead bytes" }
                            }
                        } catch (e: Exception) { Loge(TAG, e, "recordClip: Failed to extract from temp files") }
                        val segment = tempOutput.readBytes()
                        tempOutput.delete()
                        if (segment.isNotEmpty()) {
                            val adjustedSegment = when (audioFormat.sampleMimeType) {
                                "audio/mp3" -> adjustMp3Clip(segment)
                                "audio/aac" -> adjustRawAacClip(segment)
                                "audio/ogg" -> adjustOggClip(segment, key, startByte, endByte)
                                "audio/mp4" -> adjustMp4Clip(segment, key, startByte, endByte)
                                else -> segment
                            }
                            outputFile.writeBytes(adjustedSegment)
                            upsert(curMediaFlow.value!!) { it.clips.add(clipname) }
                            Logd(TAG) { "Saved clip to: ${outputFile.absPath}" }
                        } else Loge(TAG, "recordClip: Failed to extract segment from temp file")
                        tempFileDS.delete()
                    } else Loge(TAG, "recordClip: Failed saving clip: No temp file available after stopping recording")
                }
            }
        }
    }

    private fun adjustMp3Clip(bytes: ByteArray): ByteArray = bytes
    private fun adjustRawAacClip(bytes: ByteArray): ByteArray = bytes

    private fun adjustOggClip(bytes: ByteArray, key: String, startByte: Long, endByte: Long): ByteArray {
        if (startByte > 0) {
            val headerBytes = getHeaderBytesFromCache(key, 1024)
            return headerBytes?.plus(bytes) ?: bytes
        }
        return bytes
    }

    private fun adjustMp4Clip(bytes: ByteArray, key: String, startByte: Long, endByte: Long): ByteArray {
        if (startByte > 0 || endByte < spansTotalLength(key)) {
            Logt(TAG,  "MP4 clip may not be playable without re-muxing.")
            val fullFileBytes = getFullFileFromCache(key)
            return fullFileBytes ?: bytes
        }
        return bytes
    }
    private fun adjustLocalOggClip(bytes: ByteArray): ByteArray = bytes
    private fun adjustLocalMp4Clip(bytes: ByteArray): ByteArray {
        Logt(TAG,  "Local MP4 clip may not be playable without re-muxing.")
        return bytes
    }

    private fun getHeaderBytesFromCache(key: String, maxHeaderSize: Int): ByteArray? {
        val cache = getCache()
        val firstSpan = cache.getCachedSpans(key).minByOrNull { it.position } ?: return null
        if (firstSpan.position > 0 || firstSpan.file?.exists() != true) return null
        return firstSpan.file!!.inputStream().use { input ->
            val buffer = ByteArray(maxHeaderSize)
            val bytesRead = input.read(buffer, 0, maxHeaderSize)
            if (bytesRead > 0) buffer.copyOf(bytesRead) else null
        }
    }

    private fun getFullFileFromCache(key: String): ByteArray? {
        val cache = getCache()
        val spans = cache.getCachedSpans(key).sortedBy { it.position }
        if (spans.isEmpty()) return null
        val outputStream = ByteArrayOutputStream()
        spans.forEach { span -> span.file?.inputStream()?.use { it.copyTo(outputStream) } }
        return outputStream.toByteArray().takeIf { it.isNotEmpty() }
    }

    private fun spansTotalLength(key: String): Long = getCache().getCachedSpans(key).sumOf { it.length }

    private fun getFileExtensionFromMimeType(mimeType: String?): String? {
        return when (mimeType) {
            "audio/mp3", "audio/mpeg" -> "mp3"
            "audio/aac" -> "aac"
            "audio/mp4" -> "m4a"
            "audio/ogg" -> "ogg"
            else -> null
        }
    }

    fun Player.contentPositionToByte(positionMs: Long): Long? {
        val timeline = currentTimeline
        if (timeline.isEmpty) return null
        val window = Timeline.Window()
        timeline.getWindow(currentMediaItemIndex, window)
        val format = currentTracks.groups.firstOrNull { it.isSelected }?.getTrackFormat(0)
        val bitrate = format?.averageBitrate?.takeIf { it != Format.NO_VALUE } ?: return null
        return (positionMs * bitrate) / 8000 // bps to bytes
    }

    override fun onDestroy() {
        exoplayerListener?.let { exoPlayer?.removeListener(it) }
        exoplayerOffloadListener?.let { exoPlayer?.removeAudioOffloadListener(it) }
        exoplayerListener = null
        exoplayerOffloadListener = null
        loudnessEnhancer = null
//        httpDataSourceFactory = null

        castPlayer = null
        exoPlayer = null
        httpEngine = null
        cronetEngine = null

        appIOScope.launch { releaseCache() }

        super.onDestroy()
    }

    companion object {
        private const val TAG = "Media3Player"

//        private const val ACTION_PLAYER_STATUS_CHANGED: String = "action.ac.mdiq.podcini.service.playerStatusChanged"
//        private const val AVRCP_ACTION_PLAYER_STATUS_CHANGED = "com.android.music.playstatechanged"
//        private const val AVRCP_ACTION_META_CHANGED = "com.android.music.metachanged"

        const val BUFFERING_STARTED: Int = -1
        const val BUFFERING_ENDED: Int = -2

        private var enableFloat = false     // float is not well handled in Android devices

        private val networkExecutor = Executors.newSingleThreadExecutor()

        var httpEngine: HttpEngine? = null
        var cronetEngine: CronetEngine? = null

        @Volatile private var simpleCache: SimpleCache? = null
        private val cacheMutex = Mutex()
        suspend fun initCache() = withContext(Dispatchers.IO) {
            cacheMutex.withLock {
                simpleCache?.let { return@withLock }
                val appContext = getAppContext()
                val cacheDir = File(appContext.cacheDir, "media_cache")
                if (!cacheDir.exists()) cacheDir.mkdirs()
                val databaseProvider = StandaloneDatabaseProvider(appContext)
                val evictor = LeastRecentlyUsedCacheEvictor(streamingCacheSizeMB * 1024L * 1024L)
                simpleCache = SimpleCache(cacheDir, evictor, databaseProvider)
            }
        }

        fun getCache(): SimpleCache {
            return simpleCache ?: runBlocking { initCache(); simpleCache!! }
        }

        private suspend fun releaseCache() = cacheMutex.withLock {
            simpleCache?.release()
            simpleCache = null
        }

        private fun createCronetEngine(config: ProxyConfig?, executor: Executor): CronetEngine {
            val builder = CronetEngine.Builder(getAppContext())
            builder.enableHttp2(true)
                .enableQuic(true)
                .enableBrotli(true)
                .setStoragePath(File(getAppContext().cacheDir, "cronet").apply { mkdirs() }.absolutePath)
                .enableHttpCache(CronetEngine.Builder.HTTP_CACHE_DISK_NO_HTTP, 10L * 1024 * 1024)
            if (config?.type == Type.HTTP && !config.host.isNullOrEmpty()) {
                val port = if (config.port > 0) config.port else ProxyConfig.DEFAULT_PORT
                val proxy = Proxy.createHttpProxy(Proxy.SCHEME_HTTP, config.host!!, port, executor,
                    object : Proxy.HttpConnectCallback() {
                        override fun onBeforeRequest(request: Request) {
                            if (!config.username.isNullOrEmpty() && config.password != null) {
                                val credentials = "${config.username}:${config.password}"
                                val encoded = Base64.encodeToString(credentials.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
                                request.proceed(listOf(Pair("Proxy-Authorization", "Basic $encoded")))
                            } else request.proceed(emptyList())
                        }
                        override fun onResponseReceived(responseHeaders: MutableList<Pair<String, String>>, statusCode: Int): Int {
                            return RESPONSE_ACTION_PROCEED
                        }
                    }
                )
                val proxyOptions = ProxyOptions.fromProxyList(listOf(proxy), ProxyOptions.ALL_PROXIES_FAILED_BEHAVIOR_DISALLOW_DIRECT)
                builder.setProxyOptions(proxyOptions)
            }
            return builder.build()
        }

        fun createDataSourceEngine() {
            val appContext = getAppContext()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= 7 && (proxyConfig == null || proxyConfig!!.host == null)) {
                Logd(TAG) { "createHttpDataSourceFactory setting HttpEngine" }
                if (httpEngine == null) httpEngine = HttpEngine.Builder(appContext).setEnableQuic(true).setEnableHttp2(true)
                    .setStoragePath(File(appContext.cacheDir, "httpengine").apply { mkdirs() }.absolutePath)
                    .setEnableHttpCache(HttpEngine.Builder.HTTP_CACHE_DISK_NO_HTTP, 10L * 1024 * 1024).build()
            } else if (cronetEngine == null) cronetEngine = createCronetEngine(proxyConfig, networkExecutor)
        }

        private fun buildMetadata(e: Episode): MediaMetadata {
            val date = Instant.fromEpochMilliseconds(e.pubDate).toLocalDateTime(TimeZone.UTC).date

            val builder = MediaMetadata.Builder()
                .setIsBrowsable(false).setIsPlayable(true).setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
                .setTitle(e.title).setDisplayTitle(e.title).setSubtitle(e.feed?.title ?: "")
                .setDescription(e.description ?: "")
                // Release date (expects "YYYY-MM-DD" format)
                .setRecordingDay(date.day).setRecordingMonth(date.month.number).setRecordingYear(date.year)
                .setArtist(e.feed?.title ?: "").setAlbumArtist(e.feed?.title ?: "").setAlbumTitle(e.feed?.title ?: "")
                .setArtworkUri(((e.images.firstOrNull() ?: e.feed?.images?.firstOrNull())?.href ?: "").toSafeUri())
            return builder.build()
        }
    }
}
