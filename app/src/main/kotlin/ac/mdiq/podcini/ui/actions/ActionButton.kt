package ac.mdiq.podcini.ui.actions

import ac.mdiq.podcini.PodciniApp.Companion.appIOScope
import ac.mdiq.podcini.PodciniApp.Companion.getAppContext
import ac.mdiq.podcini.R
import ac.mdiq.podcini.playback.BasePlayer.Companion.handleAudioFocus
import ac.mdiq.podcini.playback.PlaybackService
import ac.mdiq.podcini.playback.PlaybackStarter
import ac.mdiq.podcini.playback.TTSEngine
import ac.mdiq.podcini.playback.TTSEngine.doTTS
import ac.mdiq.podcini.playback.TTSEngine.doTTSNow
import ac.mdiq.podcini.playback.TTSEngine.ensureTTS
import ac.mdiq.podcini.playback.TTSEngine.tts
import ac.mdiq.podcini.playback.TTSEngine.ttsJob
import ac.mdiq.podcini.playback.TTSEngine.ttsTmpFiles
import ac.mdiq.podcini.playback.actQueueFlow
import ac.mdiq.podcini.playback.activeTheatresCount
import ac.mdiq.podcini.playback.isCurMedia
import ac.mdiq.podcini.playback.isPlaying
import ac.mdiq.podcini.playback.theatres
import ac.mdiq.podcini.shared.Accessibility
import ac.mdiq.podcini.sourcing.StreamsManager
import ac.mdiq.podcini.sourcing.clientByEpisode
import ac.mdiq.podcini.sourcing.download.DownloadRequest.Companion.requestFor
import ac.mdiq.podcini.sourcing.download.Downloader
import ac.mdiq.podcini.sourcing.download.Downloader.Companion.isDownloading
import ac.mdiq.podcini.sourcing.download.EpisodeDLManager
import ac.mdiq.podcini.storage.database.appPrefsFlow
import ac.mdiq.podcini.storage.database.deleteEpisodesWarnLocalRepeat
import ac.mdiq.podcini.storage.database.deleteMedia
import ac.mdiq.podcini.storage.database.isDownloadable
import ac.mdiq.podcini.storage.database.prefStreamOverDownload
import ac.mdiq.podcini.storage.database.upsert
import ac.mdiq.podcini.storage.database.upsertBlk
import ac.mdiq.podcini.storage.model.DownloadResult.Companion.logDownloadResult
import ac.mdiq.podcini.storage.model.Episode
import ac.mdiq.podcini.storage.model.Feed
import ac.mdiq.podcini.storage.model.tmpQueue
import ac.mdiq.podcini.storage.specs.EpisodeState
import ac.mdiq.podcini.storage.utils.toUF
import ac.mdiq.podcini.ui.compose.AnyDialog
import ac.mdiq.podcini.ui.compose.CommonPopupCard
import ac.mdiq.podcini.ui.compose.confirm
import ac.mdiq.podcini.utils.EventFlow
import ac.mdiq.podcini.utils.FlowEvent
import ac.mdiq.podcini.utils.Logd
import ac.mdiq.podcini.utils.Loge
import ac.mdiq.podcini.utils.LogeFor
import ac.mdiq.podcini.utils.Logs
import ac.mdiq.podcini.utils.Logt
import ac.mdiq.podcini.utils.NetworkUtils
import ac.mdiq.podcini.utils.NetworkUtils.mobileAllowEpisodeDownload
import ac.mdiq.podcini.utils.NetworkUtils.networkMonitor
import ac.mdiq.podcini.utils.openInSystemDefault
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.coroutines.cancellation.CancellationException

class ActionButton(var item: Episode, val feed: Feed? = null, val preferSingle: Boolean = false, typeInit: ButtonTypes = ButtonTypes.NULL) {
    private val TAG = this::class.simpleName ?: "ActionButton"

    private var playerId = 0

    private var _type = mutableStateOf(typeInit)
    var type: ButtonTypes
        get() = _type.value
        set(value) {
//            Logd(TAG) { "set ButtonTypes to $value" }
            _type.value = value
            label = value.labelRes
            drawable = value.drawable
        }

    var typeToCancel: ButtonTypes = ButtonTypes.DOWNLOAD

    var processing = mutableIntStateOf(-1)

    var speaking = mutableStateOf(false)

    var label by mutableIntStateOf(typeInit.labelRes)
    var drawable by mutableIntStateOf(typeInit.drawable)

    var downloadJob: Job? = null

    init {
        if (type == ButtonTypes.NULL) {
//            if (feed?.prefActionType !in playActions.map { it.name })
//                try { type = ButtonTypes.valueOf(feed!!.prefActionType!!) } catch (e: Throwable) { Loge(TAG, "error in getting feed prefActionType: ${feed?.prefActionType}") }
//            else update(item)
            update(item)
        }
    }

    fun onClick() {
        val context = getAppContext()
        handleAudioFocus = true
        fun fileNotExist(): Boolean {
            if (!item.isDownloaded()) {
                Loge(TAG, context.getString(R.string.error_file_not_found) + ": ${item.title}")
                val episode_ = upsertBlk(item) { it.fileUrl = null }
                EventFlow.postEvent(FlowEvent.EpisodeMediaEvent.removed(episode_))
                update(episode_)
                return true
            }
            return false
        }
        fun checkAccessibility(stream: ()->Unit) {
            if (item.accessibility >= Accessibility.MEMBERSHIP.code) {
                confirm(title = context.getString(R.string.accessibility), message = context.getString(R.string.confirm_accessibility_Stream, Accessibility.fromCode(item.accessibility).name),
                    confirmRes = R.string.OK, cancelRes = R.string.cancel_label,
                    onConfirm = { stream() })
            } else stream()
        }

        fun checkStreamPermission(stream: ()->Unit) {
            if (!NetworkUtils.isStreamingAllowed) {
                confirm(title = context.getString(R.string.stream_label), message = context.getString(R.string.confirm_mobile_streaming_notification_message),
                    confirmRes = R.string.confirm_mobile_streaming_button_always, cancelRes = R.string.cancel_label, neutralRes = R.string.confirm_mobile_streaming_button_once,
                    onConfirm = {
                        NetworkUtils.mobileAllowStreaming = true
                        stream()
                    },
                    onNeutral = { stream() })
                return
            } else stream()
        }
        fun askForPlayer(play: (Int)->Unit) {
            confirm(title = context.getString(R.string.select_player),
                message = "",
                confirmRes = R.string.the_default,
                cancelRes = R.string.secondary,
                onConfirm = {
                    playerId = 0
                    play(playerId) },
                onCancel = {
                    playerId = 1
                    play(playerId)
                })
            return
        }
        fun shouldNotDownload(): Boolean {
            if (item.downloadUrl.isNullOrBlank()) {
                LogeFor(TAG, item.id, "episode downloadUrl is null or blank")
                return true
            }
            val isDownloading = isDownloading(item.downloadUrl!!)
            return isDownloading || item.downloaded
        }
        Logd(TAG) { "onClick type: $type" }
        when (type) {
            ButtonTypes.WEBSITE -> if (!item.link.isNullOrEmpty()) openInSystemDefault(item.link!!)
            ButtonTypes.CANCEL -> {
                if (typeToCancel == ButtonTypes.DOWNLOAD || typeToCancel == ButtonTypes.DOWNLOAD_DIY) {
                    downloadJob?.cancel()
                    runBlocking { EpisodeDLManager.manager.cancel(item, delete = true) }
                    if (appPrefsFlow!!.value.enableAutoDl) appIOScope.launch { upsert(item) { it.isAutoDownloadEnabled = false } }
                    type = ButtonTypes.DOWNLOAD
                } else if (typeToCancel == ButtonTypes.TTS) {
                    appIOScope.launch { for (p in ttsTmpFiles) p.toUF().delete() }
                    TTSEngine.ttsWorking = false
                    processing.intValue = -1
                    ttsJob?.cancel()
                    ttsJob = null
                    type = ButtonTypes.TTS
                }
            }
            ButtonTypes.PLAY -> {
                if (fileNotExist()) return
                if (activeTheatresCount.value == 1) PlaybackStarter(item).start(0)
                else askForPlayer { i-> PlaybackStarter(item).start(i) }
            }
            ButtonTypes.PLAY_ONE -> {
                if (fileNotExist()) return
                if (activeTheatresCount.value == 1) {
                    PlaybackStarter(item).start(0)
                    actQueueFlow.update { tmpQueue() }
                } else askForPlayer { i->
                    PlaybackStarter(item).start(i)
                    actQueueFlow.update { tmpQueue() }
                }
            }
            ButtonTypes.PLAY_REPEAT -> {
                if (fileNotExist()) return
                if (activeTheatresCount.value == 1) {
                    PlaybackStarter(item).setToRepeat(true).start(0)
                    actQueueFlow.update { tmpQueue() }
                } else askForPlayer { i->
                    PlaybackStarter(item).setToRepeat(true).start(i)
                    actQueueFlow.update { tmpQueue() }
                }
            }
            ButtonTypes.REPEAT_THIS -> {
                if (PlaybackService.playbackService?.isServiceReady() == true && isCurMedia(item)) {
                    for (i in 0..1) {
                        if (item.id != theatres[i].mPlayerFlow.value?.curMediaFlow?.value?.id) continue
                        val player = theatres[i].mPlayerFlow.value!!
                        player.shouldRepeatFlow.update { true }
                        player.setRepeat(true)
                        return
                    }
                }
                Loge(TAG, "failed setting player to repeat the media")
            }
            ButtonTypes.STREAM -> {
                //        Logd("StreamActionButton") { "item.feed: ${item.feedId}" }
                checkAccessibility {
                    checkStreamPermission {
                        if (activeTheatresCount.value == 1) {
                            PlaybackStarter(item).shouldStreamThisTime(true).start(0)
                        } else askForPlayer { i -> PlaybackStarter(item).shouldStreamThisTime(true).start(i) }
                    }
                }
            }
            ButtonTypes.STREAM_REPEAT -> {
                //        Logd("StreamActionButton") { "item.feed: ${item.feedId}" }
                checkAccessibility {
                    checkStreamPermission {
                        if (activeTheatresCount.value == 1) {
                            PlaybackStarter(item).shouldStreamThisTime(true).setToRepeat(true).start(0)
                            actQueueFlow.update { tmpQueue() }
                        } else askForPlayer { i ->
                            PlaybackStarter(item).shouldStreamThisTime(true).setToRepeat(true).start(i)
                            actQueueFlow.update { tmpQueue() }
                        }
                    }
                }
            }
            ButtonTypes.STREAM_ONE -> {
                checkAccessibility {
                    if (activeTheatresCount.value == 1) {
                        PlaybackStarter(item).shouldStreamThisTime(true).start(0)
                        actQueueFlow.update { tmpQueue() }
                    } else askForPlayer { i ->
                        PlaybackStarter(item).shouldStreamThisTime(true).start(i)
                        actQueueFlow.update { tmpQueue() }
                    }
                }
            }
            ButtonTypes.DELETE -> {
                appIOScope.launch { deleteEpisodesWarnLocalRepeat(listOf(item)) }
                update(item)
            }
            ButtonTypes.PAUSE -> {
                if (isPlaying(item, playerId)) {
                    theatres[playerId].mPlayerFlow.value?.pause(false)
                    update(item)
//                    for (i in 0..1) {
//                        if (item.id != theatres[i].mPlayerFlow.value?.curMediaFlow?.value?.id) continue
//                        theatres[i].mPlayerFlow.value?.pause(false)
//                        update(item)
//                    }
                }
                if (tts?.isSpeaking == true) tts?.stop()
            }
            ButtonTypes.DOWNLOAD -> {
                if (shouldNotDownload()) {
                    Logt(TAG, "not suitable for download")
                    return
                }
                fun downloadNow() {
                    downloadJob = appIOScope.launch {
                        val request = requestFor(item)?: return@launch
                        val downloader = Downloader(request)
                        try {
                            downloader.downloadMedia()
                            if (downloader.result.isSuccessful) {
                                request.updateDB()
                                logDownloadResult(downloader.result)
                            }
                        } catch (e: CancellationException) { deleteMedia(item) }
                        catch (e: Exception) {
                            Logs(TAG, e, "failed performDownload exception on downloader.call()")
                            logDownloadResult(downloader.result)
                        }
                    }
                    typeToCancel = ButtonTypes.DOWNLOAD
                    type = ButtonTypes.CANCEL
                }
                if (mobileAllowEpisodeDownload || !networkMonitor.isNetworkRestricted) {
                    downloadNow()
                    Logd(TAG) { "downloading ${item.title}" }
                    return
                }
                confirm(title = context.getString(R.string.confirm_mobile_download_dialog_title),
                    message = context.getString(if (networkMonitor.isNetworkRestricted && networkMonitor.isVpnOverWifi) R.string.confirm_mobile_download_dialog_message_vpn else R.string.confirm_mobile_download_dialog_message),
                    confirmRes = R.string.confirm_mobile_download_dialog_download_later,
                    cancelRes = R.string.cancel_label,
                    neutralRes = R.string.confirm_mobile_download_dialog_allow_this_time,
                    onConfirm = { EpisodeDLManager.manager.download( listOf(item)) },
                    onNeutral = { downloadNow() })
            }
            ButtonTypes.DOWNLOAD_DIY -> {
                if (shouldNotDownload()) {
                    Logt(TAG, "not suitable for download")
                    return
                }
//                val client = clientByEpisode(item) ?: return
                val sm = StreamsManager(item)
                fun downloadSpecial() {
                    downloadJob = appIOScope.launch {
                        val request = requestFor(item, sm)?: return@launch
                        val downloader = Downloader(request)
                        try {
                            downloader.downloadMedia()
                            if (downloader.result.isSuccessful) {
                                request.updateDB()
                                logDownloadResult(downloader.result)
                            }
                        } catch (e: CancellationException) { deleteMedia(item) }
                        catch (e: Exception) {
                            Logs(TAG, e, "failed performDownload exception on downloader.call()")
                            logDownloadResult(downloader.result)
                        }
                    }
                    typeToCancel = ButtonTypes.DOWNLOAD_DIY
                    type = ButtonTypes.CANCEL
                }
                if (mobileAllowEpisodeDownload || !networkMonitor.isNetworkRestricted) {
                    appIOScope.launch { sm.getAVSpecs() }
                    AnyDialog = { sm.StreamChanger(onDismiss={ AnyDialog = null }) { _, _ -> downloadSpecial() } }
                    return
                }
                confirm(title = context.getString(R.string.confirm_mobile_download_dialog_title),
                    message = context.getString(if (networkMonitor.isNetworkRestricted && networkMonitor.isVpnOverWifi) R.string.confirm_mobile_download_dialog_message_vpn else R.string.confirm_mobile_download_dialog_message),
                    confirmRes = R.string.confirm_mobile_download_dialog_allow_this_time,
                    cancelRes = R.string.cancel_label,
                    onConfirm = {
                        appIOScope.launch { sm.getAVSpecs() }
                        AnyDialog = { sm.StreamChanger(onDismiss={ AnyDialog = null }) { _, _ -> downloadSpecial() } }
                    },
                )
            }
            ButtonTypes.TTS_NOW -> {
                Logd("JUSTTTSButton") { "onClick called" }
                type = ButtonTypes.PAUSE
                ensureTTS()
                confirm(title = context.getString(R.string.choose_tts_source),
                    message = "",
                    confirmRes = R.string.description_label,
                    cancelRes = R.string.cancel_label,
                    neutralRes = R.string.transcript,
                    onConfirm = { doTTSNow(item, 1) { speaking.value = it} },
                    onNeutral = { doTTSNow(item, 2) { speaking.value = it}  })
            }
            ButtonTypes.TTS -> {
                Logd("TTSActionButton") { "onClick called" }
//                if (item.link.isNullOrEmpty()) {
//                    Loge(TAG, context.getString(R.string.episode_has_no_content))
//                    type = ButtonTypes.NULL
//                    return
//                }
                confirm(title = context.getString(R.string.choose_tts_source),
                    message = "",
                    confirmRes = R.string.description_label,
                    cancelRes = R.string.cancel_label,
                    neutralRes = R.string.transcript,
                    onConfirm = {
                        typeToCancel = ButtonTypes.TTS
                        type = ButtonTypes.CANCEL
                        doTTS(item, 1, { processing.intValue = it }) { update(it) }
                    },
                    onNeutral = {
                        typeToCancel = ButtonTypes.TTS
                        type = ButtonTypes.CANCEL
                        doTTS(item, 2, { processing.intValue = it }) { update(it) }
                    })
            }
            ButtonTypes.PLAY_LOCAL -> {
                if (PlaybackService.playbackService?.isServiceReady() == true && isCurMedia(item)) {
                    for (i in 0..1) {
                        if (item.id != theatres[i].mPlayerFlow.value?.curMediaFlow?.value?.id) continue
                        theatres[i].mPlayerFlow.value?.play()
                    }
                } else {
                    if (activeTheatresCount.value == 1) {
                        PlaybackStarter(item).start(0)
                        if (item.playState < EpisodeState.PROGRESS.code || item.playState == EpisodeState.SKIPPED.code || item.playState == EpisodeState.AGAIN.code) item = upsertBlk(item) { it.setPlayState(EpisodeState.PROGRESS) }
                    } else askForPlayer { i->
                        PlaybackStarter(item).start(i)
                        if (item.playState < EpisodeState.PROGRESS.code || item.playState == EpisodeState.SKIPPED.code || item.playState == EpisodeState.AGAIN.code) item = upsertBlk(item) { it.setPlayState(EpisodeState.PROGRESS) }
                    }
                }
//                type = ButtonTypes.PAUSE  leave it to playerStat
            }
            else -> {}
        }
    }

    fun update(item_: Episode) {
//        Logd(TAG) { "update type: $type ${item.title}" }
        item = item_
        fun undownloadedType(): ButtonTypes {
            return when {
                item.downloadUrl.isNullOrBlank() -> ButtonTypes.TTS
                item.feed == null || item.feedId == null || !isDownloadable(item) || (prefStreamOverDownload && item.feed?.prefStreamOverDownload == true) -> {
                    if (preferSingle) ButtonTypes.STREAM_ONE else ButtonTypes.STREAM
                }
                isDownloading(item.downloadUrl!!) -> ButtonTypes.CANCEL
                else -> ButtonTypes.DOWNLOAD
            }
        }
        fun typeOfDownloaded(): ButtonTypes {
            return when {
                preferSingle -> ButtonTypes.PLAY_ONE
                feed?.prefActionType in playActions.map { it.name } -> ButtonTypes.valueOf(feed!!.prefActionType!!)
                else -> ButtonTypes.PLAY
            }
        }
        if (isDownloading(item.downloadUrl)) type = ButtonTypes.CANCEL
        else when (type) {
            ButtonTypes.WEBSITE -> {}
            ButtonTypes.PLAY_LOCAL -> if (isPlaying(item, playerId)) type = ButtonTypes.PAUSE
            ButtonTypes.PLAY, ButtonTypes.PLAY_ONE, ButtonTypes.PLAY_REPEAT -> {
                if (!item.downloaded) type = undownloadedType()
                else if (isPlaying(item, playerId)) type = ButtonTypes.PAUSE
            }
            ButtonTypes.STREAM, ButtonTypes.STREAM_ONE, ButtonTypes.STREAM_REPEAT -> {
                if (isPlaying(item, playerId)) type = ButtonTypes.PAUSE
                else if (!item.fileUrl.isNullOrBlank()) type = ButtonTypes.PLAY_ONE
            }
            ButtonTypes.PAUSE -> {
                type = when {
                    item.feed?.isLocal == true -> ButtonTypes.PLAY_LOCAL
                    item.downloaded -> typeOfDownloaded()
                    feed?.prefActionType != null -> ButtonTypes.valueOf(feed.prefActionType!!)
                    item.feed == null || item.feedId == null || !isDownloadable(item) || (prefStreamOverDownload && item.feed?.prefStreamOverDownload == true) -> ButtonTypes.STREAM
                    else -> ButtonTypes.DOWNLOAD
                }
            }
            else -> {
                // TODO: ensure TTS
                //        val media = item.media ?: return TTSActionButton(item)
                //        Logd("ItemActionButton") { "forItem: local feed: ${item.feed?.isLocal} downloaded: ${item.downloaded} playing: ${isCurrentlyPlaying(item)}  ${item.title} " }
                type = when {
                    isPlaying(item, playerId) -> ButtonTypes.PAUSE
                    item.feed?.isLocal == true -> ButtonTypes.PLAY_LOCAL
                    item.downloaded -> typeOfDownloaded()
                    else -> undownloadedType()
                }
            }
        }
//        Logd(TAG) { "update type: $type" }
    }

    @Composable
    fun AltActionsDialog(isExternal: Boolean, onDismiss: () -> Unit) {
        CommonPopupCard(onDismiss = onDismiss) {
            @Composable
            fun OptionRow(type_:  ButtonTypes, reset: Boolean = false) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable {
                    val btn = ActionButton(item, typeInit = type_)
                    btn.onClick()
                    if (reset) btn.type = type_
                    onDismiss()
                }) {
                    Icon(imageVector = ImageVector.vectorResource(type_.drawable), modifier = Modifier.size(24.dp), contentDescription = "")
                    Text(stringResource(type_.labelRes))
                }
            }
            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
                Logd(TAG) { "button label: $type" }
                if (!isExternal && type !in listOf(ButtonTypes.PAUSE, ButtonTypes.TTS)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable {
                        type = ButtonTypes.TTS
                        onClick()
                        onDismiss()
                    }) {
                        Icon(imageVector = ImageVector.vectorResource(ButtonTypes.TTS.drawable), modifier = Modifier.size(24.dp), contentDescription = "TTS")
                        Text(stringResource(ButtonTypes.TTS.labelRes))
                    }
                }
                if (!isExternal && type !in listOf(ButtonTypes.PAUSE,  ButtonTypes.TTS_NOW)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable {
                        type = ButtonTypes.TTS_NOW
                        onClick()
                        onDismiss()
                    }) {
                        Icon(imageVector = ImageVector.vectorResource(ButtonTypes.TTS_NOW.drawable), modifier = Modifier.size(24.dp), contentDescription = "TTS now")
                        Text(stringResource(ButtonTypes.TTS_NOW.labelRes))
                    }
                }
                if (!isExternal && type !in listOf(ButtonTypes.PLAY, ButtonTypes.PAUSE, ButtonTypes.DOWNLOAD, ButtonTypes.DELETE, ButtonTypes.CANCEL)) {
                    val client = clientByEpisode(item)
                    if (client?.supportDownload != false) OptionRow(ButtonTypes.DOWNLOAD, true)
                }
                if (!isExternal && type !in listOf(ButtonTypes.PLAY, ButtonTypes.PAUSE, ButtonTypes.DELETE, ButtonTypes.CANCEL)) {
                    val client = clientByEpisode(item)
                    if (client?.supportDownload == true && client.attributes?.hasMultiQualities == true) OptionRow(ButtonTypes.DOWNLOAD_DIY, true)
                }
                if (!isExternal && type !in listOf(ButtonTypes.STREAM, ButtonTypes.PAUSE, ButtonTypes.DOWNLOAD, ButtonTypes.CANCEL, ButtonTypes.DELETE)) OptionRow(ButtonTypes.DELETE, true)
                if (!isExternal && type !in listOf(ButtonTypes.PAUSE, ButtonTypes.STREAM, ButtonTypes.PLAY_REPEAT, ButtonTypes.DOWNLOAD, ButtonTypes.CANCEL)) OptionRow(ButtonTypes.PLAY_REPEAT, true)
                if (!isExternal && type !in listOf(ButtonTypes.PLAY, ButtonTypes.PAUSE, ButtonTypes.STREAM, ButtonTypes.DOWNLOAD, ButtonTypes.CANCEL)) OptionRow(ButtonTypes.PLAY, true)
                if (!isExternal && type !in listOf(ButtonTypes.PAUSE, ButtonTypes.STREAM, ButtonTypes.PLAY_ONE, ButtonTypes.DOWNLOAD, ButtonTypes.CANCEL)) OptionRow(ButtonTypes.PLAY_ONE, true)
                if (!isExternal && type !in listOf(ButtonTypes.PAUSE, ButtonTypes.STREAM, ButtonTypes.DELETE)) OptionRow(ButtonTypes.STREAM, true)
                if (type !in listOf(ButtonTypes.PLAY, ButtonTypes.PAUSE, ButtonTypes.DELETE, ButtonTypes.STREAM_REPEAT)) OptionRow(ButtonTypes.STREAM_REPEAT, true)
                if (type !in listOf(ButtonTypes.PAUSE, ButtonTypes.DELETE, ButtonTypes.STREAM_ONE)) OptionRow(ButtonTypes.STREAM_ONE, true)
                if (type == ButtonTypes.PAUSE) OptionRow(ButtonTypes.REPEAT_THIS)
                if (type != ButtonTypes.WEBSITE) OptionRow(ButtonTypes.WEBSITE)
            }
        }
    }
    
}

val streamActions = listOf(ButtonTypes.STREAM, ButtonTypes.STREAM_REPEAT, ButtonTypes.STREAM_ONE)
val playActions = listOf(ButtonTypes.PLAY, ButtonTypes.PLAY_REPEAT, ButtonTypes.PLAY_ONE)

enum class ButtonTypes(val labelRes: Int, val drawable: Int) {
    NULL(R.string.null_label, R.drawable.ic_questionmark),
    PLAY(R.string.play_label, R.drawable.ic_play_24dp),
    PLAY_ONE(R.string.play_one, R.drawable.outline_play_pause_24),
    PLAY_REPEAT(R.string.play_repeat, R.drawable.outline_autoplay_24),
    STREAM(R.string.stream_label, R.drawable.ic_stream),
    STREAM_ONE(R.string.stream_one, R.drawable.play_stream_svgrepo_com),
    STREAM_REPEAT(R.string.stream_repeat, R.drawable.outline_repeat_24),
    PLAY_LOCAL(R.string.play_label, R.drawable.ic_play_24dp),
    REPEAT_THIS(R.string.repeat_this, R.drawable.baseline_repeat_one_24),

    PAUSE(R.string.pause_label, R.drawable.ic_pause),
    DOWNLOAD(R.string.download_label, R.drawable.ic_download),
    DOWNLOAD_DIY(R.string.download_diy, R.drawable.outline_download_2_24),
    CANCEL(R.string.cancel_download_label, R.drawable.ic_cancel),
    DELETE(R.string.delete_label, R.drawable.ic_delete),
    TTS(R.string.TTS_label, R.drawable.text_to_speech),
    TTS_NOW(R.string.TTS_now, R.drawable.text_to_speech_svgrepo_com),
    WEBSITE(R.string.visit_website_label, R.drawable.ic_web),

}
