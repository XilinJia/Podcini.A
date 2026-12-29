package ac.mdiq.podcini.playback

import ac.mdiq.podcini.PodciniApp
import ac.mdiq.podcini.R
import ac.mdiq.podcini.config.AppConfig
import ac.mdiq.podcini.config.AppConfig.startLiveMonitor
import ac.mdiq.podcini.sourcing.AppGatewayRegistry
import ac.mdiq.podcini.storage.database.appPrefsFlow
import ac.mdiq.podcini.storage.database.episodeById
import ac.mdiq.podcini.storage.database.fastForwardSecs
import ac.mdiq.podcini.storage.database.feedsMap
import ac.mdiq.podcini.storage.database.getEpisodes
import ac.mdiq.podcini.storage.database.queuesLive
import ac.mdiq.podcini.storage.database.realm
import ac.mdiq.podcini.storage.database.rewindSecs
import ac.mdiq.podcini.storage.model.Episode
import ac.mdiq.podcini.storage.model.Feed
import ac.mdiq.podcini.storage.utils.toSafeUri
import ac.mdiq.podcini.utils.EventFlow
import ac.mdiq.podcini.utils.FlowEvent
import ac.mdiq.podcini.utils.Logd
import ac.mdiq.podcini.utils.Loge
import ac.mdiq.podcini.utils.LogsFor
import ac.mdiq.podcini.utils.Logt
import ac.mdiq.podcini.utils.logProcess
import ac.mdiq.podcini.utils.timeIt
import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.bluetooth.BluetoothA2dp
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.KeyEvent
import android.view.ViewConfiguration
import androidx.annotation.RequiresPermission
import androidx.car.app.connection.CarConnection
import androidx.concurrent.futures.CallbackToFutureAdapter
import androidx.lifecycle.Observer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaBrowser
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.xilinjia.krdb.query.Sort
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class PlaybackService : MediaLibraryService() {
    private var mediaLibrarySession: MediaLibrarySession? = null
    private val notificationCustomButtons = NotificationCustomButton.entries.map { command -> command.commandButton }

    private var clickCount = 0
    private val clickHandler = Handler(Looper.getMainLooper())

    private var transientPause = false

    private val audioManager by lazy { getSystemService(AUDIO_SERVICE) as AudioManager }

    private lateinit var carConnection: CarConnection
    private val carConnectionObserver = Observer<Int> { connectionType ->
        val isConnected = when (connectionType) {
            CarConnection.CONNECTION_TYPE_PROJECTION -> true
            CarConnection.CONNECTION_TYPE_NATIVE -> true
            else -> false
        }
        isAutoController = isConnected
        Logd(TAG) { "carConnectionObserver Car Connection state updated: $isConnected (Type: $connectionType)" } //        if (isConnected) mediaLibrarySession?.player?.playWhenReady = false
        (theatres[0].mPlayerFlow.value as? Media3Player)?.configurePlayerForCar(isCarConnected = isConnected)
    }

    private val headsetDisconnected: BroadcastReceiver = object : BroadcastReceiver() {
        private val TAG = "headsetDisconnected"
        private val UNPLUGGED = 0
        private val PLUGGED = 1

        @RequiresPermission(Manifest.permission.VIBRATE)
        override fun onReceive(context: Context, intent: Intent) {
            // Don't pause playback after we just started, just because the receiver
            // delivers the current headset state (instead of a change)
            if (isInitialStickyBroadcast) return
            Logd(TAG) { "headsetDisconnected onReceive called with action: ${intent.action}" }
            if (intent.action == Intent.ACTION_HEADSET_PLUG) {
                val state = intent.getIntExtra("state", -1)
                Logd(TAG) { "Headset plug event. State is $state" }
                when (state) {
                    -1 -> Loge(TAG, "Received invalid ACTION_HEADSET_PLUG intent")
                    UNPLUGGED -> {}
                    PLUGGED -> unpauseIfPauseOnDisconnect(false)
                }
            }
        }
    }

    private val bluetoothStateUpdated: BroadcastReceiver = object : BroadcastReceiver() {
        @RequiresPermission(Manifest.permission.VIBRATE)
        override fun onReceive(context: Context, intent: Intent) {
            Logd(TAG) { "bluetoothStateUpdated onReceive called with action: ${intent.action}" }
            if (intent.action == BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED) {
                val state = intent.getIntExtra(BluetoothA2dp.EXTRA_STATE, -1)
                if (state == BluetoothA2dp.STATE_CONNECTED) {
                    Logd(TAG) { "Received bluetooth connection intent" }
                    unpauseIfPauseOnDisconnect(true)
                }
            }
        }
    }

    private val audioBecomingNoisy: BroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (theatres[0].mPlayerFlow.value == null) return
            // sound is about to change, eg. bluetooth -> speaker
            Logd(TAG) { "audioBecomingNoisy onReceive called with action: ${intent.action}" }
            Logd(TAG) { "Pausing playback because audio is becoming noisy" }
            transientPause = theatres[0].mPlayerFlow.value!!.isPlaying
            if (appPrefsFlow!!.value.pauseOnHeadsetDisconnect && !isCasting) theatres[0].mPlayerFlow.value?.pause(false)
        }
    }

//    private fun isOutputHeadset(device: AudioDeviceInfo): Boolean {
//        Logd(TAG) { "isOutputHeadset: ${device.type}"}
//        if (!device.isSink) return false
//        return when (device.type) {
//            AudioDeviceInfo.TYPE_WIRED_HEADSET,
//            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
//            AudioDeviceInfo.TYPE_USB_HEADSET,
//            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> true
//            AudioDeviceInfo.TYPE_BLE_HEADSET,
//            AudioDeviceInfo.TYPE_BLE_SPEAKER -> true
//            else -> false
//        }
//    }
//
//    private val audioDeviceCallback = object : AudioDeviceCallback() {
//        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
//            Logd(TAG) { "audioDeviceCallback" }
//            val isHeadsetConnected = addedDevices.any { device -> isOutputHeadset(device) }
//            if (isHeadsetConnected) {
//                Logd(TAG) { "audioDeviceCallback Audio device connected" }
//                unpauseIfPauseOnDisconnect(true)
//            }
//        }
//        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {}
//    }

    object MediaRepository {
        data class MediaCategory(val id: String, val type: String, val title: String)
//        val actQueueCategory = actQueueFlow.value.let { MediaCategory(id = it.id.toString(), type = "Queue", title = it.name) }
        val queueCategories = queuesLive.map { MediaCategory(id = it.id.toString(), type = "Queue", title = it.name) }
        val feedCategories = realm.query(Feed::class).sort("lastPlayed", sortOrder = Sort.DESCENDING).limit(5).find().map { MediaCategory(id = it.id.toString(), type = "Feed", title = it.title?.take(50)?:"No title") }
        val categories = queueCategories + feedCategories
        fun tracksInCategory(id: String): List<MediaItem> {
            val cat = categories.firstOrNull { it.id == id } ?: return listOf()
            val episodes = when (cat.type) {
                "Queue" -> {
                    val q = queuesLive.firstOrNull { it.id.toString() == id }
                    q?.episodes ?: listOf()
                }
                "Feed" -> {
                    var list = listOf<Episode>()
                    id.toLongOrNull()?.let {
                        val f = feedsMap[it]
                        if (f != null) list = getEpisodes(f.episodeFilter, f.episodeSortOrder, it, limit = 50, copy = false)
                    }
                    list
                }
                else -> listOf()
            }
            return episodes.map { e -> MediaItem.Builder().setMediaId(e.id.toString()).setMediaMetadata(MediaMetadata.Builder().setTitle(e.title ?: "No title").setArtist(e.feed?.title ?: "Unknown feed").setIsBrowsable(false).setIsPlayable(true).setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC).setArtworkUri(((e.images.firstOrNull() ?: e.feed?.images?.firstOrNull())?.href ?: "").toSafeUri()).build()).build() }
        }
    }

    inner class MediaLibrarySessionCK : MediaLibrarySession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            Logd(TAG) { "in MyMediaSessionCallback onConnect" }
            when {
                session.isMediaNotificationController(controller) -> {
                    Logd(TAG) { "MyMediaSessionCallback onConnect isMediaNotificationController" }
                    val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().apply {
                        NotificationCustomButton.entries.forEach { it.commandButton.sessionCommand?.let(::add) }
                    }.build()
                    val playerCommands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                        .remove(Player.COMMAND_SEEK_TO_PREVIOUS)
                        .remove(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                        .remove(Player.COMMAND_SEEK_TO_NEXT)
                        .remove(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                        .build()
                    return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                        .setAvailableSessionCommands(sessionCommands)
                        .setAvailablePlayerCommands(playerCommands)
                        .setMediaButtonPreferences(buildMediaButtonPreferences(appPrefsFlow!!.value.showSkip))
                        .build()
                }
                session.isAutoCompanionController(controller) -> {
                    Logd(TAG) { "MyMediaSessionCallback onConnect isAutoCompanionController" }
                    val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon().apply {
                        notificationCustomButtons.forEach { commandButton ->
                            Logd(TAG) { "MyMediaSessionCallback onConnect commandButton ${commandButton.displayName}" }
                            commandButton.sessionCommand?.let(::add)
                        }
                    }.build()
                    val playerCommands = MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS.buildUpon()
                        .remove(Player.COMMAND_SEEK_TO_PREVIOUS)
                        .remove(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                        .remove(Player.COMMAND_SEEK_TO_NEXT)
                        .remove(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                        .build()
                    return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                        .setAvailableSessionCommands(sessionCommands)
                        .setAvailablePlayerCommands(playerCommands)
                        .setMediaButtonPreferences(buildMediaButtonPreferences(appPrefsFlow!!.value.showSkip))
                        .build()
                }
                else -> {
                    Logd(TAG) { "MyMediaSessionCallback onConnect other controller: $controller" }
                    return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller).build()
                }
            }
        }
        override fun onPostConnect(session: MediaSession, controller: MediaSession.ControllerInfo) {
            super.onPostConnect(session, controller)
            Logd(TAG) { "MyMediaSessionCallback onPostConnect" }
            if (notificationCustomButtons.isNotEmpty()) mediaLibrarySession?.setCustomLayout(notificationCustomButtons)
        }
        override fun onCustomCommand(session: MediaSession, controller: MediaSession.ControllerInfo, customCommand: SessionCommand, args: Bundle): ListenableFuture<SessionResult> {
            val player = theatres[0].mPlayerFlow.value
            Logd(TAG) { "MyMediaSessionCallback onCustomCommand ${customCommand.customAction}" }
            when (customCommand.customAction) {
                NotificationCustomButton.RESTART.customAction -> player?.seekTo(0)
                NotificationCustomButton.REWIND.customAction -> player?.seekDelta(-rewindSecs * 1000)
                NotificationCustomButton.FORWARD.customAction -> player?.seekDelta(fastForwardSecs * 1000)
                NotificationCustomButton.SKIP.customAction -> if (appPrefsFlow!!.value.showSkip) player?.skip()
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
        override fun onPlaybackResumption(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, isForPlayback: Boolean): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            Logd(TAG) { "MyMediaSessionCallback onPlaybackResumption isForPlayback: $isForPlayback" }
            mediaSession.player.playWhenReady = false
            val player = theatres[0].mPlayerFlow.value as? Media3Player
            val lastItem = player?.mediaItem
            if (lastItem != null) {
                val lastPositionMs = player.getPosition().toLong()
                val result = MediaSession.MediaItemsWithStartPosition(listOf(lastItem), 0, lastPositionMs)
                return Futures.immediateFuture(result)
            }
            return super.onPlaybackResumption(mediaSession, controller, isForPlayback)
        }
        override fun onDisconnected(session: MediaSession, controller: MediaSession.ControllerInfo) {
            Logd(TAG) { "in MyMediaSessionCallback onDisconnected" }
            when {
                session.isMediaNotificationController(controller) -> {
                    Logd(TAG) { "MyMediaSessionCallback onDisconnected isMediaNotificationController" }
                }
                session.isAutoCompanionController(controller) -> {
                    Logd(TAG) { "MyMediaSessionCallback onDisconnected isAutoCompanionController" }
                }
            }
        }
        override fun onMediaButtonEvent(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, intent: Intent): Boolean {
            // appears only needed for older devices or physical buttons
            val keyEvent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) intent.extras!!.getParcelable(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
            else {
                @Suppress("DEPRECATION")
                intent.extras!!.getParcelable(Intent.EXTRA_KEY_EVENT) as? KeyEvent
            }
            Logd(TAG) { "onMediaButtonEvent ${keyEvent?.keyCode}" }
            if (keyEvent != null && keyEvent.action == KeyEvent.ACTION_DOWN && keyEvent.repeatCount == 0) {
                val keyCode = keyEvent.keyCode
                if (keyCode == KeyEvent.KEYCODE_HEADSETHOOK || keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
                    clickCount++
                    clickHandler.removeCallbacksAndMessages(null)
                    clickHandler.postDelayed({
                        when (clickCount) {
                            1 -> handleKeycode(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, false)
                            2 -> theatres[0].mPlayerFlow.value?.seekDelta(fastForwardSecs * 1000)
                            3 -> theatres[0].mPlayerFlow.value?.seekDelta(-rewindSecs * 1000)
                        }
                        clickCount = 0
                    }, ViewConfiguration.getDoubleTapTimeout().toLong())
                    return true
                } else return handleKeycode(keyCode, false)
            }
            return false
        }
//        override fun onGetItem(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String): ListenableFuture<LibraryResult<MediaItem>> {
//            Logd(TAG) { "MyMediaSessionCallback onGetItem called mediaId:$mediaId" }
//            return super.onGetItem(session, browser, mediaId)
//        }
        override fun onGetLibraryRoot(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?): ListenableFuture<LibraryResult<MediaItem>> {
            Logd(TAG) { "MyMediaSessionCallback onGetLibraryRoot called" }
            val rootItem = MediaItem.Builder().setMediaId(ROOT_ID).setMediaMetadata(MediaMetadata.Builder().setIsBrowsable(true).setIsPlayable(false).build()).build()
            return Futures.immediateFuture(LibraryResult.ofItem(rootItem, params))
        }
        override fun onGetChildren(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String, page: Int, pageSize: Int, params: LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            Logd(TAG) { "MyMediaSessionCallback onGetChildren called" }
            val mediaItems = if (parentId == ROOT_ID) MediaRepository.categories.map { category -> MediaItem.Builder().setMediaId(category.id).setMediaMetadata(MediaMetadata.Builder().setTitle(category.title).setIsBrowsable(true).setIsPlayable(false).setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED).build()).build() }
            else MediaRepository.tracksInCategory(parentId)
            return Futures.immediateFuture(LibraryResult.ofItemList(mediaItems, params))
        }
        override fun onAddMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>): ListenableFuture<List<MediaItem>> {
            val item = mediaItems.firstOrNull() ?: return Futures.immediateFuture(mutableListOf())
            val id = item.mediaId.toLongOrNull() ?: return Futures.immediateFuture(mutableListOf())
            val episode = episodeById(id) ?: return Futures.immediateFuture(mutableListOf())
            Logd(TAG) { "MyMediaSessionCallback onAddMediaItems: episode: ${episode.title}" }
            var updatedItems = mediaItems.toList()
            var playerId: Int? = null
            val sameMedia = isCurMedia(episode)
            if (sameMedia) playerId = (0..1).firstOrNull { i -> episode.id == theatres.getOrNull(i)?.mPlayerFlow?.value?.curMediaFlow?.value?.id }
            if (playerId == null) playerId = 0
            val player = theatres[playerId].mPlayerFlow.value as? Media3Player ?: return Futures.immediateFuture(updatedItems)
//            player?.mediaItem = placeholderItems[0]
            if (!sameMedia || player.mediaItem == null) {
                Logd(TAG) { "MyMediaSessionCallback onAddMediaItems preparing mediaItem" }
                player.deferredMediaItem = CompletableDeferred()
                PlaybackStarter(episode).shouldStreamThisTime(null).setAudioOnly().start(playerId)
                return CallbackToFutureAdapter.getFuture { completer ->
                    serviceIOScope.launch {
                        try {
                            val resolvedItem = player.deferredMediaItem!!.await()
                            updatedItems = mediaItems.mapIndexed { index, item -> if (index == 0) resolvedItem else item }
                            completer.set(updatedItems)
                        } catch (e: Exception) {
                            completer.setException(e)
                        }
                    }
                    "auto_add_media_items_deferred"
                }
            }
            return Futures.immediateFuture(updatedItems)
        }
        override fun onSubscribe(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String, params: LibraryParams?): ListenableFuture<LibraryResult<Void>> {
            return Futures.immediateFuture(LibraryResult.ofVoid())
        }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    override fun onCreate() {
        super.onCreate()
        AppConfig.initialize()
        AppGatewayRegistry.ensureSourceClients()
        startLiveMonitor()
        logProcess(TAG, "onCreate")

        Logd(TAG) { "onCreate Service created." }
        timeIt("$TAG onCreate Service")
        Media3Player.createDataSourceEngine()

        carConnection = CarConnection(this)
        carConnection.type.observeForever(carConnectionObserver)

        isRunning = true
        playbackService = this

        registerReceiver(headsetDisconnected, IntentFilter(Intent.ACTION_HEADSET_PLUG))
        registerReceiver(bluetoothStateUpdated, IntentFilter(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED))
        registerReceiver(audioBecomingNoisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
//        audioManager.registerAudioDeviceCallback(audioDeviceCallback, Handler(Looper.getMainLooper()))
        procFlowEvents()
        SleepManager.sleepManager = SleepManager()

        if (mediaLibrarySession == null) createMediaSessionAndPlayers()
        timeIt("$TAG onCreate Service end")
    }

    private fun createMediaSessionAndPlayers() {
        Logd(TAG) { "recreateMediaSession" }
        setMediaNotificationProvider(CustomMediaNotificationProvider())

        recreateMediaPlayers()
        startTheatres()

        val intent = packageManager.getLaunchIntentForPackage(packageName)
        val pendingIntent = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        mediaLibrarySession = MediaLibrarySession.Builder(applicationContext, theatres[0].mPlayerFlow.value!!.castPlayer!!, MediaLibrarySessionCK())
            .setId(packageName)
            .setSessionActivity(pendingIntent)
            .setCustomLayout(notificationCustomButtons)
            .build()
        appPrefsFlow?.map { it.showSkip }?.distinctUntilChanged()?.onEach { showSkip -> mediaLibrarySession?.setMediaButtonPreferences(buildMediaButtonPreferences(showSkip)) }?.launchIn(serviceScope)
    }

    fun shutdownPlayer(id: Int) {
        try {
            theatres[id].mPlayerFlow.value?.let {
                val wasPlaying = it.isPlaying
                if (wasPlaying) it.pause(reprepare = false)
                it.shutdown()
            }
        } catch (e: Exception) {
            Loge(TAG, e, "Error shutting down player $id")
        }
    }

    private fun recreateMediaPlayers() {
        for (id in 0..<activeTheatresCount.value) {
            Logd(TAG) { "recreateMediaPlayer creating player $id of ${activeTheatresCount.value}" }
            shutdownPlayer(id)
            theatres[id].mPlayerFlow.update { Media3Player(id, if (activeTheatresCount.value > 1) if (id == 0) -1 else 1 else 0) }
        }
    }

//    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
//        val player = theatres[0].mPlayerFlow.value
//        when (intent?.action) {
//            "PLAY" -> player?.play()
//            "PAUSE" -> player?.pause(false)
//            "TOGGLE" -> if (player?.isPlaying == true) player.pause(false) else player?.play()
//        }
//
////        androidx.media3.session.MediaButtonReceiver.handleIntent(mediaSession, intent)
//        return super.onStartCommand(intent, flags, startId)
//    }

    fun switchPlayersMode() {
        recreateMediaPlayers()
        startTheatres()
        mediaLibrarySession?.player = theatres[0].mPlayerFlow.value!!.castPlayer!!
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        Logd(TAG) { "onTaskRemoved" }
        val player = mediaLibrarySession?.player ?: return
        // Stop the service if not playing, continue playing in the background otherwise.
        if (!player.playWhenReady || player.mediaItemCount == 0 || player.playbackState == Player.STATE_ENDED) stopSelf()
    }

    override fun onDestroy() {
        Logd(TAG) { "Service is about to be destroyed" }
        theatres[0].mPlayerFlow.value?.onDestroy()
        mediaLibrarySession?.run {
            player.release()
            release()
            mediaLibrarySession = null
        }
        theatres[1].mPlayerFlow.value?.onDestroy()

        cancelFlowEvents()
        unregisterReceiver(headsetDisconnected)
//        unregisterReceiver(shutdownReceiver)
        unregisterReceiver(bluetoothStateUpdated)
//        audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
        unregisterReceiver(audioBecomingNoisy)
        SleepManager.sleepManager?.disable()

        cleanupTheatres()
        playbackService = null
        isRunning = false

        if (::carConnection.isInitialized) carConnection.type.removeObserver(carConnectionObserver)
        serviceScope.cancel()
        serviceIOScope.cancel()
        serviceMainScope.cancel()
        super.onDestroy()
    }

    fun isServiceReady(): Boolean = mediaLibrarySession?.player?.playbackState != Player.STATE_IDLE && mediaLibrarySession?.player?.playbackState != Player.STATE_ENDED

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        return mediaLibrarySession
    }

    private fun handleKeycode(keycode: Int, notificationButton: Boolean): Boolean {
        val player = theatres[0].mPlayerFlow.value ?: return false
        Logt(TAG, "Handling keycode: $keycode")
        // TODO: check out this
        fun startPlayingFromPreferences() {
            if (mediaLibrarySession == null) createMediaSessionAndPlayers()
            try {
                startTheatres()
                player.startPlaying()
            } catch (e: Throwable) {
                LogsFor(TAG, player.curMediaFlow.value?.id, e, "EpisodeMedia was not loaded from preferences.")
            }
        }
        when (keycode) {
            KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                when {
                    player.isPlaying -> player.pause(false)
                    player.isPaused || player.isPrepared -> player.play()
                    player.isInitialized -> {
                        player.isStartWhenPrepared = true
                        player.prepareInitialized()
                    }
                    player.curMediaFlow.value == null -> startPlayingFromPreferences()
                    else -> return false
                }
                SleepManager.sleepManager?.restart()
                return true
            }
            KeyEvent.KEYCODE_MEDIA_PLAY -> {
                when {
                    player.isPlaying || player.isPrepared -> player.play()
                    player.isInitialized -> {
                        player.isStartWhenPrepared = true
                        player.prepareInitialized()
                    }
                    player.curMediaFlow.value == null -> startPlayingFromPreferences()
                    else -> return false
                }
                SleepManager.sleepManager?.restart()
                return true
            }
            KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                if (player.isPlaying) {
                    player.pause(false)
                    return true
                }
            }
            KeyEvent.KEYCODE_MEDIA_NEXT -> {
                when {
                    // Handle remapped button as notification button which is not remapped again.
                    !notificationButton -> return handleKeycode(appPrefsFlow!!.value.hardwareForwardButton.toInt(), true)
                    player.isPlaying || player.isPaused -> {
                        player.skip()
                        return true
                    }
                }
            }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                if (player.isPlaying || player.isPaused) {
                    player.seekDelta(fastForwardSecs * 1000)
                    return true
                }
            }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                when {
                    // Handle remapped button as notification button which is not remapped again.
                    !notificationButton -> return handleKeycode(appPrefsFlow!!.value.hardwarePreviousButton.toInt(), true)
                    player.isPlaying || player.isPaused -> {
                        player.seekTo(0)
                        return true
                    }
                }
            }
            KeyEvent.KEYCODE_MEDIA_REWIND -> {
                if (player.isPlaying || player.isPaused) {
                    player.seekDelta(-rewindSecs * 1000)
                    return true
                }
            }
            KeyEvent.KEYCODE_MEDIA_STOP -> {
                if (player.isPlaying) player.pause(reprepare = true)
                return true
            }
            else -> {
                Logd(TAG) { "Unhandled key code: $keycode" }
                // only notify the user about an unknown key event if it is actually doing something
                if (player.curMediaFlow.value != null && player.isPlaying) Loge(TAG, resources.getString(R.string.unknown_media_key, keycode))
            }
        }
        return false
    }

    private var eventSink: Job?     = null
    private fun cancelFlowEvents() {
        eventSink?.cancel()
        eventSink = null
    }
    private fun procFlowEvents() {
        if (eventSink == null) eventSink = serviceMainScope.launch {
            EventFlow.events.collectLatest { event ->
                Logd(TAG) { "Received event: ${event.TAG}" }
                when (event) {
                    is FlowEvent.QueueEvent -> onQueueEvent(event)
//                    is FlowEvent.BufferUpdateEvent -> for (i in 0..1) theatres[i].mPlayerFlow.value?.onBufferUpdate(event)
                    is FlowEvent.SleepTimerUpdatedEvent -> for (i in 0..1) theatres[i].mPlayerFlow.value?.onSleepTimerUpdate(event)
                    is FlowEvent.EpisodeMediaEvent -> for (i in 0..1) theatres[i].mPlayerFlow.value?.onEpisodeMediaEvent(event)   // TODO
                    else -> {}
                }
            }
        }
    }

    private fun onQueueEvent(event: FlowEvent.QueueEvent) {
        if (event.action == FlowEvent.QueueEvent.Action.REMOVED) {
            mediaLibrarySession?.notifyChildrenChanged("ActQueue", actQueueFlow.value.size(), null)
            for (e in event.episodes) {
                for (i in 0..1) {
                    if (e.id == theatres[i].mPlayerFlow.value?.curMediaFlow?.value?.id) {
                        val player = theatres[i].mPlayerFlow.value
                        Logd(TAG) { "onQueueEvent: queue event removed ${e.title}" }
                        player?.endPlayback(hasEnded = false, wasSkipped = true, shouldContinue = player.isPlaying)
                        break
                    }
                }
            }
        } else if (event.action == FlowEvent.QueueEvent.Action.CLEARED) {
            mediaLibrarySession?.notifyChildrenChanged("ActQueue", 0, null)
            for (i in 0..1) {
                val player = theatres[i].mPlayerFlow.value
                player?.endPlayback(hasEnded = false, wasSkipped = true, shouldContinue = player.isPlaying)
            }
        }
    }

    @RequiresPermission(Manifest.permission.VIBRATE)
    private fun unpauseIfPauseOnDisconnect(bluetooth: Boolean) {
        if (theatres[0].mPlayerFlow.value != null) {
//            val audioManager = PodciniApp.getAppContext().getSystemService(AUDIO_SERVICE) as AudioManager
            if (audioManager.mode != AudioManager.MODE_NORMAL || audioManager.isMusicActive) {
                Logd(TAG) { "unpauseIfPauseOnDisconnect() audio is in use" }
                return
            }
        }
        if (transientPause) {
            transientPause = false
            when {
                !bluetooth && appPrefsFlow!!.value.unpauseOnHeadsetReconnect -> theatres[0].mPlayerFlow.value?.play()
                bluetooth && appPrefsFlow!!.value.unpauseOnBluetoothReconnect -> {
                    val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val manager = getSystemService(VIBRATOR_MANAGER_SERVICE) as VibratorManager
                        manager.defaultVibrator
                    } else {
                        @Suppress("DEPRECATION")
                        getSystemService(VIBRATOR_SERVICE) as Vibrator
                    }
                    vibrator.vibrate(VibrationEffect.createOneShot(500, VibrationEffect.DEFAULT_AMPLITUDE))
                    theatres[0].mPlayerFlow.value?.play()
                }
            }
        }
    }

    enum class NotificationCustomButton(val customAction: String, val commandButton: CommandButton) {
        REWIND(customAction = CUSTOM_COMMAND_REWIND_ACTION_ID,
            commandButton = CommandButton.Builder(CommandButton.ICON_SKIP_BACK)
                .setDisplayName("Rewind")
                .setSessionCommand(SessionCommand(CUSTOM_COMMAND_REWIND_ACTION_ID, Bundle.EMPTY))
                .setCustomIconResId(R.drawable.ic_notification_fast_rewind)
                .setSlots(CommandButton.SLOT_BACK)
                .build(),
        ),
        FORWARD(customAction = CUSTOM_COMMAND_FORWARD_ACTION_ID,
            commandButton = CommandButton.Builder(CommandButton.ICON_SKIP_FORWARD)
                .setDisplayName("Forward")
                .setSessionCommand(SessionCommand(CUSTOM_COMMAND_FORWARD_ACTION_ID, Bundle.EMPTY))
                .setCustomIconResId(R.drawable.ic_notification_fast_forward)
                .setSlots(CommandButton.SLOT_FORWARD)
                .build(),
        ),
        RESTART(customAction = CUSTOM_COMMAND_RESTART_ACTION_ID,
            commandButton = CommandButton.Builder(CommandButton.ICON_PREVIOUS)
                .setDisplayName("Restart")
                .setSessionCommand(SessionCommand(CUSTOM_COMMAND_RESTART_ACTION_ID, Bundle.EMPTY))
                .setCustomIconResId(R.drawable.baseline_skip_previous_24)
                .setSlots(CommandButton.SLOT_OVERFLOW)
                .build(),
        ),
        SKIP(customAction = CUSTOM_COMMAND_SKIP_ACTION_ID,
            commandButton = CommandButton.Builder(CommandButton.ICON_NEXT)
                .setDisplayName("Skip")
                .setSessionCommand(SessionCommand(CUSTOM_COMMAND_SKIP_ACTION_ID, Bundle.EMPTY))
                .setCustomIconResId(R.drawable.ic_notification_skip)
                .setSlots(CommandButton.SLOT_OVERFLOW)
                .build(),
        ),
    }

    private fun buildMediaButtonPreferences(showSkip: Boolean): ImmutableList<CommandButton> =
        ImmutableList.builder<CommandButton>().apply {
            add(NotificationCustomButton.REWIND.commandButton)
            add(NotificationCustomButton.FORWARD.commandButton)
            add(NotificationCustomButton.RESTART.commandButton)
            if (showSkip) add(NotificationCustomButton.SKIP.commandButton)
        }.build()

    class CustomMediaNotificationProvider : DefaultMediaNotificationProvider(PodciniApp.getAppContext()) {
        override fun getNotificationContentTitle(metadata: MediaMetadata): CharSequence =
            metadata.title ?: "No title"

        override fun getNotificationContentText(metadata: MediaMetadata): CharSequence =
            metadata.subtitle ?: "No text"
    }

    companion object {
        private const val TAG = "PlaybackService"

        private val serviceMainScope = CoroutineScope(Dispatchers.Main)
        private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val serviceIOScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        var isAutoController: Boolean = false

        private const val ROOT_ID = "root_id"

        private const val CUSTOM_COMMAND_SKIP_ACTION_ID = "ac.mdiq.podcini.SKIP"
        private const val CUSTOM_COMMAND_REWIND_ACTION_ID = "ac.mdiq.podcini.REWIND"
        private const val CUSTOM_COMMAND_FORWARD_ACTION_ID = "ac.mdiq.podcini.FORWARD"
        private const val CUSTOM_COMMAND_RESTART_ACTION_ID = "ac.mdiq.podcini.RESTART"

//        const val ACTION_SHUTDOWN_PLAYBACK_SERVICE: String = "action.ac.mdiq.podcini.service.actionShutdownPlaybackService"

        var playbackService: PlaybackService? = null
        var mediaBrowser: MediaBrowser? = null

        var isRunning = false

        var isCasting: Boolean = false
            set(value) {
                field = value
                if (value) {
                    val player = theatres[0].mPlayerFlow.value ?: return
                    val media = player.curMediaFlow.value ?: return
                    val isPlaying = player.isPlaying
                    val isVideo = player.playingVideoFlow.value
                    if (isVideo) {
                        forcePlaybackReset = true
                        if (isPlaying) PlaybackStarter(media).shouldStreamThisTime(null).start()
                    }
                }
            }
    }
}