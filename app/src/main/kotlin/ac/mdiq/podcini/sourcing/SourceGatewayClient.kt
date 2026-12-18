package ac.mdiq.podcini.sourcing

import ac.mdiq.podcini.PodciniApp
import ac.mdiq.podcini.PodciniApp.Companion.appIOScope
import ac.mdiq.podcini.R
import ac.mdiq.podcini.shared.EpisodeIPC
import ac.mdiq.podcini.shared.FeedSearchResult
import ac.mdiq.podcini.shared.FeedSearcher
import ac.mdiq.podcini.shared.MediaSearcher
import ac.mdiq.podcini.shared.PROVIDER_API_VERSION
import ac.mdiq.podcini.shared.ProviderAttrs
import ac.mdiq.podcini.shared.nowInMillis
import ac.mdiq.podcini.sources.IFeedSearchProvider
import ac.mdiq.podcini.sources.IMediaSearchProvider
import ac.mdiq.podcini.sources.IPodciniGateway
import ac.mdiq.podcini.sources.Provider
import ac.mdiq.podcini.sourcing.searcher.AppleMediaSearcher
import ac.mdiq.podcini.sourcing.searcher.PodcastSearcherRegistry
import ac.mdiq.podcini.storage.database.appPrefsFlow
import ac.mdiq.podcini.storage.database.upsert
import ac.mdiq.podcini.storage.model.Episode
import ac.mdiq.podcini.storage.model.Feed
import ac.mdiq.podcini.storage.specs.FeedType
import ac.mdiq.podcini.utils.Logd
import ac.mdiq.podcini.utils.Loge
import ac.mdiq.podcini.utils.Logt
import ac.mdiq.podcini.utils.formatDateTimeFlex
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import android.os.DeadObjectException
import android.os.IBinder
import android.os.RemoteException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds

private const val TAG = "GatewayClient"

const val EPISODE_BATCH_SIZE = 100

private val sourceClientScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

val sourceClients = mutableListOf<SourceGatewayClient>()

val typeClientMap = mutableMapOf<String, SourceGatewayClient>()

val mediaSearchersAll = mutableListOf<MediaSearcher>()

fun clientByFeed(feed: Feed): SourceGatewayClient? {
    if (feed.type.isNullOrBlank()) return null
    return typeClientMap[feed.type!!]
}

fun clientByEpisode(episode: Episode): SourceGatewayClient? {
    if (!episode.feedType.isNullOrBlank()) return typeClientMap[episode.feedType!!]
    if (!episode.feed?.type.isNullOrBlank()) return typeClientMap[episode.feed!!.type!!]
    if (episode.downloadUrl.isNullOrBlank()) return null
    return sourceClients.firstOrNull { it.withProviderBlocking { p-> p.canHandleUrl(episode.downloadUrl) == 1 } == true }
}

fun clientBySearcher(name: String?): SourceGatewayClient? {
    if (name.isNullOrBlank()) return null
    return sourceClients.firstOrNull { it.feedSearcher?.name == name }
}

fun isExtFeed(feed: Feed?): Boolean {
    return !feed?.type.isNullOrBlank() && typeClientMap[feed.type!!] != null
}

fun clientsHaveMultiQ(): Boolean {
    for (client in sourceClients) if (client.attributes?.hasMultiQualities == true) return true
    return false
}

fun clientsHaveSeprateAVs(): Boolean {
    for (client in sourceClients) if (client.attributes?.hasSeparateAVs == true) return true
    return false
}

fun clientsHaveViewCounts(): Boolean {
    for (client in sourceClients) if (client.attributes?.hasViewCount == true) return true
    return false
}

fun clientsHaveLikeCounts(): Boolean {
    for (client in sourceClients) if (client.attributes?.hasLikeCount == true) return true
    return false
}

fun feedTypeOf(s: MediaSearcher): String? {
    return if (s.name in listOf("Apple")) FeedType.RSS.name else clientBySearcher(s.name)?.attributes?.feedType
}

object AppGatewayRegistry {
    sealed interface GatewayState {
        object Initializing : GatewayState
        data class Ready(val clients: List<SourceGatewayClient>) : GatewayState
        data class Failed(val error: Throwable? = null) : GatewayState
    }

    private val _state = MutableStateFlow<GatewayState>(GatewayState.Initializing)
    val state: StateFlow<GatewayState> = _state.asStateFlow()

    @Volatile
    private var readyDeferred = CompletableDeferred<List<SourceGatewayClient>>()
    private val mutex = Mutex()
    private var gatewayCount = 0
    private var isInitializing = false

    private suspend fun clearSources() {
        val clients = sourceClients.toList()
        clients.forEach { runCatching { it.disconnect() } }
        sourceClients.clear()
        typeClientMap.clear()
        mediaSearchersAll.clear()
        mediaSearchersAll.add(AppleMediaSearcher())
    }

    fun ensureSourceClients(loadExternalApp_: Boolean? = null) {
        val loadExternalApp = loadExternalApp_ ?: appPrefsFlow?.value?.loadExternalApp
        if (loadExternalApp != true) {
            sourceClientScope.launch { clearSources() }
            return
        }
        sourceClientScope.launch {
            val needsInitialization = mutex.withLock {
                if (isInitializing) false
                else {
                    val alive = sourceClients.all { it.gateway?.asBinder()?.isBinderAlive == true }
                    sourceClients.isEmpty() || !alive
                }
            }
            if (needsInitialization) initialize()
        }
    }

    internal suspend fun initialize() {
        val currentDeferred: CompletableDeferred<List<SourceGatewayClient>>
        mutex.withLock {
            if (isInitializing) {
                Logd(TAG) { "initialize skipped, already in progress" }
                return
            }
            isInitializing = true
            _state.value = GatewayState.Initializing
            if (readyDeferred.isCompleted) readyDeferred = CompletableDeferred()
            currentDeferred = readyDeferred
        }

        try {
            clearSources()
            val cs = bindSourceClients()
            if (cs.isNotEmpty()) {
                sourceClients.addAll(cs)
                mediaSearchersAll.addAll(sourceClients.mapNotNull { it.mediaSearcher })
            }
            if (sourceClients.size == gatewayCount) {
                _state.value = GatewayState.Ready(sourceClients)
                currentDeferred.complete(sourceClients)
            } else {
                _state.value = GatewayState.Failed()
                currentDeferred.complete(emptyList())
            }
        } catch (e: Exception) {
            _state.value = GatewayState.Failed(e)
            currentDeferred.complete(emptyList())
        } finally { mutex.withLock { isInitializing = false } }
    }

    private fun PackageManager.queryIntentServicesCompat(intent: Intent, flags: Int): List<ResolveInfo> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            queryIntentServices(intent, flags)
        }
    }

    val reconnectJobs = mutableMapOf<ComponentName, Job>()

    private suspend fun bindSourceClients(): List<SourceGatewayClient> {
        val context = PodciniApp.getAppContext()
        PodcastSearcherRegistry.searcherInfos.clear()
        val intent = Intent("ac.mdiq.podcini.action.PODCINI_GATEWAY")
        val resolveInfos = context.packageManager.queryIntentServicesCompat(intent, PackageManager.MATCH_ALL)
        gatewayCount = resolveInfos.size
        if (resolveInfos.isEmpty()) {
            Loge(TAG, "No external source provider is available. Setting '${context.getString(R.string.pref_use_external_apps)}' is turned off")
            upsert(appPrefsFlow!!.value) { p -> p.loadExternalApp = false }
            return listOf()
        }

        val clients = mutableListOf<SourceGatewayClient>()

        suspend fun bindSingleClient(explicitIntent: Intent): SourceGatewayClient? = suspendCancellableCoroutine { continuation ->
            fun removeClient(client_: SourceGatewayClient) {
                PodcastSearcherRegistry.searcherInfos.clear()
                sourceClients.remove(client_)
                typeClientMap.values.remove(client_)
                mediaSearchersAll.removeIf { client_.mediaSearcher != null && it == client_.mediaSearcher }
                clients.remove(client_)
                appIOScope.launch { client_.disconnect() }
            }
            fun reconnectClient(client: SourceGatewayClient, intent: Intent) {
                val component = intent.component ?: return
                synchronized(reconnectJobs) {
                    if (reconnectJobs[component]?.isActive == true) {
                        Logd(TAG) { "Reconnect already in progress for $component" }
                        return
                    }
                    reconnectJobs[component] = appIOScope.launch {
                        try {
                            mutex.withLock {
                                if (!sourceClients.remove(client)) {
                                    Logd(TAG) { "Client already removed: $component" }
                                    return@withLock
                                }
                                typeClientMap.values.remove(client)
                                PodcastSearcherRegistry.searcherInfos.clear()
                            }
                            runCatching { client.disconnect() }
                            var delayMs = 1_000L
                            repeat(5) { attempt ->
                                Logd(TAG) { "Trying to reconnect $component, attempt ${attempt + 1}" }
                                val newClient = bindSingleClient(intent)
                                if (newClient != null) {
                                    mutex.withLock { clients.add(newClient) }
                                    return@launch
                                }
                                delay(delayMs.milliseconds)
                                delayMs = (delayMs * 2).coerceAtMost(30_000L)
                            }
                            Logd(TAG) { "Unable to reconnect gateway $component" }
                        } finally { synchronized(reconnectJobs) { reconnectJobs.remove(component) } }
                    }
                }
            }
            val client = SourceGatewayClient()
            val connection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                    try {
                        val remote = IPodciniGateway.Stub.asInterface(service)
                        val attr = remote.attributes
                        Logd(TAG) { "onServiceConnected name: ${attr.name} type: ${attr.feedType} api: ${attr.apiVersion} $PROVIDER_API_VERSION" }
                        PodcastSearcherRegistry.searcherInfos.clear()
                        val recognized = attr.feedType in FeedType.entries.map { it.name }
                        val versionMatched = attr.apiVersion == PROVIDER_API_VERSION
                        if (recognized && versionMatched) {
                            client.attributes = attr
//                            if (attr.feedType == FeedType.SoundCloud.name) client.supportDownload = false
                            client.gateway = remote
                            client.connection = this
                            val aidlSearchProvider = client.gateway?.searchProvider
                            if (aidlSearchProvider != null) client.feedSearcher = GatewaySearcherAdapter(aidlSearchProvider)
                            val aidlMediaSearcher = client.gateway?.mediaSearcher
                            if (aidlMediaSearcher != null) client.mediaSearcher = GatewayMediaSearcherAdapter(aidlMediaSearcher)
                            typeClientMap[attr.feedType] = client
                            Logt(TAG, "${formatDateTimeFlex(nowInMillis())}: External service ${attr.name} connected")
                            if (continuation.isActive) continuation.resumeWith(Result.success(client))
                        } else {
                            if (recognized) Loge(TAG, "External service ${attr.name} is not a compatible version, rejected.")
                            else Loge(TAG, "External service ${attr.name} not qualified, rejected.")
                            clients.remove(client)
                            if (continuation.isActive) continuation.resumeWith(Result.success(null))
                            runCatching { context.unbindService(this) }
                        }
                    } catch (e: Exception) {
                        Loge(TAG, e, "External service bind error")
                        clients.remove(client)
                        typeClientMap.values.remove(client)
                        if (continuation.isActive) continuation.resumeWith(Result.success(null))
                    }
                }
                override fun onServiceDisconnected(name: ComponentName?) {
                    Logt(TAG, "${formatDateTimeFlex(nowInMillis())}: Service ${client.attributes?.name} disconnected")
                    reconnectClient(client, explicitIntent)
                }
                override fun onBindingDied(name: ComponentName?) {
                    Logt(TAG, "${client.attributes?.name} binding died, trying to rebind service")
                    if (continuation.isActive) continuation.resumeWith(Result.success(null))
                    runCatching { context.unbindService(this) }
                    reconnectClient(client, explicitIntent)
                }
                override fun onNullBinding(name: ComponentName?) {
                    Logt(TAG, "${formatDateTimeFlex(nowInMillis())}: Service ${client.attributes?.name} not bond: null binding, trying to rebind")
                    removeClient(client)
                    if (continuation.isActive) continuation.resumeWith(Result.success(null))
                }
            }

            Logd(TAG) { "bindSingleClient before bind" }
            val success = try {
                context.bindService(explicitIntent, connection, Context.BIND_AUTO_CREATE or Context.BIND_IMPORTANT)
            } catch (e: Exception) {
                Loge(TAG, e, "Failed to bind external service")
                false
            }
            Logd(TAG) { "bindSingleClient after bind" }

            if (!success && continuation.isActive) continuation.resumeWith(Result.success(null))
            continuation.invokeOnCancellation { runCatching { context.unbindService(connection) } }
        }

        for (resolveInfo in resolveInfos) {
            val serviceInfo = resolveInfo.serviceInfo
            Logd(TAG) { "getSourceClients exported=${serviceInfo.exported}" }
            Logd(TAG) { "getSourceClients permission=${serviceInfo.permission}" }
            Logd(TAG) { "getSourceClients Targeting Package: ${serviceInfo.packageName}" }
            Logd(TAG) { "getSourceClients Targeting Class: ${serviceInfo.name}" }
            val explicitIntent = Intent("ac.mdiq.podcini.action.PODCINI_GATEWAY").apply { component = ComponentName(serviceInfo.packageName, serviceInfo.name) }

            Logd(TAG) { "getSourceClients before bindSingleClient" }
            var client = bindSingleClient(explicitIntent)
            Logd(TAG) { "getSourceClients after bindSingleClient" }
            if (client == null) client = bindSingleClient(explicitIntent)
            if (client != null) clients.add(client)
        }
        return clients
    }

    suspend fun awaitReady(timeoutMs: Long = 10000): List<SourceGatewayClient> {
        val deferred = mutex.withLock { readyDeferred }
        return withTimeoutOrNull(timeoutMs.milliseconds) { deferred.await() } ?: emptyList()
    }

    fun getClientsOrNull(): List<SourceGatewayClient>? {
        return (state.value as? GatewayState.Ready)?.clients
    }

    private fun queryGatewayServices(context: Context): List<ResolveInfo> {
        val intent = Intent("ac.mdiq.podcini.action.PODCINI_GATEWAY")
        return context.packageManager.queryIntentServices(intent, 0)
    }
}

class SourceGatewayClient {
    private val mutex = Mutex()
    var attributes: ProviderAttrs? = null
    var feedSearcher: FeedSearcher? = null
    var mediaSearcher: MediaSearcher? = null

    var supportDownload: Boolean = true    // TODO: need to move somewhere else

    @Volatile
    var gateway: IPodciniGateway? = null
    @Volatile
    var connection: ServiceConnection? = null
    @Volatile
    private var bindDeferred: CompletableDeferred<IPodciniGateway>? = null

    suspend fun <T> withProvider(block: suspend (Provider) -> T): T? {
        val gateway = gateway ?: return null
        val provider = gateway.provider ?: throw IllegalStateException("SourceGatewayClient: Extension does not provide Provider support")
        return block(provider)
    }

    fun <T> withProviderBlocking(block: (Provider) -> T): T? {
        return runBlocking(Dispatchers.IO) {
            val gateway = gateway ?: return@runBlocking null
            val provider = gateway.provider ?: throw IllegalStateException("SourceGatewayClient: Extension does not provide Provider support")
            block(provider)
        }
    }

    suspend fun disconnect() {
        mutex.withLock {
            gateway?.let { try { Logt(TAG, "Disconnecting ${it.attributes?.name}") } catch (_: DeadObjectException) { Logt(TAG, "Disconnecting unknown dead gateway") } catch (_: RemoteException) { Logt(TAG, "Disconnecting unknown gateway") } }
            connection?.let { try { PodciniApp.getAppContext().unbindService(it) } catch (_: Exception) { } }
            connection = null
            attributes?.apply { typeClientMap.remove(feedType) }
            attributes = null
            gateway = null
            feedSearcher = null
            mediaSearcher = null
            bindDeferred = null
        }
    }
}

class GatewaySearcherAdapter(private val aidlProvider: IFeedSearchProvider) : FeedSearcher {
    override val name: String?
        get() = try { aidlProvider.name } catch (e: RemoteException) { null }

    override fun urlNeedsLookup(url: String): Boolean {
        return try { aidlProvider.urlNeedsLookup(url) } catch (e: RemoteException) { false }
    }
    override suspend fun search(query: String): List<FeedSearchResult> = withContext(Dispatchers.IO) {
        try { aidlProvider.search(query) ?: emptyList() } catch (e: RemoteException) { emptyList() }
    }
    override suspend fun lookupUrl(url: String): String = withContext(Dispatchers.IO) {
        try { aidlProvider.lookupUrl(url) ?: url } catch (e: RemoteException) { url }
    }
}

class GatewayMediaSearcherAdapter(private val aidlProvider: IMediaSearchProvider) : MediaSearcher {
    override val name: String
        get() = aidlProvider.name

    override suspend fun searchQuick(query: String): List<EpisodeIPC> = withContext(Dispatchers.IO) {
        try { aidlProvider.searchQuick(query) ?: emptyList() } catch (e: RemoteException) { emptyList() }
    }
    override suspend fun search(query: String, limit: Int): List<EpisodeIPC> = withContext(Dispatchers.IO) {
        try { aidlProvider.search(query, limit) ?: emptyList() } catch (e: RemoteException) { emptyList() }
    }
    override suspend fun getMoreItems(): List<EpisodeIPC> = withContext(Dispatchers.IO) {
        try { aidlProvider.getMoreItems() ?: emptyList() } catch (e: RemoteException) { emptyList() }
    }
}