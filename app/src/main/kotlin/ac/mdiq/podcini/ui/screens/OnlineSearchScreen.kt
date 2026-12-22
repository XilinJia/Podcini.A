package ac.mdiq.podcini.ui.screens

import ac.mdiq.podcini.PodciniApp.Companion.appIOScope
import ac.mdiq.podcini.R
import ac.mdiq.podcini.config.OpmlBackupAgent.Companion.performRestore
import ac.mdiq.podcini.config.settings.OpmlTransporter.OpmlElement
import ac.mdiq.podcini.playback.actQueueFlow
import ac.mdiq.podcini.shared.EpisodeIPC
import ac.mdiq.podcini.shared.FeedSearchResult
import ac.mdiq.podcini.shared.MediaSearcher
import ac.mdiq.podcini.shared.getEntityId
import ac.mdiq.podcini.shared.prepareUrl
import ac.mdiq.podcini.sourcing.feedTypeOf
import ac.mdiq.podcini.sourcing.mediaSearchersAll
import ac.mdiq.podcini.sourcing.searcher.FeedSearchers
import ac.mdiq.podcini.sourcing.searcher.PodcastSearcherRegistry.searcherInfos
import ac.mdiq.podcini.sourcing.sourceClients
import ac.mdiq.podcini.storage.database.appAttribsFlow
import ac.mdiq.podcini.storage.database.appPrefsFlow
import ac.mdiq.podcini.storage.database.feedCountFlow
import ac.mdiq.podcini.storage.database.feedsMap
import ac.mdiq.podcini.storage.database.realm
import ac.mdiq.podcini.storage.database.upsert
import ac.mdiq.podcini.storage.model.Episode
import ac.mdiq.podcini.storage.model.SearchHistorySize
import ac.mdiq.podcini.storage.model.SubscriptionLog.Companion.feedLogsMap
import ac.mdiq.podcini.storage.model.tmpQueue
import ac.mdiq.podcini.storage.model.toEpisode
import ac.mdiq.podcini.storage.specs.EpisodeSortOrder
import ac.mdiq.podcini.storage.specs.EpisodeSortOrder.Companion.reorderWith
import ac.mdiq.podcini.ui.actions.ButtonTypes
import ac.mdiq.podcini.ui.compose.AmendSyntheticFeed
import ac.mdiq.podcini.ui.compose.CommonPopupCard
import ac.mdiq.podcini.ui.compose.ConfirmDialog
import ac.mdiq.podcini.ui.compose.EpisodeLazyColumn
import ac.mdiq.podcini.ui.compose.EpisodeScreen
import ac.mdiq.podcini.ui.compose.EpisodeSortDialog
import ac.mdiq.podcini.ui.compose.InforBar
import ac.mdiq.podcini.ui.compose.LayoutMode
import ac.mdiq.podcini.ui.compose.OnlineFeedItem
import ac.mdiq.podcini.ui.compose.OpmlImportSelectionDialog
import ac.mdiq.podcini.ui.compose.PlayRandom
import ac.mdiq.podcini.ui.compose.SearchBarRow
import ac.mdiq.podcini.ui.compose.borderColor
import ac.mdiq.podcini.ui.compose.buttonColor
import ac.mdiq.podcini.ui.compose.episodeForInfo
import ac.mdiq.podcini.ui.compose.textColor
import ac.mdiq.podcini.utils.Logd
import android.annotation.SuppressLint
import androidx.collection.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DividerDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds

private var searchText by mutableStateOf("")
private var feedSearchResults by mutableStateOf<List<FeedSearchResult>>(listOf())

private var feedSearcher by mutableStateOf(searcherInfos.find { it.tag == "Combined" }!!.searcher)

fun searchSearchString(query: String? = null) {
    searchText = query ?: ""
}

fun setFeedsSearcherAndText(searcherName: String = "", query: String? = null) {
    searchText = query ?: ""
    if (searcherName.isNotBlank()) {
        val searcher_ = searcherInfos.find { it.tag == searcherName }?.searcher
        if (searcher_ != null) feedSearcher = searcher_
    } else feedSearcher = searcherInfos.find { it.tag == "Combined" }!!.searcher
}

private val remoteMediaCache = LruCache<String, List<Episode>>(1)

enum class OnlineSearchTabs(val titleRes: Int) {
    Feeds(R.string.feeds),
    Media(R.string.media)
}

class NewSearchVM(modeName: String): ViewModel() {
    internal var readElements by mutableStateOf<List<OpmlElement>>(listOf())

    var showOpmlImportSelectionDialog by mutableStateOf(false)
    val showOPMLRestoreDialog = mutableStateOf(false)
    val numberOPMLFeedsToRestore = mutableIntStateOf(0)

    var episodeSortOrder by mutableStateOf(EpisodeSortOrder.DATE_DESC)

    val mediaSearchers = mutableStateListOf<MediaSearcher>()

    var mediaSearcherNames by mutableStateOf("")

    internal var remoteMedia by mutableStateOf<List<Episode>>(listOf())

    var selectedTab by mutableStateOf(OnlineSearchTabs.valueOf(modeName))

    var showProgress by mutableStateOf(false)
    var errorText by mutableStateOf("")
    var retryQerry by mutableStateOf("")

    var searchJob: Job? = null

    init {
        if (appPrefsFlow!!.value.OPMLRestored && feedCountFlow.value == 0) {
            numberOPMLFeedsToRestore.intValue = appPrefsFlow!!.value.OPMLFeedsToRestore
            showOPMLRestoreDialog.value = true
        }
        mediaSearchers.addAll(mediaSearchersAll)
        viewModelScope.launch { snapshotFlow { Pair(searchText, mediaSearchers.size) }.collectLatest {
            Logd(TAG) { "snapshotFlow { Pair(curSearchString, searchers.size)" }
            remoteMediaCache.remove(searchText)
            mediaSearcherNames = mediaSearchers.joinToString { it.name }
            remoteMedia = listOf()
        } }
        viewModelScope.launch { snapshotFlow { selectedTab }.collectLatest {
            if (selectedTab == OnlineSearchTabs.Media) {
                val fromCache = remoteMediaCache[searchText]
                if (!fromCache.isNullOrEmpty()) remoteMedia = fromCache
            }
        } }
        viewModelScope.launch { snapshotFlow { episodeSortOrder }.collectLatest {
            if (selectedTab == OnlineSearchTabs.Media && remoteMedia.isNotEmpty()) {
                val list = remoteMedia.toMutableList()
                list.reorderWith(episodeSortOrder)
                remoteMedia = list
            }
        } }
    }

    suspend fun searchMedia() {
        val remoteMediaLimit = 1000
        showProgress = true
        val results = mutableSetOf<Episode>()
        fun addItems(items: List<EpisodeIPC>, type: String?) {
            val list = items.toSet().map { it.toEpisode().apply { id = getEntityId(); feedType = type } }
            if (list.isNotEmpty()) results.addAll(list)
        }
        Logd(TAG) { "searchRemoteMedia searchers ${mediaSearchers.size}" }
        for (s in mediaSearchers) {
            val type = feedTypeOf(s)
            val items = s.searchQuick(searchText)
            Logd(TAG) { "searchQuick ${s.name} items: ${items.size}" }
            addItems(items, type)
        }
        remoteMedia = results.toList()
        var counter = results.size
        while (results.size < remoteMediaLimit) {
            for (s in mediaSearchers) {
                val type = feedTypeOf(s)
                val items = s.getMoreItems()
                Logd(TAG) { "searchRemoteMedia ${s.name} more items: ${items.size}" }
                addItems(items, type)
            }
            remoteMedia = results.toList()
            if (counter >= results.size) break
            counter = results.size
        }
        Logd(TAG) { "searchRemoteMedia found items: $counter" }
        results.forEach { it.id = 0L }
        val list = results.toSet().toMutableList()
        list.reorderWith(episodeSortOrder)
        remoteMedia = list.map { it.apply { id = getEntityId() } }
        remoteMediaCache.put(searchText, remoteMedia)
        showProgress = false
    }

    @SuppressLint("StringFormatMatches")
    fun searchFeeds(query: String) {
        if (query.isBlank()) return
        if (searchJob != null) {
            searchJob?.cancel()
            feedSearchResults = listOf()
        }
        errorText = ""
        retryQerry = ""
        showProgress = true
        searchJob = viewModelScope.launch(Dispatchers.IO) {
            fun feedId(r: FeedSearchResult): Long {
                for (f in feedsMap.values) if (f.downloadUrl == r.feedUrl) return f.id
                return 0L
            }
            try {
                val results = feedSearcher.search(query)
                for (r in results) r.feedId = feedId(r)
                feedSearchResults = results.sortedBy { it.title }
                withContext(Dispatchers.Main) { showProgress = false }
            } catch (e: Exception) {
                showProgress = false
                errorText = e.toString()
                retryQerry = query
            }
        }.apply { invokeOnCompletion { searchJob = null } }
    }

    override fun onCleared() {
        Logd(TAG) { "VM onCleared" }
        searchJob?.cancel()
        searchJob = null
    }
}

@Composable
fun NewSearchScreen(modeName: String = OnlineSearchTabs.Feeds.name) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val context by rememberUpdatedState(LocalContext.current)
    val scope = rememberCoroutineScope()
    val drawerController = LocalDrawerController.current
    val vm: NewSearchVM = viewModel(key = modeName, factory = viewModelFactory { initializer { NewSearchVM(modeName) } })

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            Logd(TAG) { "DisposableEffect Lifecycle.Event: $event" }
            when (event) {
                Lifecycle.Event.ON_CREATE -> {}
                Lifecycle.Event.ON_START -> {}
                Lifecycle.Event.ON_RESUME -> {}
                Lifecycle.Event.ON_STOP -> {}
                Lifecycle.Event.ON_DESTROY -> {}
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    ConfirmDialog(R.string.restore_subscriptions_label, stringResource(R.string.restore_subscriptions_summary, vm.numberOPMLFeedsToRestore.intValue), vm.showOPMLRestoreDialog) {
        vm.showProgress = true
        performRestore()
        vm.showProgress = false
    }

    if (vm.showOpmlImportSelectionDialog) OpmlImportSelectionDialog(vm.readElements) { vm.showOpmlImportSelectionDialog = false }

    var showFeedSearchers by remember { mutableStateOf(false) }
    if (showFeedSearchers) CommonPopupCard({ showFeedSearchers = false }) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.search_combined_label), color = buttonColor, modifier = Modifier.padding(start = 10.dp, top = 10.dp).clickable {
                setFeedsSearcherAndText()
                showFeedSearchers = false
            })
            for (client in sourceClients) {
                val searchName = remember { client.feedSearcher?.name }
                if (!searchName.isNullOrBlank()) Text(searchName, color = buttonColor, modifier = Modifier.padding(start = 10.dp, top = 10.dp).clickable {
                    setFeedsSearcherAndText(searchName)
                    showFeedSearchers = false
                })
            }
            Text(stringResource(R.string.search_itunes_label), color = buttonColor, modifier = Modifier.padding(start = 10.dp, top = 10.dp).clickable {
                setFeedsSearcherAndText(FeedSearchers.Apple.name)
                showFeedSearchers = false
            })
            Text(stringResource(R.string.deep_search_itunes), color = buttonColor, modifier = Modifier.padding(start = 10.dp, top = 10.dp).clickable {
                setFeedsSearcherAndText(FeedSearchers.AppleDeep.name)
                showFeedSearchers = false
            })
            Text(stringResource(R.string.search_podcastindex_label), color = buttonColor, modifier = Modifier.padding(start = 10.dp, top = 10.dp).clickable {
                setFeedsSearcherAndText(FeedSearchers.PodcastIndex.name)
                showFeedSearchers = false
            })
        }
    }

    var showSortDialog by remember { mutableStateOf(false) }
    if (showSortDialog) EpisodeSortDialog(initOrder = vm.episodeSortOrder, onDismiss = { showSortDialog = false }) { order -> vm.episodeSortOrder = order ?: EpisodeSortOrder.DATE_DESC }
    var showRemoteSearchers by remember { mutableStateOf(false) }
    if (showRemoteSearchers) CommonPopupCard(onDismiss = { showRemoteSearchers = false} ) {
        if (!vm.showProgress) Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
            val sNames = remember(vm.mediaSearchers.size) { vm.mediaSearchers.map { it.name } }
            for (searcher in mediaSearchersAll) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = searcher.name in sNames, onCheckedChange = { checked ->
                        scope.launch(Dispatchers.Default) {
                            while (vm.showProgress) delay(500.milliseconds)
                            if (checked) vm.mediaSearchers.add(searcher) else vm.mediaSearchers.remove(searcher)
                        }
                    })
                    Text(searcher.name)
                }
            }
        }
    }
    var showReserveAllDialog by remember { mutableStateOf(false) }
    if (showReserveAllDialog) CommonPopupCard(onDismiss = { showReserveAllDialog = false }) { AmendSyntheticFeed(name_ = "$searchText. By ${vm.mediaSearchers.joinToString { it.name }}", feedType = vm.remoteMedia[0].feedType, onDismiss = { showReserveAllDialog = false }) { feed->
        appIOScope.launch {
            realm.write {
                for (e in vm.remoteMedia) {
                    e.feedId = feed.id
                    copyToRealm(e)
                }
                val eps = query(Episode::class).query("feedId == ${feed.id}").find()
                val dur = eps.sumOf { it.duration }
                findLatest(feed)?.let {
                    it.episodesCount = eps.size
                    it.totleDuration = dur.toLong()
                    it.liveSearchString = searchText
                    it.liveSearchername = vm.mediaSearchers[0].name
                }
            }
        }
    } }

    @Composable
    fun TopBar() {
        var expanded by remember { mutableStateOf(false) }
        val appAttribs by appAttribsFlow!!.collectAsStateWithLifecycle()
        Column(modifier = Modifier.fillMaxWidth().statusBarsPadding()) {
            Row(modifier = Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(ImageVector.vectorResource(R.drawable.outline_cloud_download_24), contentDescription = "Back or drawer", modifier = Modifier.padding(horizontal = 7.dp).clickable { if (!navBack()) drawerController?.open()  })
                SearchBarRow(R.string.search_podcast_hint, modifier = Modifier.weight(1f), defaultText = searchText, history = appAttribs.onlineSearchHistory) { str ->
                    if (str.isBlank()) return@SearchBarRow
                    searchText = str
                    appIOScope.launch {
                        upsert(appAttribs) {
                            if (str in it.onlineSearchHistory) it.onlineSearchHistory.remove(str)
                            it.onlineSearchHistory.add(0, str)
                            if (it.onlineSearchHistory.size > SearchHistorySize + 4) it.onlineSearchHistory.apply { subList(SearchHistorySize, size).clear() }
                        }
                    }
                    if (vm.selectedTab == OnlineSearchTabs.Media) scope.launch(Dispatchers.IO) { vm.searchMedia() }
                    else if (str.matches("http[s]?://.*".toRegex())) navTo(OnlineFeed(url = str))
                    else vm.searchFeeds(str)
                }
                if (vm.selectedTab == OnlineSearchTabs.Media) Icon(imageVector = ImageVector.vectorResource(R.drawable.arrows_sort), contentDescription = "butSort", modifier = Modifier.padding(start = 7.dp).clickable { showSortDialog = true })
                Box(modifier = Modifier.wrapContentSize(Alignment.TopEnd)) {
                    IconButton(onClick = { expanded = true }) { Icon(Icons.Default.MoreVert, contentDescription = "Menu") }
                    DropdownMenu(expanded = expanded, border = BorderStroke(1.dp, borderColor), onDismissRequest = { expanded = false }) {
                        if (vm.selectedTab == OnlineSearchTabs.Feeds) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.feed_searchers)) }, onClick = { showFeedSearchers = true; expanded = false })
                            DropdownMenuItem(text = { Text(stringResource(R.string.top_podcasts)) }, onClick = { navTo(TopChart); expanded = false })
                        }
                        if (vm.selectedTab == OnlineSearchTabs.Media) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.media_searchers)) }, onClick = { showRemoteSearchers = true; expanded = false })
                            if (vm.mediaSearchers.size == 1 &&!vm.showProgress && vm.remoteMedia.isNotEmpty()) DropdownMenuItem(text = { Text(stringResource(R.string.reserve_all)) }, onClick = { showReserveAllDialog = true; expanded = false })
                        }
                        DropdownMenuItem(text = { Text(stringResource(R.string.search_local)) }, onClick = {
                            setSearchTerms(searchText)
                            navTo(Search)
                            expanded = false
                        })
                    }
                }
            }
            HorizontalDivider(modifier = Modifier.fillMaxWidth(), thickness = DividerDefaults.Thickness, color = MaterialTheme.colorScheme.outlineVariant)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(topBar = { TopBar() }) { innerPadding ->
            Column(modifier = Modifier.padding(innerPadding).fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                Text(stringResource(R.string.search_powered_by, if (vm.selectedTab == OnlineSearchTabs.Feeds) feedSearcher.name?:"" else vm.mediaSearcherNames), color = Color.Black, style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.End).background(Color.LightGray))
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    OnlineSearchTabs.entries.forEach { tab ->
                        val count = when (tab) {
                            OnlineSearchTabs.Feeds -> feedSearchResults.size
                            OnlineSearchTabs.Media -> vm.remoteMedia.size
                        }
                        Tab(modifier = Modifier.wrapContentWidth().padding(horizontal = 2.dp, vertical = 4.dp).background(shape = RoundedCornerShape(8.dp), color = if (vm.selectedTab == tab) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else { Color.Transparent }),
                            text = { Text(text = stringResource(tab.titleRes) + "($count)", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = if (vm.selectedTab == tab) MaterialTheme.colorScheme.primary else { MaterialTheme.colorScheme.onSurface }) },
                            selected = vm.selectedTab == tab, onClick = { vm.selectedTab = tab })
                    }
                }
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (vm.showProgress) CircularProgressIndicator(strokeWidth = 10.dp, modifier = Modifier.size(50.dp))
                    when (vm.selectedTab) {
                        OnlineSearchTabs.Feeds -> {
                            if (feedSearchResults.isNotEmpty()) LazyColumn(state = rememberLazyListState(), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize().padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 10.dp)) {
                                items(feedSearchResults) { result ->
                                    val urlPrepared = remember(result.feedUrl) { prepareUrl(result.feedUrl!!) }
                                    val sLog = remember(urlPrepared, result.title, feedLogsMap) { feedLogsMap?.get(urlPrepared) ?: feedLogsMap?.get(result.title) }
                                    OnlineFeedItem(result, sLog)
                                }
                            } else Text(stringResource(R.string.no_results_for_query, searchText), color = textColor, modifier = Modifier)
                            if (vm.errorText.isNotEmpty()) Text(vm.errorText, color = textColor, modifier = Modifier)
                            if (vm.retryQerry.isNotEmpty()) Button(modifier = Modifier.padding(16.dp), onClick = { vm.searchFeeds(vm.retryQerry) }) { Text(stringResource(id = R.string.retry)) }
                        }
                        OnlineSearchTabs.Media -> {
                            InforBar(null) {
                                Spacer(modifier = Modifier.weight(0.1f))
                                Text(vm.remoteMedia.size.toString(), style = MaterialTheme.typography.bodyMedium)
                                Spacer(modifier = Modifier.weight(0.1f))
                                PlayRandom(vm.remoteMedia)
                            }
                            EpisodeLazyColumn(vm.remoteMedia, isExternal = true, layoutMode = LayoutMode.WideImage.code, swipeActions = null, preferSingleAction = true, actionButtonCB = { e, type -> if (type in listOf(ButtonTypes.STREAM_ONE, ButtonTypes.STREAM_REPEAT)) actQueueFlow.update { tmpQueue() } })
                        }
                    }
                }
            }
        }
        if (episodeForInfo != null) EpisodeScreen(episodeForInfo!!, isExternal = true, allowOpenFeed = true)
    }
}

private const val TAG = "FindFeeds"
