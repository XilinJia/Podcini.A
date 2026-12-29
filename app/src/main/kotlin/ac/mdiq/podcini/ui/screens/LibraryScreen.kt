package ac.mdiq.podcini.ui.screens

import ac.mdiq.podcini.PodciniApp.Companion.appIOScope
import ac.mdiq.podcini.PodciniApp.Companion.getAppContext
import ac.mdiq.podcini.R
import ac.mdiq.podcini.activity.MainActivity
import ac.mdiq.podcini.config.settings.DocumentFileExportWorker
import ac.mdiq.podcini.config.settings.ExportTypes
import ac.mdiq.podcini.config.settings.ExportWorker
import ac.mdiq.podcini.config.settings.OpmlTransporter.OpmlWriter
import ac.mdiq.podcini.shared.getEntityId
import ac.mdiq.podcini.sourcing.CatalogReceiver
import ac.mdiq.podcini.sourcing.ContentType
import ac.mdiq.podcini.sourcing.EpisodesReceiver
import ac.mdiq.podcini.sourcing.FeedReceiver
import ac.mdiq.podcini.sourcing.Receiver
import ac.mdiq.podcini.sourcing.broadcastPresence
import ac.mdiq.podcini.sourcing.feed.FeedUpdateManager.checkAndScheduleUpdateTaskOnce
import ac.mdiq.podcini.sourcing.feed.FeedUpdateManager.runOnce
import ac.mdiq.podcini.sourcing.feed.FeedUpdateManager.runOrAsk
import ac.mdiq.podcini.sourcing.feed.loadLocalFolder
import ac.mdiq.podcini.sourcing.sendFeed
import ac.mdiq.podcini.storage.database.appAttribsFlow
import ac.mdiq.podcini.storage.database.deleteFeed
import ac.mdiq.podcini.storage.database.feedCountFlow
import ac.mdiq.podcini.storage.database.queuesFlow
import ac.mdiq.podcini.storage.database.queuesLive
import ac.mdiq.podcini.storage.database.realm
import ac.mdiq.podcini.storage.database.upsert
import ac.mdiq.podcini.storage.model.Episode
import ac.mdiq.podcini.storage.model.Feed
import ac.mdiq.podcini.storage.model.SubscriptionsPrefs
import ac.mdiq.podcini.storage.model.Volume
import ac.mdiq.podcini.storage.model.deleteVolumeTree
import ac.mdiq.podcini.storage.specs.EpisodeFilter
import ac.mdiq.podcini.storage.specs.EpisodeState
import ac.mdiq.podcini.storage.specs.FeedFilter
import ac.mdiq.podcini.storage.specs.Rating
import ac.mdiq.podcini.storage.utils.AddLocalFolder
import ac.mdiq.podcini.storage.utils.durationInHours
import ac.mdiq.podcini.storage.utils.durationStringFull
import ac.mdiq.podcini.storage.utils.durationStringShort
import ac.mdiq.podcini.storage.utils.findRootForUri
import ac.mdiq.podcini.storage.utils.persistedTrees
import ac.mdiq.podcini.storage.utils.toSafeUri
import ac.mdiq.podcini.ui.compose.AmendSyntheticFeed
import ac.mdiq.podcini.ui.compose.CommonPopupCard
import ac.mdiq.podcini.ui.compose.CommonToast
import ac.mdiq.podcini.ui.compose.CustomTextStyles
import ac.mdiq.podcini.ui.compose.PutToQueueDialog
import ac.mdiq.podcini.ui.compose.RemoveFeedDialog
import ac.mdiq.podcini.ui.compose.SelectLowerAllUpper
import ac.mdiq.podcini.ui.compose.SendToDevice
import ac.mdiq.podcini.ui.compose.Spinner
import ac.mdiq.podcini.ui.compose.TagSettingDialog
import ac.mdiq.podcini.ui.compose.TagType
import ac.mdiq.podcini.ui.compose.borderColor
import ac.mdiq.podcini.ui.compose.buttonColor
import ac.mdiq.podcini.ui.compose.complementaryColorOf
import ac.mdiq.podcini.ui.compose.confirm
import ac.mdiq.podcini.ui.compose.feedOperationText
import ac.mdiq.podcini.ui.compose.filterChipBorder
import ac.mdiq.podcini.ui.compose.textColor
import ac.mdiq.podcini.ui.compose.trackAsTextField
import ac.mdiq.podcini.utils.Logd
import ac.mdiq.podcini.utils.Loge
import ac.mdiq.podcini.utils.Logs
import ac.mdiq.podcini.utils.Logt
import ac.mdiq.podcini.utils.NetworkUtils.getLocalIpAddress
import ac.mdiq.podcini.utils.NetworkUtils.imageLoader
import ac.mdiq.podcini.utils.formatDateTimeFlex
import ac.mdiq.podcini.utils.formatWithGrouping
import ac.mdiq.podcini.utils.fullDateTimeString
import ac.mdiq.podcini.utils.timeIt
import android.annotation.SuppressLint
import android.app.Activity.RESULT_OK
import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.view.Gravity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import io.github.xilinjia.krdb.ext.toRealmSet
import io.github.xilinjia.krdb.query.Sort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.format
import kotlinx.datetime.format.char
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds

private const val TAG = "LibraryScreen"

var feedIdsToUse by mutableStateOf<List<Long>>(listOf())

class LibraryVM : ViewModel() {
    private val subPrefs_ = realm.query(SubscriptionsPrefs::class).query("id == 0").first().find() ?: SubscriptionsPrefs().apply { this.queueSelIds.add(0L) }
    val prefsFlow: StateFlow<SubscriptionsPrefs> = realm.query(SubscriptionsPrefs::class).query("id == 0").first().asFlow().map { it.obj ?: subPrefs_ }
        .distinctUntilChanged().stateIn(scope = viewModelScope, started = SharingStarted.Eagerly, initialValue = subPrefs_ )

    var showAllFeeds by mutableStateOf(feedIdsToUse.isNotEmpty())
    var isViewGarden by mutableStateOf(feedIdsToUse.isNotEmpty())   // TODO, check

    val subVolumesFlow = snapshotFlow { curVolume?.id }.combine(prefsFlow) { volumeId, prefs -> volumeId to prefs.showArchived }.distinctUntilChanged().flatMapLatest { [volumeId, showArchived] ->
        val qStrArchive = if (curVolume == null) ( if (showArchived) "" else "AND id >= -1" ) else ""
        Logd(TAG) { "getVolumesFlow qStrArchive: $qStrArchive" }
        val realmFlow = realm.query(Volume::class).query("parentId == ${curVolume?.id ?: -1L} $qStrArchive").sort("name").asFlow()
        realmFlow.map { it.list }
    }.distinctUntilChanged().stateIn(scope = viewModelScope, started = SharingStarted.WhileSubscribed(5_000), initialValue = emptyList())

    var curVolume by mutableStateOf<Volume?>(null)

    var queueNames by mutableStateOf<List<String>>(listOf())
    var queueIds by mutableStateOf<List<Long>>(listOf())

    var playStateQueries by mutableStateOf("")
    var ratingQueries by mutableStateOf("")
    var downloadedQuery by mutableStateOf("")
    var commentedQuery by mutableStateOf("")

    var languagesQS by mutableStateOf(" (langSet.@count > 0) ")
    var tagsQS by mutableStateOf(" (tags.@count == 0) ")
    var queuesQS by mutableStateOf("")

    data class FeedsFlowkeys(
        val id: Long?,
        val showAllFeeds: Boolean,
        val feedsFiltered: Int,
        val feedsSorted: Int,
        val showArchived: Boolean
    )

    val feedsFlow: StateFlow<List<Feed>> = snapshotFlow { feedIdsToUse.size to (curVolume?.id to showAllFeeds) }.combine(prefsFlow) { [feedCount, volumeInfo], prefs ->
        FeedsFlowkeys(id = volumeInfo.first, showAllFeeds = volumeInfo.second, feedsFiltered = prefs.feedsFiltered, feedsSorted = prefs.feedsSorted, showArchived = prefs.showArchived) }
        .distinctUntilChanged().flatMapLatest {
            Logd(TAG) { "feedsFlow $it" }
            val sortPair = Pair(prefsFlow.value.sortProperty.ifBlank { "eigenTitle" }, if (prefsFlow.value.sortDirCode == 0) Sort.ASCENDING else Sort.DESCENDING)
            if (feedIdsToUse.isEmpty()) {
                val sb = StringBuilder(FeedFilter(prefsFlow.value.feedsFilter).queryString())
                if (languagesQS.isNotEmpty()) sb.append(" AND $languagesQS")
                if (tagsQS.isNotEmpty()) sb.append(" AND $tagsQS")
                if (queuesQS.isNotEmpty()) sb.append(" AND $queuesQS")
                if (!prefsFlow.value.showArchived && curVolume?.id == -1L && !showAllFeeds) sb.append(" AND volumeId >= -1 ")
                val fetchQS = sb.toString()
                Logd(TAG) { "fetchQS: $fetchQS ${sortPair.first} ${sortPair.second.name}" }
                val realmFlow = if (showAllFeeds) realm.query(Feed::class).query(fetchQS).sort(sortPair).asFlow()
                else realm.query(Feed::class).query("volumeId == ${curVolume?.id ?: -1L}").query(fetchQS).sort(sortPair).asFlow()
                realmFlow.map {r-> r.list }
            } else realm.query(Feed::class).query("id IN $0", feedIdsToUse).sort(sortPair).asFlow().map  {r-> r.list}
        }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        Logd(TAG) { "vm init" }
        timeIt("$TAG start of vm init")

        viewModelScope.launch {
            snapshotFlow { feedIdsToUse }.distinctUntilChanged().collect {
                showAllFeeds = it.isNotEmpty()
                isViewGarden = it.isNotEmpty()
            }
        }
        viewModelScope.launch {
            appAttribsFlow!!.map { it.langSet }.distinctUntilChanged().collect { set->
                upsert(prefsFlow.value) {
                    it.langsSel = set
                    it.feedsFilteredInc()
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            queuesFlow.collect { changes ->
                Logd(TAG) { "queuesFlow.collect" }
                queueIds = changes.list.map { it.id }
                queueNames = changes.list.map { it.name }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            prefsFlow.map  { it.playStateCodeSet }.distinctUntilChanged().collect { set->
                val sb = StringBuilder()
                set.forEach {
                    if (sb.isNotEmpty()) sb.append(" OR ")
                    sb.append(" playState == $it ")
                }
                playStateQueries = sb.toString()
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            prefsFlow.map  { it.ratingCodeSet }.distinctUntilChanged().collect { set->
                val sb = StringBuilder()
                set.forEach {
                    if (sb.isNotEmpty()) sb.append(" OR ")
                    sb.append(" rating == $it ")
                }
                ratingQueries = sb.toString()
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            prefsFlow.map { it.downlaodedSortIndex }.distinctUntilChanged().collect { index->
                downloadedQuery = when (index) {
                    0 -> " fileUrl != nil "
                    1 -> " fileUrl == nil "
                    else -> ""
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            prefsFlow.map  { it.commentedSortIndex }.distinctUntilChanged().collect { index ->
                commentedQuery = when (index) {
                    0 -> " comment != '' "
                    1 -> " comment == '' "
                    else -> ""
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            queuesFlow.map { it.list.size to it }.distinctUntilChanged { old, new -> old.first == new.first }.collect { [_, results] ->
                upsert(prefsFlow.value) { it.queueSelIds = results.list.map { q -> q.id }.toRealmSet() }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            appAttribsFlow?.map { it.langSet }?.distinctUntilChanged()?.collect { langs->
                upsert(prefsFlow.value) { it.langsSel = langs }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            appAttribsFlow?.map { it.feedTagSet }?.distinctUntilChanged()?.collect { tags->
                upsert(prefsFlow.value) { it.tagsSel = tags }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            prefsFlow.map  { it.langsSel }.distinctUntilChanged().collect { langs ->
                var qrs  = ""
                when {
                    langs.isEmpty() -> qrs = " (langSet.@count > 0) "
                    langs.size == appAttribsFlow!!.value.langSet.size -> qrs = ""
                    else -> {
                        for (l in langs) qrs += if (qrs.isEmpty()) " ( ANY langSet == '$l' " else " OR ANY langSet == '$l' "
                        if (qrs.isNotEmpty()) qrs += " ) "
                    }
                }
                Logd(TAG) { "languagesQS: $qrs" }
                languagesQS = qrs
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            prefsFlow.map  { it.tagsSel }.distinctUntilChanged().collect { tags ->
                var qrs  = ""
                when {
                    tags.isEmpty() -> qrs = " (tags.@count == 0) "
                    tags.size == appAttribsFlow!!.value.feedTagSet.size -> qrs = ""
                    else -> {
                        for (t in tags) {
                            qrs += if (qrs.isEmpty()) " ( ANY tags == '$t' " else " OR ANY tags == '$t' "
                        }
                        if (qrs.isNotEmpty()) qrs += " ) "
                    }
                }
                Logd(TAG) { "tagsQS: $qrs" }
                tagsQS = qrs
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            prefsFlow.map  { it.queueSelIds }.distinctUntilChanged().collect { ids ->
                val qSelIds_ = ids.toMutableSet()
                if (qSelIds_.isEmpty()) qSelIds_.add(-2L)
                else {
                    if ((queueIds - qSelIds_).isEmpty()) qSelIds_.clear()
                    else qSelIds_.remove(-2L)
                }
                var qrs  = ""
                for (id in qSelIds_) qrs += if (qrs.isEmpty()) " ( queueId == '$id' " else " OR queueId == '$id' "
                if (qrs.isNotEmpty()) qrs += " ) "
                Logd(TAG) { "queuesQS: $qrs" }
                queuesQS = qrs
            }
        }

        timeIt("$TAG end of vm init")
    }

    override fun onCleared() {
        Logd(TAG) { "VM onCleared" }
        curVolume = null
        queueIds = listOf()
        queueNames = listOf()
        feedIdsToUse = listOf()
    }

    fun persistPropertySort(feeds: List<Feed>, subIndex: FeedPropertySortIndex? = null) {
        val subIndexOrdinal = subIndex?.code ?: prefsFlow.value.propertySortIndex
        Logd(TAG) { "preparePropertySort subIndexOrdinal: $subIndexOrdinal" }
        appIOScope.launch {
            realm.write {
                for (f_ in feeds) {
                    val f = findLatest(f_) ?: continue
                    Logd(TAG) { "preparePropertySort f: ${f.title}" }
                    f.sortInfo = when(subIndexOrdinal) {
                        FeedPropertySortIndex.Rating.code -> Rating.fromCode(f.rating).name
                        FeedPropertySortIndex.Score.code -> "${f.score}(${f.scoreCount})"
                        FeedPropertySortIndex.ScoreCount.code -> "${f.score}(${f.scoreCount})"
                        FeedPropertySortIndex.Updated.code -> formatDateTimeFlex(f.lastUpdateTime)
                        FeedPropertySortIndex.FullUpdate.code -> formatDateTimeFlex(f.lastFullUpdateTime)
                        FeedPropertySortIndex.Commented.code -> formatDateTimeFlex(f.commentTime)
                        FeedPropertySortIndex.Visited.code -> formatDateTimeFlex(f.lastVisited)
                        FeedPropertySortIndex.PlayedFrom.code -> formatDateTimeFlex(f.lastPlayed)
                        FeedPropertySortIndex.TotleDuration.code -> durationStringShort(f.totleDuration, true)
                        else -> formatDateTimeFlex(f.lastUpdateTime)
                    }
                }
            }
            upsert(prefsFlow.value) {
                it.sortIndex = FeedSortIndex.Feed.code
                it.propertySortIndex = subIndexOrdinal
                it.sortProperty =
                    when(subIndexOrdinal) {
                        FeedPropertySortIndex.Title.code -> "eigenTitle"
                        FeedPropertySortIndex.Author.code -> "author"
                        FeedPropertySortIndex.Rating.code -> "rating"
                        FeedPropertySortIndex.Score.code -> "score"
                        FeedPropertySortIndex.ScoreCount.code -> "scoreCount"
                        FeedPropertySortIndex.Updated.code -> "lastUpdateTime"
                        FeedPropertySortIndex.FullUpdate.code -> "lastFullUpdateTime"
                        FeedPropertySortIndex.Visited.code -> "commentTime"
                        FeedPropertySortIndex.PlayedFrom.code -> "lastPlayed"
                        FeedPropertySortIndex.Commented.code -> "lastVisited"
                        FeedPropertySortIndex.TotleDuration.code -> "totleDuration"
                        else -> "eigenTitle"
                    }
                it.feedsSortedInc()
            }
        }
    }
    fun persistDateSort(feeds: List<Feed>, subIndex: FeedDateSortIndex? = null) {
        val subIndexOrdinal = subIndex?.code ?: prefsFlow.value.dateSortIndex
        Logd(TAG) { "prepareDateSort" }
        suspend fun upsertForDateSort() {
            upsert(prefsFlow.value) {
                it.sortIndex = FeedSortIndex.Date.code
                it.dateSortIndex = subIndexOrdinal
                it.sortProperty = "sortValue"
                it.feedsSortedInc()
            }
        }
        appIOScope.launch {
            when (subIndexOrdinal) {
                FeedDateSortIndex.Publish.code -> {  // date publish
                    var queryString = "feedId == $0"
                    if (playStateQueries.isNotEmpty()) queryString += " AND ($playStateQueries)"
                    queryString += " SORT(pubDate DESC)"
                    Logd(TAG) { "prepareSort queryString: $queryString" }
                    realm.write {
                        for (f_ in feeds) {
                            val f = findLatest(f_) ?: continue
                            val d = query(Episode::class).query(queryString, f.id).first().find()?.pubDate ?: 0L
                            f.sortValue = d
                            f.sortInfo = formatDateTimeFlex(d)
                        }
                    }
                    upsertForDateSort()
                }
                FeedDateSortIndex.Downloaded.code -> {  // date downloaded
                    val queryString = "feedId == $0 SORT(downloadTime DESC)"
                    realm.write {
                        for (f_ in feeds) {
                            val f = findLatest(f_) ?: continue
                            val d = query(Episode::class).query(queryString, f.id).first().find()?.downloadTime ?: 0L
                            f.sortValue = d
                            f.sortInfo = "D: ${formatDateTimeFlex(d)}"
                        }
                    }
                    Logd(TAG) { "prepareSort queryString: $queryString" }
                    upsertForDateSort()
                }
                FeedDateSortIndex.Played.code -> {  // date last played
                    val queryString = "feedId == $0 SORT(lastPlayedTime DESC)"
                    realm.write {
                        for (f_ in feeds) {
                            val f = findLatest(f_) ?: continue
                            val d = query(Episode::class).query(queryString, f.id).first().find()?.lastPlayedTime ?: 0L
                            f.sortValue = d
                            f.sortInfo = "P: ${formatDateTimeFlex(d)}"
                        }
                    }
                    Logd(TAG) { "prepareSort queryString: $queryString" }
                    upsertForDateSort()
                }
                FeedDateSortIndex.Commented.code -> {  // date last commented
                    val queryString = "feedId == $0 SORT(commentTime DESC)"
                    realm.write {
                        for (f_ in feeds) {
                            val f = findLatest(f_) ?: continue
                            val d = query(Episode::class).query(queryString, f.id).first().find()?.commentTime ?: 0L
                            f.sortValue = d
                            f.sortInfo = "C: ${formatDateTimeFlex(d)}"
                        }
                    }
                    Logd(TAG) { "prepareSort queryString: $queryString" }
                    upsertForDateSort()
                }
                FeedDateSortIndex.Rated.code -> {  // date last rated
                    val queryString = "feedId == $0 SORT(ratingTime DESC)"
                    realm.write {
                        for (f_ in feeds) {
                            val f = findLatest(f_) ?: continue
                            val d = query(Episode::class).query(queryString, f.id).first().find()?.ratingTime ?: 0L
                            f.sortValue = d
                            f.sortInfo = "R: ${formatDateTimeFlex(d)}"
                        }
                    }
                    Logd(TAG) { "prepareSort queryString: $queryString" }
                    upsertForDateSort()
                }
                else -> Loge(TAG, "No such date sorting ${prefsFlow.value.dateSortIndex}")
            }
        }
    }

    fun persistTimeSort(feeds: List<Feed>, subIndex: FeedTimeSortIndex? = null) {
        val subIndexOrdinal = subIndex?.code ?: prefsFlow.value.timeSortIndex
        Logd(TAG) { "prepareTimeSort" }
        suspend fun upsertForTimeSort() {
            upsert(prefsFlow.value) {
                it.sortIndex = FeedSortIndex.Time.code
                it.timeSortIndex = subIndexOrdinal
                it.sortProperty = "sortValue"
                //                it.timeAscending = !it.timeAscending
                it.feedsSortedInc()
            }
        }
        appIOScope.launch {
            when (subIndexOrdinal) {
                FeedTimeSortIndex.Total.code -> { // total duration
                    realm.write {
                        for (f_ in feeds) {
                            val f = findLatest(f_) ?: continue
                            f.sortValue = f.totleDuration
                            f.sortInfo = "Total D: ${durationStringShort(f.totleDuration, true)}"
                        }
                    }
                    upsertForTimeSort()
                }
                FeedTimeSortIndex.Min.code -> {  // min duration
                    val queryString = "feedId == $0 SORT(duration ASC)"
                    realm.write {
                        for (f_ in feeds) {
                            val f = findLatest(f_) ?: continue
                            val d = query(Episode::class).query(queryString, f.id).first().find()?.duration?.toLong() ?: 0L
                            f.sortValue = d
                            f.sortInfo = "Min D: ${durationStringFull(d.toInt())}"
                        }
                    }
                    Logd(TAG) { "prepareSort queryString: $queryString" }
                    upsertForTimeSort()
                }
                FeedTimeSortIndex.Max.code -> {  // max duration
                    val queryString = "feedId == $0 SORT(duration DESC)"
                    realm.write {
                        for (f_ in feeds) {
                            val f = findLatest(f_) ?: continue
                            val d = query(Episode::class).query(queryString, f.id).first().find()?.duration?.toLong() ?: 0L
                            f.sortValue = d
                            f.sortInfo = "Max D: ${durationStringShort(d, true)}"
                        }
                    }
                    Logd(TAG) { "prepareSort queryString: $queryString" }
                    upsertForTimeSort()
                }
                FeedTimeSortIndex.Average.code -> {  // average duration
                    realm.write {
                        for (f_ in feeds) {
                            val f = findLatest(f_) ?: continue
                            val ln = f.episodesCount
                            val aveDur = if (ln > 0) f.totleDuration/ln else 0
                            f.sortValue = aveDur
                            f.sortInfo = "Ave D: ${durationStringShort(aveDur, true)}"
                        }
                    }
                    upsertForTimeSort()
                }
                else -> Loge(TAG, "No such time sorting ${prefsFlow.value.timeSortIndex}")
            }
        }
    }

    fun persistCountSort(feeds: List<Feed>) {
        Logd(TAG) { "prepareCountSort" }
        appIOScope.launch {
            val sb = StringBuilder("feedId == $0")
            if (playStateQueries.isNotEmpty()) sb.append(" AND ($playStateQueries)")
            if (ratingQueries.isNotEmpty()) sb.append(" AND ($ratingQueries)")
            if (downloadedQuery.isNotEmpty()) sb.append(" AND ($downloadedQuery)")
            if (commentedQuery.isNotEmpty()) sb.append(" AND ($commentedQuery)")
            val queryString = sb.toString()
            Logd(TAG) { "prepareCountSort queryString: $queryString" }
            realm.write {
                for (f_ in feeds) {
                    val f = findLatest(f_) ?: continue
                    val c = query(Episode::class).query(queryString, f.id).count().find()
                    f.sortValue = c
                    f.sortInfo = "Count: $c"
                }
            }
            upsert(prefsFlow.value) {
                it.sortIndex = FeedSortIndex.Count.code
                it.sortProperty = "sortValue"
                //                it.countAscending = !it.countAscending
                it.feedsSortedInc()
            }
        }
    }
}

@ExperimentalMaterial3Api
@Composable
fun LibraryScreen() {
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val context by rememberUpdatedState(LocalContext.current)
    val drawerController = LocalDrawerController.current

//    val muteColor = MaterialTheme.colorScheme.onSurfaceVariant

    val buttonAltColor = lerp(MaterialTheme.colorScheme.tertiary, Color.Green, 0.5f)

//    val vm: LibraryVM = viewModel()

//    val scopedOwner = remember(feedIdsToUse) { object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore(); } }
//    DisposableEffect(scopedOwner) { onDispose { scopedOwner.viewModelStore.clear() } }
//    val vm: LibraryVM = viewModel(viewModelStoreOwner = scopedOwner, factory = viewModelFactory { initializer { LibraryVM() } })

    val vm: LibraryVM = viewModel(key = feedIdsToUse.hashCode().toString(), factory = viewModelFactory { initializer { LibraryVM() } })

    val connectLocalFolderLauncher: ActivityResultLauncher<Uri?> = rememberLauncherForActivityResult(contract = AddLocalFolder()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        persistedTrees.add(uri)
        getAppContext().contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    var showFilterDialog by remember { mutableStateOf(false) }
    var showSortDialog by remember { mutableStateOf(false) }
    var showNewSynthetic by remember { mutableStateOf(false) }
    var showNewVolume by remember { mutableStateOf(false) }
    var selectMode by remember { mutableStateOf(false) }

    var showReceiverDialog by remember { mutableStateOf(false) }
//    var showSendCatalogDialog by remember { mutableStateOf(false) }
    var showToDeviceDialog by remember { mutableStateOf(false) }
    var showRemoveFeedDialog by remember { mutableStateOf(false) }
    var showChooseRatingDialog by remember { mutableStateOf(false) }
    var showAssociateDialog by remember { mutableStateOf(false) }
    var showToVolumeDialog by remember { mutableStateOf(false) }
    var showTagsSettingDialog by remember { mutableStateOf(false) }

    var episodesToQueue by remember { mutableStateOf<List<Episode>>(listOf()) }
    if (episodesToQueue.isNotEmpty()) PutToQueueDialog(episodesToQueue.toList()) { episodesToQueue = listOf() }
    var volumeToOperate by remember { mutableStateOf<Volume?>(null) }
    var showEditVolume by remember { mutableStateOf(false) }

    var isFeedsOptionsExpanded by remember { mutableStateOf(false) }
    fun exitSelectMode() {
        isFeedsOptionsExpanded = false
        selectMode = false
    }

    val appAttribs by appAttribsFlow!!.collectAsStateWithLifecycle()
    val feedsSelected = remember { mutableStateListOf<Feed>() }
    val feedsOptionsMap = remember { linkedMapOf<String, @Composable ()->Unit>(
        "AddToQueue" to { Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp).clickable {
            exitSelectMode()
            episodesToQueue = realm.query(Episode::class).query("feedId IN $0", feedsSelected.map { it.id }).limit(200).find()
        }) {
            Icon(imageVector = ImageVector.vectorResource(id = R.drawable.outline_playlist_add_24), "Add to queue")
            Text(stringResource(id = R.string.add_to_queue) + " (max 200)") } },
        "SetRating" to { Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp).clickable {
            exitSelectMode()
            showChooseRatingDialog = true
        }) {
            Icon(imageVector = Icons.Filled.Star, "Set rating")
            Text(stringResource(id = R.string.set_feed_rating)) } },
        "AssociatedQueue" to { Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp).clickable {
            showAssociateDialog = true
            exitSelectMode()
        }) {
            Icon(imageVector = ImageVector.vectorResource(id = R.drawable.ic_playlist_play), "associated queue")
            Text(stringResource(id = R.string.set_associated_queue)) } },
        "ParentVolume" to { Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp).clickable {
            showToVolumeDialog = true
            exitSelectMode()
        }) {
            Icon(imageVector = ImageVector.vectorResource(id = R.drawable.rounded_books_movies_and_music_24), "set parent volume", modifier = Modifier.height(24.dp))
            Text(stringResource(id = R.string.set_parent_volume)) } },
        "FullSettings" to { Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp).clickable {
            feedsToSet = feedsSelected
            navTo(FeedsSettings)
            exitSelectMode()
        }) {
            Icon(imageVector = Icons.Filled.Settings, "full settings")
            Text(stringResource(id = R.string.full_feed_settings)) } },
        "SendToDevice" to { Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp).clickable {
            showToDeviceDialog = true
            exitSelectMode()
        }) {
            Icon(imageVector = ImageVector.vectorResource(id = R.drawable.baseline_offline_share_24), "send to device")
            Text(stringResource(id = R.string.transfer_to_device)) } },
        "RemoveFeeds" to { Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp).clickable {
            showRemoveFeedDialog = true
            exitSelectMode()
        }) {
            Icon(imageVector = Icons.Filled.Delete, "remove feed")
            Text(stringResource(id = R.string.remove_feed)) } },
        "OPMLExport" to { Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp).clickable {
            exitSelectMode()
            val exportType = ExportTypes.OPML_SELECTED
            fun getExportFileName(outputNameTemplate: String): String {
                val today = Clock.System.now().toLocalDateTime(TimeZoneContext.System.currentTimeZone()).date
                val dateString = today.format(LocalDate.Format { year(); char('-'); monthNumber(); char('-'); day() })
                return outputNameTemplate.replace("%s", dateString)
            }
            val title = getExportFileName(exportType.outputNameTemplate)
            val intentPickAction = Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType(exportType.contentType)
                .putExtra(Intent.EXTRA_TITLE, title)
            try {
                val actMain: MainActivity? = generateSequence(context) { if (it is ContextWrapper) it.baseContext else null }.filterIsInstance<MainActivity>().firstOrNull()
                actMain?.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result: ActivityResult ->
                    if (result.resultCode != RESULT_OK || result.data == null) return@registerForActivityResult
                    val uri = result.data!!.data
                    appIOScope.launch {
                        try {
                            Logd(TAG) { "selectedFeeds: ${feedsSelected.size}" }
                            if (uri == null) ExportWorker(OpmlWriter()).exportFile(feedsSelected)
                            else DocumentFileExportWorker(OpmlWriter(), uri).exportFile(feedsSelected)
                        } catch (e: Exception) { Loge(TAG, e, "exportOPML error") }
                    }
                }?.launch(intentPickAction)
                return@clickable
            } catch (e: ActivityNotFoundException) { Loge(TAG, "No activity found. Should never happen...") }
        }) {
            Icon(imageVector = ImageVector.vectorResource(id = R.drawable.baseline_import_export_24), "")
            Text(stringResource(id = R.string.opml_export_label)) } }
    ) }

    val subPrefs by vm.prefsFlow.collectAsStateWithLifecycle()
    val feedList by vm.feedsFlow.collectAsStateWithLifecycle()
    val volumes by vm.subVolumesFlow.collectAsStateWithLifecycle()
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
            Logd(TAG) { "Lifecycle.Event onDispose" }
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(vm.curVolume) {
        if (vm.curVolume != null) handleBackSubScreens.add(TAG)
        else handleBackSubScreens.remove(TAG)
        onDispose { handleBackSubScreens.remove(TAG) }
    }

    BackHandler(enabled = handleBackSubScreens.contains(TAG)) { vm.curVolume = realm.query(Volume::class).query("id == ${vm.curVolume?.parentId ?: -1L}").first().find() }

    var inited by remember { mutableStateOf(false) }
    LaunchedEffect(subPrefs.sortIndex, feedOperationText, feedList.size, vm.curVolume?.id) {
        Logd(TAG) { "combine(feedsFlow, snapshotFlow {feedOperationText}) sortIndex: ${subPrefs.sortIndex}" }
        if (feedOperationText.isBlank() && inited) when (subPrefs.sortIndex) {
            FeedSortIndex.Feed.code -> vm.persistPropertySort(feedList)
            FeedSortIndex.Date.code -> vm.persistDateSort(feedList)
            FeedSortIndex.Time.code -> vm.persistTimeSort(feedList)
            FeedSortIndex.Count.code -> vm.persistCountSort(feedList)
            else -> {}
        }
        inited = true
    }

    val addLocalFolderLauncher = rememberLauncherForActivityResult(AddLocalFolder()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        getAppContext().contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        persistedTrees.add(uri)
        appIOScope.launch { loadLocalFolder(uri, volumeId = vm.curVolume?.id ?: -1L) }
    }

    @Composable
    fun TopBar() {
        var expanded by remember { mutableStateOf(false) }
        val isFiltered = remember(subPrefs.feedsFilter, subPrefs.tagsSel.size, subPrefs.langsSel.size, subPrefs.queueSelIds.size) { subPrefs.feedsFilter.isNotEmpty() || subPrefs.tagsSel.size != appAttribs.feedTagSet.size || subPrefs.langsSel.size != appAttribs.langSet.size || subPrefs.queueSelIds.size != vm.queueIds.size }
        Row(modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).statusBarsPadding().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            val feedCount by feedCountFlow.collectAsStateWithLifecycle()
            Icon(imageVector = ImageVector.vectorResource(R.drawable.ic_subscriptions), contentDescription = "Open Drawer", modifier = Modifier.padding(end = 10.dp).clickable { drawerController?.open() })
            if (feedOperationText.isNotEmpty()) Text(feedOperationText, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            else {
                val feedCountState = remember(feedList.size, feedCount) { "${feedList.size}/$feedCount ${vm.curVolume?.name?:""}" }
                Text(feedCountState, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = textColor, modifier = Modifier.weight(1f).scale(scaleX = 1f, scaleY = 1.8f))
            }
            if (!vm.isViewGarden) IconButton(onClick = { navTo(Search) }) { Icon(imageVector = Icons.Filled.Search, contentDescription = "search") }
            if (!vm.isViewGarden) IconButton(onClick = { showFilterDialog = true }) { Icon(imageVector = ImageVector.vectorResource(R.drawable.ic_filter), tint = if (isFiltered) buttonAltColor else MaterialTheme.colorScheme.onSurface, contentDescription = "filter") }
            IconButton(onClick = { showSortDialog = true }) { Icon(imageVector = ImageVector.vectorResource(R.drawable.arrows_sort), contentDescription = "sort") }
            if (!vm.isViewGarden) IconButton(onClick = {
                facetsCustomTag = "Subscriptions"
                facetsCustomQuery = realm.query(Episode::class).query("feedId IN $0", feedList.map { it.id })
                navTo(Facets(modeName = QuickAccess.Custom.name))
            }) { Icon(imageVector = ImageVector.vectorResource(R.drawable.baseline_view_in_ar_24), contentDescription = "facets") }
            Box(modifier = Modifier.wrapContentSize(Alignment.TopEnd)) {
                IconButton(onClick = { expanded = true }) { Icon(Icons.Default.MoreVert, contentDescription = "Menu") }
                DropdownMenu(expanded = expanded, border = BorderStroke(1.dp, borderColor), onDismissRequest = { expanded = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.toggle_grid_list)) }, onClick = {
                        appIOScope.launch { upsert(subPrefs) { it.prefFeedGridLayout = !it.prefFeedGridLayout } }; expanded = false
                    })
                    if (!vm.isViewGarden) {
                        if (vm.curVolume != null) DropdownMenuItem(text = { Text(stringResource(R.string.volume_operations)) }, onClick = {
                            volumeToOperate = vm.curVolume; expanded = false
                        })
                        DropdownMenuItem(text = { Text(stringResource(R.string.new_volume_label)) }, onClick = {
                            showNewVolume = true; expanded = false
                        })
                        DropdownMenuItem(text = { Text(stringResource(R.string.new_synthetic_feed)) }, onClick = {
                            showNewSynthetic = true; expanded = false
                        })
                        DropdownMenuItem(text = { Text(stringResource(R.string.search_feeds_online)) }, onClick = {
                            navTo(OnlineSearch()); expanded = false
                        })
                        DropdownMenuItem(text = { Text(stringResource(R.string.top_podcasts)) }, onClick = {
                            navTo(TopChart); expanded = false
                        })
                        DropdownMenuItem(text = { Text(stringResource(R.string.add_local_feed)) }, onClick = {
                            try { addLocalFolderLauncher.launch(null) } catch (e: ActivityNotFoundException) { Logs(TAG, e, context.getString(R.string.unable_to_start_system_file_manager)) }
                            expanded = false
                        })
                        DropdownMenuItem(text = { Text(stringResource(R.string.receive_contents)) }, onClick = {
                            showReceiverDialog = true; expanded = false
                        })
                        // TODO
                        //                        DropdownMenuItem(text = { Text(stringResource(R.string.send_catalog)) }, onClick = {
                        //                            showSendCatalogDialog = true
                        //                            expanded = false
                        //                        })
                    }
                    DropdownMenuItem(text = { Text(stringResource(R.string.full_refresh_label)) }, onClick = {
                        if (vm.curVolume == null) {
                            confirm(title = context.getString(R.string.full_refresh_label),
                                message = context.getString(R.string.full_refresh_Confirm_message),
                                confirmRes = R.string.yes,
                                cancelRes = R.string.no,
                                onConfirm = { runOrAsk(fullUpdate = true, removeUnlisted = true) })
                        }
                        else {
                            if (vm.curVolume!!.isLocal) {
                                appIOScope.launch {
                                    var uri = vm.curVolume!!.uriString.toSafeUri()
                                    val rootUri =  findRootForUri(uri)
                                    if (rootUri != null && uri != rootUri) {
                                        uri = rootUri; Logt(TAG, "Loading from root folder: $rootUri")
                                    }
                                    loadLocalFolder(uri, vm.curVolume!!.allFeeds.filter { it.isLocal })
                                }
                            } else {
                                confirm(title = context.getString(R.string.full_refresh_label),
                                    message = context.getString(R.string.full_refresh_Confirm_message),
                                    confirmRes = R.string.yes,
                                    cancelRes = R.string.no,
                                    onConfirm = { runOrAsk(vm.curVolume!!.allFeeds, fullUpdate = true, doItWanyway = vm.curVolume!!.isNormal, removeUnlisted = true) })
                            }
                        }
                        expanded = false
                    })
                    if (!vm.isViewGarden) {
                        fun toggleAllFeeds() {
                            vm.curVolume = null
                            vm.showAllFeeds = !vm.showAllFeeds
                        }
                        DropdownMenuItem(text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(R.string.show_all_feeds))
                                Checkbox(checked = vm.showAllFeeds, onCheckedChange = { toggleAllFeeds() })
                            }
                        }, onClick = { toggleAllFeeds() })
                        fun toggleArchived() {
                            appIOScope.launch { upsert(subPrefs) { it.showArchived = !it.showArchived } }
                            expanded = false
                        }
                        DropdownMenuItem(text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(stringResource(R.string.show_archived))
                                Checkbox(checked = subPrefs.showArchived, onCheckedChange = { toggleArchived() })
                            }
                        }, onClick = { toggleArchived() })
                    }
                }
            }
        }
    }

    @Composable
    fun OpenDialogs() {
        @Composable
        fun SortDialog(onDismiss: () -> Unit) {
            Dialog(properties = DialogProperties(usePlatformDefaultWidth = false), onDismissRequest = { onDismiss() }) {
                val dialogWindowProvider = LocalView.current.parent as? DialogWindowProvider
                dialogWindowProvider?.window?.setGravity(Gravity.BOTTOM)
                Surface(modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 10.dp).height(350.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f), shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, borderColor)) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                            OutlinedButton(modifier = Modifier.padding(horizontal = 3.dp), elevation = null, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp), border = BorderStroke(2.dp, if (subPrefs.sortIndex != FeedSortIndex.Feed.code) borderColor else buttonAltColor),
                                onClick = {
                                    if (subPrefs.sortIndex == FeedSortIndex.Feed.code)
                                        appIOScope.launch {
                                            upsert(subPrefs) {
                                                if (it.sortIndex == FeedSortIndex.Feed.code) {
                                                    it.propertyAscending = !it.propertyAscending
                                                    it.sortDirCode = if (it.propertyAscending) 0 else 1
                                                } else {
                                                    it.sortIndex = FeedSortIndex.Feed.code
                                                    it.sortProperty = "eigenTitle"
                                                }
                                                it.feedsSortedInc()
                                            }
                                        }
                                    else vm.persistPropertySort(feedList)
                                }
                            ) { Text(text = stringResource(FeedSortIndex.Feed.res) + if (subPrefs.propertyAscending) "\u00A0▲" else "\u00A0▼", color = textColor) }
                            OutlinedButton(modifier = Modifier.padding(horizontal = 3.dp), elevation = null, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp), border = BorderStroke(2.dp, if (subPrefs.sortIndex != FeedSortIndex.Date.code) borderColor else buttonAltColor),
                                onClick = {
                                    if (subPrefs.sortIndex == FeedSortIndex.Date.code)
                                        appIOScope.launch {
                                            upsert(subPrefs) {
                                                it.dateAscending = !it.dateAscending
                                                it.sortDirCode = if (it.dateAscending) 0 else 1
                                                it.feedsSortedInc()
                                            }
                                        }
                                    else vm.persistDateSort(feedList)
                                }
                            ) { Text(text = stringResource(FeedSortIndex.Date.res) + if (subPrefs.dateAscending) "\u00A0▲" else "\u00A0▼", color = textColor) }
                            OutlinedButton(modifier = Modifier.padding(horizontal = 3.dp), elevation = null, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp), border = BorderStroke(2.dp, if (subPrefs.sortIndex != FeedSortIndex.Time.code) borderColor else buttonAltColor),
                                onClick = {
                                    if (subPrefs.sortIndex == FeedSortIndex.Time.code)
                                        appIOScope.launch {
                                            upsert(subPrefs) {
                                                it.timeAscending = !it.timeAscending
                                                it.sortDirCode = if (it.timeAscending) 0 else 1
                                                it.feedsSortedInc()
                                            }
                                        }
                                    else vm.persistTimeSort(feedList)
                                }
                            ) { Text(text = stringResource(FeedSortIndex.Time.res) + if (subPrefs.timeAscending) "\u00A0▲" else "\u00A0▼", color = textColor) }
                            OutlinedButton(modifier = Modifier.padding(horizontal = 3.dp), elevation = null, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp), border = BorderStroke(2.dp, if (subPrefs.sortIndex != FeedSortIndex.Count.code) borderColor else buttonAltColor),
                                onClick = {
                                    if (subPrefs.sortIndex == FeedSortIndex.Count.code)
                                        appIOScope.launch {
                                            upsert(subPrefs) {
                                                it.countAscending = !it.countAscending
                                                it.sortDirCode = if (it.countAscending) 0 else 1
                                                it.feedsSortedInc()
                                            }
                                        }
                                    else vm.persistCountSort(feedList)
                                }
                            ) { Text(text = stringResource(FeedSortIndex.Count.res) + if (subPrefs.countAscending) "\u00A0▲" else "\u00A0▼", color = textColor) }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.onTertiaryContainer, thickness = 1.dp)
                        when (subPrefs.sortIndex) {
                            FeedSortIndex.Feed.code -> {
                                Text(stringResource(R.string.feed_sort_sum), style = MaterialTheme.typography.labelSmall)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(10.dp)) {
                                    for (sd in FeedPropertySortIndex.entries) {
                                        OutlinedButton(modifier = Modifier.padding(horizontal = 3.dp), elevation = null, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp), border = BorderStroke(2.dp, if (subPrefs.propertySortIndex != sd.code) borderColor else buttonAltColor), onClick = { if (subPrefs.propertySortIndex != sd.code) vm.persistPropertySort(feedList, sd) }) { Text(stringResource(sd.res), style = MaterialTheme.typography.bodySmall) }
                                    }
                                }
                            }
                            FeedSortIndex.Date.code -> {
                                Text(stringResource(R.string.feed_date_sort_sum), style = MaterialTheme.typography.labelSmall)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(10.dp)) {
                                    for (sd in FeedDateSortIndex.entries) {
                                        OutlinedButton(modifier = Modifier.padding(horizontal = 3.dp), elevation = null, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp), border = BorderStroke(2.dp, if (subPrefs.dateSortIndex != sd.code) borderColor else buttonAltColor), onClick = { if (subPrefs.dateSortIndex != sd.code) vm.persistDateSort(feedList,sd) }) { Text(stringResource(sd.res), style = MaterialTheme.typography.bodySmall) }
                                    }
                                }
                            }
                            FeedSortIndex.Time.code -> {
                                Text(stringResource(R.string.feed_time_sort_sum), style = MaterialTheme.typography.labelSmall)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(10.dp)) {
                                    for (sd in FeedTimeSortIndex.entries) {
                                        OutlinedButton(modifier = Modifier.padding(horizontal = 3.dp), elevation = null, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp), border = BorderStroke(2.dp, if (subPrefs.timeSortIndex != sd.code) borderColor else buttonAltColor), onClick = { if (subPrefs.timeSortIndex != sd.code) vm.persistTimeSort(feedList, sd) }) { Text(stringResource(sd.res), style = MaterialTheme.typography.bodySmall) }
                                    }
                                }
                            }
                            else -> {   // Count
                                Text(stringResource(R.string.feed_count_sort_sum), style = MaterialTheme.typography.labelSmall)
                                Column(modifier = Modifier.padding(start = 5.dp, bottom = 2.dp).fillMaxWidth()) {
                                    if (subPrefs.sortIndex == FeedSortIndex.Count.code) {
                                        Row(modifier = Modifier.padding(2.dp).fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                            val item = EpisodeFilter.EpisodesFilterGroup.DOWNLOADED
                                            Text(stringResource(item.nameRes) + " :", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineSmall, color = textColor, modifier = Modifier.padding(end = 10.dp))
                                            Spacer(Modifier.weight(0.3f))
                                            fun persistDLSort(i: Int) {
                                                appIOScope.launch {
                                                    val downlaodedSortIndex = if (subPrefs.downlaodedSortIndex != i) i else -1
                                                    upsert(subPrefs) { it.downlaodedSortIndex = downlaodedSortIndex }
                                                    vm.downloadedQuery = when (downlaodedSortIndex) {
                                                        0 -> " fileUrl != nil "
                                                        1 -> " fileUrl == nil "
                                                        else -> ""
                                                    }
                                                    vm.persistCountSort(feedList)
                                                }
                                            }
                                            OutlinedButton(contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp), border = BorderStroke(2.dp, if (subPrefs.downlaodedSortIndex != 0) borderColor else buttonAltColor), onClick = { persistDLSort(0) }) { Text(text = stringResource(item.properties[0].displayName), color = textColor, style = MaterialTheme.typography.bodySmall) }
                                            Spacer(Modifier.weight(0.1f))
                                            OutlinedButton(contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp), border = BorderStroke(2.dp, if (subPrefs.downlaodedSortIndex != 1) borderColor else buttonAltColor), onClick = { persistDLSort(1) }) { Text(text = stringResource(item.properties[1].displayName), color = textColor, style = MaterialTheme.typography.bodySmall) }
                                            Spacer(Modifier.weight(0.5f))
                                        }
                                        Row(modifier = Modifier.padding(2.dp).fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                            val item = EpisodeFilter.EpisodesFilterGroup.OPINION
                                            Text(stringResource(item.nameRes) + " :", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineSmall, color = textColor, modifier = Modifier.padding(end = 10.dp))
                                            Spacer(Modifier.weight(0.3f))
                                            fun persistCommentSort(i: Int) {
                                                appIOScope.launch {
                                                    val commentedSortIndex = if (subPrefs.commentedSortIndex != i) i else -1
                                                    upsert(subPrefs) { it.commentedSortIndex = commentedSortIndex }
                                                    vm.commentedQuery = when (subPrefs.commentedSortIndex) {
                                                        0 -> " comment != '' "
                                                        1 -> " comment == '' "
                                                        else -> ""
                                                    }
                                                    vm.persistCountSort(feedList)
                                                }
                                            }
                                            OutlinedButton(contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp), border = BorderStroke(2.dp, if (subPrefs.commentedSortIndex != 0) borderColor else buttonAltColor), onClick = { persistCommentSort(0) }) { Text(text = stringResource(item.properties[0].displayName), color = textColor, style = MaterialTheme.typography.bodySmall) }
                                            Spacer(Modifier.weight(0.1f))
                                            OutlinedButton(contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp), border = BorderStroke(2.dp, if (subPrefs.commentedSortIndex != 1) borderColor else buttonAltColor), onClick = { persistCommentSort(1) }) { Text(text = stringResource(item.properties[1].displayName), color = textColor, style = MaterialTheme.typography.bodySmall) }
                                            Spacer(Modifier.weight(0.5f))
                                        }
                                    }
                                    val episodeStateSort = remember { MutableList(EpisodeState.entries.size) { mutableStateOf(false) } }
                                    // TODO: FeedSortIndex.Date condition not met here
                                    if ((subPrefs.sortIndex == FeedSortIndex.Date.code && subPrefs.dateSortIndex == FeedDateSortIndex.Publish.code) || subPrefs.sortIndex == FeedSortIndex.Count.code) {
                                        var allOrNone by remember { mutableStateOf(false) }
                                        LaunchedEffect(Unit) {
                                            for (i in episodeStateSort.indices) {
                                                if (EpisodeState.entries[i].code.toString() in subPrefs.playStateCodeSet) episodeStateSort[i].value = true
                                            }
                                            val c = episodeStateSort.count { it.value }
                                            allOrNone = c == 0 || c == episodeStateSort.size
                                        }
                                        suspend fun persistStateSort() {
                                            val sb = StringBuilder()
                                            val playStateCodeSet = mutableSetOf<String>()
                                            for (i in episodeStateSort.indices) {
                                                if (episodeStateSort[i].value) {
                                                    playStateCodeSet.add(EpisodeState.entries[i].code.toString())
                                                    if (sb.isNotEmpty()) sb.append(" OR ")
                                                    sb.append(" playState == ${EpisodeState.entries[i].code} ")
                                                }
                                            }
                                            vm.playStateQueries = sb.toString()
                                            upsert(subPrefs) {
                                                it.playStateCodeSet.clear()
                                                it.playStateCodeSet.addAll(playStateCodeSet)
                                            }
                                            when (subPrefs.sortIndex) {
                                                FeedSortIndex.Date.code -> vm.persistDateSort(feedList)
                                                FeedSortIndex.Count.code -> vm.persistCountSort(feedList)
                                                else -> {}
                                            }
                                        }
                                        val item = EpisodeFilter.EpisodesFilterGroup.PLAY_STATE
                                        var expandRow by remember { mutableStateOf(false) }
                                        Row {
                                            Text(stringResource(item.nameRes) + "… :", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineSmall, color = if (allOrNone) buttonColor else buttonAltColor, modifier = Modifier.clickable { expandRow = !expandRow })
                                            if (expandRow) {
                                                var lowerSelected by remember { mutableStateOf(false) }
                                                var higherSelected by remember { mutableStateOf(false) }
                                                Spacer(Modifier.weight(1f))
                                                Text("<<<", color = if (lowerSelected) buttonAltColor else buttonColor, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.clickable {
                                                    appIOScope.launch {
                                                        val hIndex = episodeStateSort.indexOfLast { it.value }
                                                        if (hIndex < 0) return@launch
                                                        if (!lowerSelected) {
                                                            for (i in 0..hIndex) episodeStateSort[i].value = true
                                                        } else {
                                                            for (i in 0..hIndex) episodeStateSort[i].value = false
                                                            episodeStateSort[hIndex].value = true
                                                        }
                                                        val c = episodeStateSort.count { it.value }
                                                        allOrNone = c == 0 || c == episodeStateSort.size
                                                        lowerSelected = !lowerSelected
                                                        persistStateSort()
                                                    }
                                                })
                                                Spacer(Modifier.weight(1f))
                                                Text("A", color = buttonColor, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.clickable {
                                                    appIOScope.launch {
                                                        val selectAll = !(lowerSelected && higherSelected)
                                                        lowerSelected = selectAll
                                                        higherSelected = selectAll
                                                        for (i in item.properties.indices) episodeStateSort[i].value = selectAll
                                                        val c = episodeStateSort.count { it.value }
                                                        allOrNone = c == 0 || c == episodeStateSort.size
                                                        persistStateSort()
                                                    }
                                                })
                                                Spacer(Modifier.weight(1f))
                                                Text(">>>", color = if (higherSelected) buttonAltColor else buttonColor, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.clickable {
                                                    appIOScope.launch {
                                                        val lIndex = episodeStateSort.indexOfFirst { it.value }
                                                        if (lIndex < 0) return@launch
                                                        if (!higherSelected) {
                                                            for (i in lIndex..<item.properties.size) episodeStateSort[i].value = true
                                                        } else {
                                                            for (i in lIndex..<item.properties.size) episodeStateSort[i].value = false
                                                            episodeStateSort[lIndex].value = true
                                                        }
                                                        val c = episodeStateSort.count { it.value }
                                                        allOrNone = c == 0 || c == episodeStateSort.size
                                                        higherSelected = !higherSelected
                                                        persistStateSort()
                                                    }
                                                })
                                            }
                                            Spacer(Modifier.weight(1f))
                                        }
                                        if (expandRow) FlowRow(Modifier.fillMaxWidth().padding(start = 10.dp)) {
                                            for (index in item.properties.indices) {
                                                OutlinedButton(modifier = Modifier.padding(horizontal = 3.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp), border = BorderStroke(2.dp, if (episodeStateSort[index].value) buttonAltColor else borderColor),
                                                    onClick = {
                                                        episodeStateSort[index].value = !episodeStateSort[index].value
                                                        val c = episodeStateSort.count { it.value }
                                                        allOrNone = c == 0 || c == episodeStateSort.size
                                                        appIOScope.launch { persistStateSort() }
                                                    },
                                                ) { Text(text = stringResource(item.properties[index].displayName), maxLines = 1, color = textColor, style = MaterialTheme.typography.bodySmall) }
                                            }
                                        }
                                    }
                                    if (subPrefs.sortIndex == FeedSortIndex.Count.code) {
                                        val ratingSort = remember { MutableList(Rating.entries.size) { mutableStateOf(false) } }
                                        var allOrNone by remember { mutableStateOf(false) }
                                        LaunchedEffect(Unit) {
                                            for (i in ratingSort.indices) {
                                                if (Rating.entries[i].code.toString() in subPrefs.ratingCodeSet) ratingSort[i].value = true
                                            }
                                            val c = ratingSort.count { it.value }
                                            allOrNone = c == 0 || c == ratingSort.size
                                        }
                                        suspend fun persistRatingSort() {
                                            val sb = StringBuilder()
                                            val ratingCodeSet = mutableSetOf<String>()
                                            for (i in ratingSort.indices) {
                                                if (ratingSort[i].value) {
                                                    ratingCodeSet.add(Rating.entries[i].code.toString())
                                                    if (sb.isNotEmpty()) sb.append(" OR ")
                                                    sb.append(" rating == ${Rating.entries[i].code} ")
                                                }
                                            }
                                            vm.ratingQueries = sb.toString()
                                            upsert(subPrefs) {
                                                it.ratingCodeSet.clear()
                                                it.ratingCodeSet.addAll(ratingCodeSet)
                                            }
                                            when (subPrefs.sortIndex) {
                                                FeedSortIndex.Count.code -> vm.persistCountSort(feedList)
                                                else -> {}
                                            }
                                        }
                                        val item = EpisodeFilter.EpisodesFilterGroup.RATING
                                        var expandRow by remember { mutableStateOf(false) }
                                        Row {
                                            Text(stringResource(item.nameRes) + "… :", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineSmall, color = if (allOrNone) buttonColor else buttonAltColor, modifier = Modifier.clickable { expandRow = !expandRow })
                                            if (expandRow) {
                                                var lowerSelected by remember { mutableStateOf(false) }
                                                var higherSelected by remember { mutableStateOf(false) }
                                                Spacer(Modifier.weight(1f))
                                                Text("<<<", color = if (lowerSelected) buttonAltColor else buttonColor, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.clickable {
                                                    appIOScope.launch {
                                                        val hIndex = ratingSort.indexOfLast { it.value }
                                                        if (hIndex < 0) return@launch
                                                        if (!lowerSelected) {
                                                            for (i in 0..hIndex) ratingSort[i].value = true
                                                        } else {
                                                            for (i in 0..hIndex) ratingSort[i].value = false
                                                            ratingSort[hIndex].value = true
                                                        }
                                                        val c = ratingSort.count { it.value }
                                                        allOrNone = c == 0 || c == ratingSort.size
                                                        lowerSelected = !lowerSelected
                                                        persistRatingSort()
                                                    }
                                                })
                                                Spacer(Modifier.weight(1f))
                                                Text("A", color = buttonColor, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.clickable {
                                                    appIOScope.launch {
                                                        val selectAll = !(lowerSelected && higherSelected)
                                                        lowerSelected = selectAll
                                                        higherSelected = selectAll
                                                        for (i in item.properties.indices) ratingSort[i].value = selectAll
                                                        val c = ratingSort.count { it.value }
                                                        allOrNone = c == 0 || c == ratingSort.size
                                                        persistRatingSort()
                                                    }
                                                })
                                                Spacer(Modifier.weight(1f))
                                                Text(">>>", color = if (higherSelected) buttonAltColor else buttonColor, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.clickable {
                                                    appIOScope.launch {
                                                        val lIndex = ratingSort.indexOfFirst { it.value }
                                                        if (lIndex >= 0) {
                                                            if (!higherSelected) {
                                                                for (i in lIndex..<item.properties.size) ratingSort[i].value = true
                                                            } else {
                                                                for (i in lIndex..<item.properties.size) ratingSort[i].value = false
                                                                ratingSort[lIndex].value = true
                                                            }
                                                            val c = ratingSort.count { it.value }
                                                            allOrNone = c == 0 || c == ratingSort.size
                                                            higherSelected = !higherSelected
                                                            persistRatingSort()
                                                        }
                                                    }
                                                })
                                            }
                                            Spacer(Modifier.weight(1f))
                                        }
                                        if (expandRow) FlowRow(Modifier.fillMaxWidth().padding(start = 10.dp)) {
                                            for (index in item.properties.indices) {
                                                OutlinedButton(modifier = Modifier.padding(horizontal = 3.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp), border = BorderStroke(2.dp, if (ratingSort[index].value) buttonAltColor else borderColor),
                                                    onClick = {
                                                        ratingSort[index].value = !ratingSort[index].value
                                                        val c = ratingSort.count { it.value }
                                                        allOrNone = c == 0 || c == ratingSort.size
                                                        appIOScope.launch { persistRatingSort() }
                                                    },
                                                ) { Text(text = stringResource(item.properties[index].displayName), maxLines = 1, color = textColor, style = MaterialTheme.typography.bodySmall) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        @Composable
        fun FilterDialog(filter: FeedFilter? = null, onDismiss: () -> Unit) {
            val filterValues = remember { filter?.properties ?: mutableSetOf() }
            var reset by remember { mutableIntStateOf(0) }
            var langFull by remember(subPrefs.langsSel.size) { mutableStateOf(subPrefs.langsSel.size == appAttribs.langSet.size) }
            var tagsFull by remember(subPrefs.tagsSel.size) { mutableStateOf(subPrefs.tagsSel.size == appAttribs.feedTagSet.size) }
            var queuesFull by remember(subPrefs.queueSelIds.size) { mutableStateOf(subPrefs.queueSelIds.size == vm.queueNames.size) }
            fun onFilterChanged(newFilterValues: Set<String>) {
                appIOScope.launch {
                    upsert(subPrefs) {
                        it.feedsFilter = newFilterValues.joinToString(",")
                        it.feedsFilteredInc()
                    }
                }
                Logd(TAG) { "onFilterChanged: ${subPrefs.feedsFilter}" }
            }
            Dialog(properties = DialogProperties(usePlatformDefaultWidth = false), onDismissRequest = { onDismiss() }) {
                val dialogWindowProvider = LocalView.current.parent as? DialogWindowProvider
                dialogWindowProvider?.window?.setGravity(Gravity.BOTTOM)
                Surface(modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 10.dp).height(350.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f), shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, borderColor)) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        Logd(TAG) { "appAttribs.langSet: ${appAttribs.langSet.size}" }
                        if (appAttribs.langSet.isNotEmpty()) {
                            val langs = remember(appAttribs.langSet.size) { appAttribs.langSet.toList().sorted().toMutableStateList() }
                            Column(modifier = Modifier.fillMaxWidth()) {
                                val selectedList = remember { MutableList(langs.size) { mutableStateOf(false) } }
                                LaunchedEffect(reset) {
                                    Logd(TAG) { "LaunchedEffect(reset) lang" }
                                    for (index in selectedList.indices) {
                                        if (langs[index] in subPrefs.langsSel) selectedList[index].value = true
                                        langFull = selectedList.count { it.value } == selectedList.size
                                    }
                                }
                                var expandRow by remember { mutableStateOf(false) }
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 5.dp, bottom = 2.dp).fillMaxWidth()) {
                                    Text(stringResource(R.string.languages) + "… :", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge, color = if (langFull) buttonColor else buttonAltColor, modifier = Modifier.clickable { expandRow = !expandRow })
                                    if (expandRow) {
                                        val cb = {
                                            appIOScope.launch {
                                                val langsSel = mutableSetOf<String>()
                                                for (i in langs.indices) if (selectedList[i].value) langsSel.add(langs[i])
                                                upsert(subPrefs) {
                                                    it.langsSel = langsSel.toRealmSet()
                                                    it.feedsFilteredInc()
                                                }
                                            }
                                            Logd(TAG) { "langsSel: ${subPrefs.langsSel.size} ${langs.size}" }
                                        }
                                        SelectLowerAllUpper(selectedList, lowerCB = cb, allCB = cb, upperCB = cb)
                                    }
                                }
                                if (expandRow) FlowRow(Modifier.fillMaxWidth().padding(start = 10.dp)) {
                                    for (index in langs.indices) {
                                        OutlinedButton(modifier = Modifier.padding(horizontal = 3.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp), border = BorderStroke(2.dp, if (selectedList[index].value) buttonAltColor else borderColor),
                                            onClick = {
                                                selectedList[index].value = !selectedList[index].value
                                                appIOScope.launch {
                                                    val langsSel = subPrefs.langsSel.toMutableSet()
                                                    if (selectedList[index].value) langsSel.add(langs[index])
                                                    else langsSel.remove(langs[index])
                                                    upsert(subPrefs) {
                                                        it.langsSel = langsSel.toRealmSet()
                                                        it.feedsFilteredInc()
                                                    }
                                                }
                                            },
                                        ) { Text(text = langs[index], maxLines = 1, color = textColor, style = MaterialTheme.typography.bodySmall) }
                                    }
                                }
                            }
                        }
                        Column(modifier = Modifier.fillMaxWidth()) {
                            val selectedList = remember { MutableList(vm.queueNames.size) { mutableStateOf(false) } }
                            LaunchedEffect(reset) {
                                Logd(TAG) { "LaunchedEffect(reset) queue" }
                                for (index in selectedList.indices) {
                                    if (vm.queueIds[index] in subPrefs.queueSelIds) selectedList[index].value = true
                                    queuesFull = selectedList.count { it.value } == selectedList.size
                                }
                            }
                            var expandRow by remember { mutableStateOf(false) }
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 5.dp, bottom = 2.dp).fillMaxWidth()) {
                                Text(stringResource(R.string.queue_label) + "… :", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge, color = if (queuesFull) buttonColor else buttonAltColor, modifier = Modifier.clickable { expandRow = !expandRow })
                                if (expandRow) {
                                    val cb = {
                                        appIOScope.launch {
                                            val qSelIds = mutableSetOf<Long>()
                                            for (i in vm.queueNames.indices) if (selectedList[i].value) qSelIds.add(vm.queueIds[i])
                                            upsert(subPrefs) {
                                                it.queueSelIds = qSelIds.toRealmSet()
                                                it.feedsFilteredInc()
                                            }
                                        }
                                        Unit
                                    }
                                    SelectLowerAllUpper(selectedList, lowerCB = cb, allCB = cb, upperCB = cb)
                                }
                            }
                            if (expandRow) FlowRow(Modifier.fillMaxWidth().padding(start = 10.dp)) {
                                for (index in vm.queueNames.indices) {
                                    OutlinedButton(modifier = Modifier.padding(horizontal = 3.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp), border = BorderStroke(2.dp, if (selectedList[index].value) buttonAltColor else borderColor),
                                        onClick = {
                                            selectedList[index].value = !selectedList[index].value
                                            appIOScope.launch {
                                                val qSelIds = subPrefs.queueSelIds.toMutableSet()
                                                if (selectedList[index].value) qSelIds.add(vm.queueIds[index])
                                                else qSelIds.remove(vm.queueIds[index])
                                                upsert(subPrefs) {
                                                    it.queueSelIds = qSelIds.toRealmSet()
                                                    it.feedsFilteredInc()
                                                }
                                            }
                                        },
                                    ) { Text(text = vm.queueNames[index], maxLines = 1, color = textColor, style = MaterialTheme.typography.bodySmall) }
                                }
                            }
                        }
                        if (appAttribs.feedTagSet.isNotEmpty()) {
                            val tagList = remember(appAttribs.feedTagSet.size) { appAttribs.feedTagSet.toList().sorted().toMutableStateList() }
                            Column(modifier = Modifier.fillMaxWidth()) {
                                val selectedList = remember { MutableList(tagList.size) { mutableStateOf(false) } }
                                LaunchedEffect(reset) {
                                    Logd(TAG) { "LaunchedEffect(reset) tag" }
                                    for (index in selectedList.indices) {
                                        if (tagList[index] in subPrefs.tagsSel) selectedList[index].value = true
                                        tagsFull = selectedList.count { it.value } == selectedList.size
                                    }
                                }
                                var expandRow by remember { mutableStateOf(false) }
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 5.dp, bottom = 2.dp).fillMaxWidth()) {
                                    Text(stringResource(R.string.tags_label) + "… :", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge, color = if (tagsFull) buttonColor else buttonAltColor, modifier = Modifier.clickable { expandRow = !expandRow })
                                    if (expandRow) {
                                        val cb = {
                                            appIOScope.launch {
                                                val tagsSel = mutableSetOf<String>()
                                                for (i in tagList.indices) if (selectedList[i].value) tagsSel.add(tagList[i])
                                                upsert(subPrefs) {
                                                    it.tagsSel = tagsSel.toRealmSet()
                                                    it.feedsFilteredInc()
                                                }
                                            }
                                            Unit
                                        }
                                        SelectLowerAllUpper(selectedList, lowerCB = cb, allCB = cb, upperCB = cb)
                                    }
                                }
                                if (expandRow) FlowRow(Modifier.fillMaxWidth().padding(start = 10.dp)) {
                                    for (index in tagList.indices) {
                                        OutlinedButton(modifier = Modifier.padding(horizontal = 3.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp), border = BorderStroke(2.dp, if (selectedList[index].value) buttonAltColor else borderColor),
                                            onClick = {
                                                selectedList[index].value = !selectedList[index].value
                                                appIOScope.launch {
                                                    val tagsSel = subPrefs.tagsSel.toMutableSet()
                                                    if (selectedList[index].value) tagsSel.add(tagList[index])
                                                    else tagsSel.remove(tagList[index])
                                                    upsert(subPrefs) {
                                                        it.tagsSel = tagsSel.toRealmSet()
                                                        it.feedsFilteredInc()
                                                    }
                                                }
                                            },
                                        ) { Text(text = tagList[index], maxLines = 1, color = textColor, style = MaterialTheme.typography.bodySmall) }
                                    }
                                }
                            }
                        }
                        var selectNone by remember { mutableStateOf(false) }
                        for (item in FeedFilter.FeedFilterGroup.entries) {
                            if (!item.expand) {
                                Row(modifier = Modifier.padding(start = 5.dp).fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.Absolute.Left, verticalAlignment = Alignment.CenterVertically) {
                                    var selectedIndex by remember(selectNone) { mutableIntStateOf(when {
                                        selectNone -> -1
                                        filter != null -> {
                                            var index = -1
                                            for (i in item.values.indices) {
                                                if (item.values[i].filterId in filter.properties) { index = i; break }
                                            }
                                            index
                                        }
                                        else -> -1
                                    }) }
                                    Text(stringResource(item.nameRes) + " :", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge, color = textColor, modifier = Modifier.padding(end = 5.dp))
                                    fun removeAllBut(index: Int) {
                                        for (i in item.values.indices) {
                                            if (i != index) filterValues.remove(item.values[i].filterId)
                                        }
                                    }
                                    for (i in item.values.indices) {
                                        Spacer(Modifier.width(10.dp))
                                        OutlinedButton(contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp), border = BorderStroke(2.dp, if (selectedIndex != i) borderColor else buttonAltColor),
                                            onClick = {
                                                if (selectedIndex != i) {
                                                    selectNone = false
                                                    selectedIndex = i
                                                    filterValues.add(item.values[i].filterId)
                                                    removeAllBut(i)
                                                } else {
                                                    selectedIndex = -1
                                                    filterValues.remove(item.values[i].filterId)
                                                }
                                                onFilterChanged(filterValues)
                                            },
                                        ) { Text(text = if (item.values[i].nameRes > 0) stringResource(item.values[i].nameRes) else item.values[i].filterId, color = textColor, style = MaterialTheme.typography.bodySmall) }
                                    }
                                }
                            } else {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    val selectedList = remember { MutableList(item.values.size) { mutableStateOf(false) } }
                                    var allOrNone by remember { mutableStateOf(false) }
                                    LaunchedEffect(reset) {
                                        Logd(TAG) { "LaunchedEffect(reset) filter" }
                                        if (filter != null) {
                                            for (index in selectedList.indices) {
                                                if (item.values[index].filterId in filter.properties) selectedList[index].value = true
                                            }
                                            val c = selectedList.count { it.value }
                                            allOrNone = c == 0 || c == item.values.size
                                        } else allOrNone = true
                                    }
                                    var expandRow by remember { mutableStateOf(false) }
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 5.dp, bottom = 2.dp).fillMaxWidth()) {
                                        Text(stringResource(item.nameRes) + "… :", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge, color = if (allOrNone) buttonColor else buttonAltColor, modifier = Modifier.clickable { expandRow = !expandRow })
                                        if (expandRow) {
                                            val cb = {
                                                for (i in item.values.indices) {
                                                    if (selectedList[i].value) filterValues.add(item.values[i].filterId)
                                                    else filterValues.remove(item.values[i].filterId)
                                                }
                                                val c = selectedList.count { it.value }
                                                allOrNone = c == 0 || c == item.values.size
                                                onFilterChanged(filterValues)
                                            }
                                            SelectLowerAllUpper(selectedList, lowerCB = cb, allCB = cb, upperCB = cb)
                                        }
                                    }
                                    if (expandRow) FlowRow(Modifier.fillMaxWidth().padding(start = 10.dp)) {
                                        for (index in item.values.indices) {
                                            if (selectNone) selectedList[index].value = false
                                            OutlinedButton(modifier = Modifier.padding(horizontal = 3.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp), border = BorderStroke(2.dp, if (selectedList[index].value) buttonAltColor else borderColor),
                                                onClick = {
                                                    selectNone = false
                                                    selectedList[index].value = !selectedList[index].value
                                                    if (selectedList[index].value) filterValues.add(item.values[index].filterId)
                                                    else filterValues.remove(item.values[index].filterId)
                                                    val c = selectedList.count { it.value }
                                                    allOrNone = c == 0 || c == item.values.size
                                                    onFilterChanged(filterValues)
                                                },
                                            ) { Text(text = if (item.values[index].nameRes > 0) stringResource(item.values[index].nameRes) else item.values[index].filterId, maxLines = 1, color = textColor, style = MaterialTheme.typography.bodySmall) }
                                        }
                                    }
                                }
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Spacer(Modifier.weight(0.3f))
                            Button(onClick = {
                                appIOScope.launch {
                                    upsert(subPrefs) {
                                        it.tagsSel = appAttribs.feedTagSet.toRealmSet()
                                        it.queueSelIds = vm.queueIds.toRealmSet()
                                        it.langsSel = appAttribs.langSet.toRealmSet()
                                        it.feedsFilteredInc()
                                    }
                                }
                                selectNone = true
                                reset++
                                onFilterChanged(setOf(""))
                            }) { Text(stringResource(R.string.reset)) }
                            Spacer(Modifier.weight(0.4f))
                            Button(onClick = { onDismiss() }) { Text(stringResource(R.string.close)) }
                            Spacer(Modifier.weight(0.3f))
                        }
                    }
                }
            }
        }

        @Composable
        fun CreateVolume(parent: Volume?, onDismiss: () -> Unit) {
            CommonPopupCard(onDismiss = { onDismiss() }) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(stringResource(R.string.rename_feed), color = textColor, style = MaterialTheme.typography.bodyLarge)
                    val name = rememberTextFieldState(initialText = "")
                    TextField(state = name, lineLimits = TextFieldLineLimits.SingleLine, modifier = Modifier.trackAsTextField(), label = { Text(stringResource(R.string.new_name)) })
                    Row {
                        Button({ onDismiss() }) { Text(stringResource(R.string.cancel_label)) }
                        Spacer(Modifier.weight(1f))
                        Button({
                            val v = Volume()
                            v.id = getEntityId()
                            appIOScope.launch {
                                upsert(v) {
                                    it.name = name.text.toString()
                                    it.parentId = parent?.id ?: -1L
                                }
                            }
                            onDismiss()
                        }) { Text(stringResource(R.string.confirm_label)) }
                    }
                }
            }
        }

        @Composable
        fun ReceiveContentDialog() {
            val tcpPort = remember(appAttribs.transceivePort) { TextFieldState(appAttribs.transceivePort.toString()) }
            val udpPort = remember(appAttribs.udpPort) { TextFieldState(appAttribs.udpPort.toString()) }
            val ip = remember { getLocalIpAddress() }
            var contentType by remember { mutableStateOf(ContentType.Feed) }
            var receiver by remember { mutableStateOf<Receiver?>(null) }
            var receiveJob by remember { mutableStateOf<Job?>(null) }
            var broadcastJob by remember { mutableStateOf<Job?>(null) }

            fun onDismiss() {
                broadcastJob?.cancel()
                broadcastJob = null
                receiver?.stop()
                receiveJob?.cancel()
                showReceiverDialog = false
            }
            AlertDialog(modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.tertiary, MaterialTheme.shapes.extraLarge), onDismissRequest = {  },
                title = { Text(stringResource(R.string.receive_contents), style = CustomTextStyles.titleCustom) },
                text = {
                    Column {
                        Text(appAttribs.name + " at: " + (ip ?: "address unknown"))
                        if (receiveJob == null) {
                            Text(stringResource(R.string.ports_sum), style = MaterialTheme.typography.labelSmall)
                            Row(modifier = Modifier.fillMaxWidth().padding(5.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                TextField(state = udpPort, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), label = { Text(stringResource(R.string.broadcast_port)) }, lineLimits = TextFieldLineLimits.SingleLine, modifier = Modifier.trackAsTextField().weight(1f))
                                TextField(state = tcpPort, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), label = { Text(stringResource(R.string.port_label)) }, lineLimits = TextFieldLineLimits.SingleLine, modifier = Modifier.trackAsTextField().weight(1f))
                            }
                        } else Text("Receiving at port ${tcpPort.text}")
                        if (receiveJob == null) Row {
                            Text(stringResource(R.string.content_type), modifier = Modifier.padding(end = 5.dp))
                            Spinner(ContentType.entries.map { it.name }, ContentType.Feed.name) { index -> contentType = ContentType.entries.toTypedArray()[index] }
                        } else Text("Receiving: ${contentType.name}")
                    }
                    CommonToast(onDismiss = { })
                },
                confirmButton = {
                    TextButton(enabled = receiveJob == null && !ip.isNullOrBlank(), onClick = {
                        val tp = tcpPort.text.toString().toIntOrNull()
                        val up = udpPort.text.toString().toIntOrNull()
                        if (tp == null || up == null) return@TextButton
                        if (Build.VERSION.SDK_INT >= 37) {
                            val granted = ContextCompat.checkSelfPermission(context, "android.permission.ACCESS_LOCAL_NETWORK") == PackageManager.PERMISSION_GRANTED
                            if (!granted) {
                                Logt(TAG, "ACCESS_LOCAL_NETWORK permission is required.")
                                return@TextButton
                            }
                        }
                        broadcastJob = scope.launch { broadcastPresence(up, tp) }
                        appIOScope.launch {
                            upsert(appAttribs) {
                                if (up != it.udpPort) it.udpPort = up
                                if (tp != it.transceivePort) it.transceivePort = tp
                            }
                        }
                        receiver = when (contentType) {
                            ContentType.Feed -> FeedReceiver(tp, vm.curVolume?.id ?: -1L)
                            ContentType.Catalog -> CatalogReceiver(tp) { onDismiss() }
                            ContentType.Episodes -> EpisodesReceiver(tp) { onDismiss() }
                        }
                        receiveJob = scope.launch(Dispatchers.IO) { receiver!!.start() }
                    }) { Text(stringResource(R.string.start)) }
                },
                dismissButton = { TextButton(onClick = { onDismiss() }) { Text(stringResource(R.string.stop)) } }
            )
        }

        if (showReceiverDialog) ReceiveContentDialog()
//        if (showSendCatalogDialog) SendToDevice(onDismiss = { showSendCatalogDialog = false}) { host, port -> sendCatalog(host, port) { showSendCatalogDialog =  false } }
        if (showFilterDialog) FilterDialog(FeedFilter(subPrefs.feedsFilter)) { showFilterDialog = false }
        if (showSortDialog) SortDialog { showSortDialog = false }
        if (showNewSynthetic) CommonPopupCard(onDismiss = { showNewSynthetic = false }) { AmendSyntheticFeed(volume = vm.curVolume, onDismiss = { showNewSynthetic = false }) {} }
        if (showNewVolume) CreateVolume(parent = vm.curVolume) { showNewVolume = false }

        @SuppressLint("LocalContextResourcesRead")
        fun saveSelectedFeeds(cbBlock: (Feed)->Unit) {
            appIOScope.launch { realm.write { for (f_ in feedsSelected) findLatest(f_)?.let { cbBlock(it) } } }
            val numItems = feedsSelected.size
            Logt(TAG, context.resources.getQuantityString(R.plurals.updated_feeds_batch_label, numItems, numItems))
        }

        @Composable
        fun SetToVolumeDialog(onDismiss: () -> Unit) {
            CommonPopupCard(onDismiss = { onDismiss() }) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    var selectedOption by remember {mutableStateOf("")}
                    val custom = "Custom"
                    val none = "None"
                    var selected by remember {mutableStateOf(if (selectedOption == none) none else custom)}
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = none == selected,
                            onCheckedChange = {
                                selected = none
                                saveSelectedFeeds { it: Feed -> it.volumeId = -1L }
                                onDismiss()
                            })
                        Text(none)
                        Spacer(Modifier.width(50.dp))
                        Checkbox(checked = custom == selected, onCheckedChange = { selected = custom })
                        Text(custom)
                    }
                    if (selected == custom) {
                        Logd(TAG) { "volumes: ${volumes.size}" }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            for (index in volumes.indices) {
                                FilterChip(label = { Text(volumes[index].name) }, selected = false, onClick = { saveSelectedFeeds { it: Feed -> it.volumeId = volumes[index].id }; onDismiss() })
                            }
                        }
                    }
                }
            }
        }

        @Composable
        fun SetAssociateQueueDialog(onDismiss: () -> Unit) {
            CommonPopupCard(onDismiss = { onDismiss() }) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    var selectedOption by remember {mutableStateOf("")}
                    val custom = "Custom"
                    val none = "None"
                    var selected by remember {mutableStateOf(if (selectedOption == none) none else custom)}
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = none == selected,
                            onCheckedChange = {
                                selected = none
                                saveSelectedFeeds { it: Feed ->
                                    it.queue = null
                                    it.autoDownload = false
                                    it.autoEnqueue = false
                                }
                                onDismiss()
                            })
                        Text(none)
                        Spacer(Modifier.width(50.dp))
                        Checkbox(checked = custom == selected, onCheckedChange = { selected = custom })
                        Text(custom)
                    }
                    if (selected == custom) {
                        Logd(TAG) { "queues: ${queuesLive.size}" }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            for (index in queuesLive.indices) {
                                FilterChip(label = { Text(queuesLive[index].name) }, selected = false, onClick = { saveSelectedFeeds { it: Feed -> it.queue = queuesLive[index] }; onDismiss() })
                            }
                        }
                    }
                }
            }
        }

        @Composable
        fun ChooseRatingDialog(selected: List<Feed>, onDismiss: () -> Unit) {
            CommonPopupCard(onDismiss = onDismiss) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    for (rating in Rating.entries.reversed()) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp).clickable {
                            appIOScope.launch { realm.write { for (f_ in selected) findLatest(f_)?.let { it.rating = rating.code } } }; onDismiss()
                        }) {
                            Icon(imageVector = ImageVector.vectorResource(id = rating.res), "")
                            Text(rating.name, Modifier.padding(start = 4.dp))
                        }
                    }
                }
            }
        }

        @Composable
        fun VolumeOptionsMenu(onDismiss: ()->Unit) {
            CommonPopupCard(onDismiss = onDismiss) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(stringResource(id = R.string.volume_operations), style = MaterialTheme.typography.titleLarge)
                    feedsOptionsMap.entries.forEachIndexed { _, entry -> if (entry.key != "ParentVolume") entry.value() }
                    HorizontalDivider(modifier = Modifier.fillMaxWidth().padding(top = 5.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp).clickable { showEditVolume = true }) {
                        Icon(imageVector = Icons.Filled.Edit, "edit volume")
                        Text(stringResource(id = R.string.edit_volume)) }
                    if (volumeToOperate != null && volumeToOperate!!.id >= 0L) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp).clickable {
                        confirm(title = context.getString(R.string.remove_volume) + "?", message = context.getString(R.string.remove_volume_msg) + "\n" + volumeToOperate?.name, confirmRes = R.string.confirm_label, cancelRes = R.string.cancel_label,
                            onConfirm = {
                                Logd(TAG) { "removing volume: ${volumeToOperate?.name}" }
                                appIOScope.launch {
                                    feedOperationText = "Processing"
                                    deleteVolumeTree(volumeToOperate!!)
                                    feedOperationText = ""
                                    onDismiss()
                                }
                            })
                    }) {
                        Icon(imageVector = Icons.Filled.Delete, "remove volume")
                        Text(stringResource(id = R.string.remove_volume)) }
                    if (volumeToOperate?.isLocal == true) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp).clickable {
                        confirm(title = context.getString(R.string.reconnect_local_folder) + "?", message = volumeToOperate?.name + "\n" + context.getString(R.string.reconnect_local_folder_warning), confirmRes = R.string.confirm_label, cancelRes = R.string.cancel_label,
                            onConfirm = { try { connectLocalFolderLauncher.launch(null) } catch (e: ActivityNotFoundException) { Logs(TAG, e, "No activity found. Should never happen...") } })
                    }) {
                        Icon(imageVector = ImageVector.vectorResource(id = R.drawable.rounded_books_movies_and_music_24), "reconnect folder", modifier = Modifier.size(24.dp))
                        Text(stringResource(id = R.string.reconnect_local_folder)) }
                }
            }
        }
        if (volumeToOperate != null) VolumeOptionsMenu { volumeToOperate = null }

        if (showToDeviceDialog) SendToDevice(onDismiss = { showToDeviceDialog = false }) { host, port, remove, note ->
            appIOScope.launch {
                var i = 0
                val num = feedsSelected.size
                for (feed in feedsSelected) {
                    if (feed.isSynthetic()) {
                        Logt(TAG, "Synthetic feed can not be transferred, ignored.")
                        continue
                    }
                    sendFeed(host, port, feed.id) {
                        if (remove) appIOScope.launch { deleteFeed(feed.id) }
                        else if (note.isNotBlank()) {
                            appIOScope.launch {
                                upsert(feed) {
                                    if (it.comment.isNotBlank()) it.comment += "\n"
                                    it.comment += fullDateTimeString() + "\n$note"
                                }
                            }
                        }
                    }
                    Logt(TAG, "feeds transferred ${++i} / $num, waiting 5 seconds to do next")
                    delay(10000.milliseconds)
                }
                showToDeviceDialog = false
            }
        }

        if (showRemoveFeedDialog) RemoveFeedDialog(feedsSelected, onDismiss = {showRemoveFeedDialog = false}) {}

        if (showChooseRatingDialog) ChooseRatingDialog(feedsSelected) { showChooseRatingDialog = false }
        if (showAssociateDialog) SetAssociateQueueDialog {showAssociateDialog = false}
        if (showToVolumeDialog) SetToVolumeDialog {showToVolumeDialog = false}
        if (showTagsSettingDialog) TagSettingDialog(TagType.Feed, setOf(), multiples = true, { showTagsSettingDialog = false } ) { tags ->
            appIOScope.launch { realm.write { for (f_ in feedsSelected) findLatest(f_)?.tags?.addAll(tags) } }
        }
        @Composable
        fun EditVolume(volume: Volume, onDismiss: () -> Unit) {
            CommonPopupCard(onDismiss = { onDismiss() }) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(stringResource(R.string.rename_feed), color = textColor, style = MaterialTheme.typography.bodyLarge)
                    val name = rememberTextFieldState(initialText = volume.name)
                    TextField(state = name, lineLimits = TextFieldLineLimits.SingleLine, modifier = Modifier.trackAsTextField(), label = { Text(stringResource(R.string.rename)) })
                    var parent by remember { mutableStateOf<Volume?>(null) }
                    val custom = "Custom"
                    val none = "None"
                    var selected by remember { mutableStateOf(none) }
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = none == selected, onCheckedChange = { selected = none; parent = null })
                        Text(none)
                        Spacer(Modifier.width(50.dp))
                        if (volumes.size > 1) {
                            Checkbox(checked = custom == selected, onCheckedChange = { selected = custom })
                            Text(custom)
                        }
                    }
                    if (selected == custom) {
                        Logd(TAG) { "volumes: ${volumes.size}" }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            for (index in volumes.indices) if (volumes[index].id != volume.id) FilterChip(onClick = { parent = volumes[index] }, label = { Text(volumes[index].name) }, selected = parent == volumes[index], border = filterChipBorder(parent == volumes[index]))
                        }
                    }
                    Row {
                        Button({ onDismiss() }) { Text(stringResource(R.string.cancel_label)) }
                        Spacer(Modifier.weight(1f))
                        Button({
                            appIOScope.launch {
                                upsert(volume) {
                                    it.name = name.text.toString()
                                    it.parentId = parent?.id ?: -1L
                                }
                            }
                            onDismiss()
                        }) { Text(stringResource(R.string.confirm_label)) }
                    }
                }
            }
        }
        if (showEditVolume) EditVolume(volumeToOperate!!) { showEditVolume = false }
    }

    OpenDialogs()

    Scaffold(topBar = { TopBar() }) { innerPadding ->
        var selectedSize by remember { mutableIntStateOf(0) }
        var longPressIndex by remember { mutableIntStateOf(-1) }
        var refreshing by remember { mutableStateOf(false)}

        PullToRefreshBox(modifier = Modifier.padding(innerPadding).fillMaxSize().background(MaterialTheme.colorScheme.surface), isRefreshing = refreshing, indicator = {}, onRefresh = {
            refreshing = true
            confirm(title = context.getString(R.string.feed_refresh_title) + "?", message = "", confirmRes = R.string.confirm_label, cancelRes = R.string.cancel_label,
                onConfirm = {
                    if (vm.curVolume == null) {
                        feedOperationText = getAppContext().getString(R.string.requesting)
                        checkAndScheduleUpdateTaskOnce(replace = true, force = true)
                    } else runOnce(vm.curVolume!!.allFeeds, doItWanyway = vm.curVolume!!.isNormal)
                })
            refreshing = false
        }) {
            if (subPrefs.prefFeedGridLayout) {
                LazyVerticalGrid(state = rememberLazyGridState(), columns = GridCells.Adaptive(80.dp), modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(start = 12.dp, top = 16.dp, end = 12.dp, bottom = 16.dp)) {
                    if (feedIdsToUse.isEmpty() && !vm.showAllFeeds && volumes.isNotEmpty()) items(volumes, key = { it.id}) { volume ->
                        Column(Modifier.background(MaterialTheme.colorScheme.surface).combinedClickable(onClick = { vm.curVolume = volume},
                                onLongClick = {
                                    feedsSelected.clear()
                                    feedsSelected.addAll(volume.allFeeds)
                                    volumeToOperate = volume
                                })) {
                            Icon(imageVector = ImageVector.vectorResource(R.drawable.rounded_books_movies_and_music_24), tint = buttonColor, contentDescription = null, modifier = Modifier.fillMaxWidth())
                            val childrenCount = remember(volume.id) { volume.directChildrenCount }
                            Text("${volume.name}: $childrenCount", color = textColor, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    items(feedList, key = { it.id}) { feed ->
                        var isSelected by remember(selectMode, selectedSize, feed.id) { mutableStateOf(selectMode && feed in feedsSelected) }
                        fun toggleSelected() {
                            isSelected = !isSelected
                            if (isSelected) feedsSelected.add(feed)
                            else feedsSelected.remove(feed)
                        }
                        Column(Modifier.background(if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface).combinedClickable(
                            onClick = {
                                Logd(TAG) { "clicked: ${feed.title}" }
                                if (!feed.isBuilding) {
                                    if (selectMode) toggleSelected()
                                    else navTo(FeedDetails(feedId = feed.id))
                                } },
                            onLongClick = {
                                if (!feed.isBuilding) {
                                    selectMode = !selectMode
                                    isSelected = selectMode
                                    feedsSelected.clear()
                                    if (selectMode) {
                                        val index = feedList.indexOfFirst { it.id == feed.id }
                                        feedsSelected.add(feed)
                                        longPressIndex = index
                                    } else {
                                        selectedSize = 0
                                        longPressIndex = -1
                                    }
                                }
                                Logd(TAG) { "long clicked: ${feed.title}" }
                            })) {
                            Box(Modifier.fillMaxSize()) {
                                AsyncImage(model = ImageRequest.Builder(context).data(feed.images.firstOrNull()?.href).memoryCachePolicy(CachePolicy.ENABLED).build(), placeholder = painterResource(R.drawable.ic_launcher_foreground), error = painterResource(R.drawable.ic_launcher_foreground), imageLoader = imageLoader, contentDescription = "coverImage", colorFilter = if (!feed.inNormalVolume) ColorFilter.tint(color = Color.Gray.copy(alpha = 0.5f), blendMode = BlendMode.SrcAtop) else null, modifier = Modifier.fillMaxWidth().aspectRatio(1f))
                                val measureString = remember(feed.episodesCount) { formatWithGrouping(feed.episodesCount.toLong()) }
                                if (measureString.isNotBlank()) Text(measureString, color = buttonAltColor, modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow.copy(0.8f)).align(Alignment.TopEnd))
                                if (feed.rating != Rating.UNRATED.code) Icon(imageVector = ImageVector.vectorResource(Rating.fromCode(feed.rating).res), tint = buttonColor, contentDescription = "rating", modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow.copy(0.8f)).align(Alignment.BottomStart))
                                if (feed.lastUpdateFailed) Icon(imageVector = ImageVector.vectorResource(R.drawable.ic_error), tint = Color.Red, contentDescription = "error", modifier = Modifier.background(Color.Gray).align(Alignment.BottomEnd))
                            }
                            Text(feed.title ?: "No title", color = textColor, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            } else {
                val listState = rememberLazyListState()
                DisposableEffect(LocalLifecycleOwner.current) {
                    onDispose {
                        val index = listState.firstVisibleItemIndex
                        val offset = listState.firstVisibleItemScrollOffset
                        Logd(TAG) { "DisposableEffect onDispose save positions: $index $offset" }
                        appIOScope.launch {
                            upsert(subPrefs) {
                                it.positionIndex = index
                                it.positionOffset = offset
                            }
                        }
                    }
                }
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(start = 5.dp, end = 5.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (feedIdsToUse.isEmpty() && !vm.showAllFeeds && volumes.isNotEmpty()) items(volumes, key = { v -> v.id}) { volume ->
//                        Logd(TAG) { "Volume: ${volume.name} ${volume.id}" }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.combinedClickable(
                            onClick = { vm.curVolume = volume },
                            onLongClick = {
                                feedsSelected.clear()
                                feedsSelected.addAll(volume.allFeeds)
                                volumeToOperate = volume
                            })) {
                            Icon(imageVector = ImageVector.vectorResource(R.drawable.rounded_books_movies_and_music_24), tint = buttonColor, contentDescription = null, modifier = Modifier.width(50.dp).height(50.dp))
                            val childrenCount = remember(volume.id) { volume.directChildrenCount }
                            Text("${volume.name}: $childrenCount", color = textColor, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f).fillMaxHeight().wrapContentHeight(Alignment.CenterVertically))
                        }
                    }
                    items(feedList, key = { feed -> feed.id}) { feed_ ->
                        val feed by rememberUpdatedState(feed_)
                        var isSelected by remember(key1 = selectMode, key2 = selectedSize) { mutableStateOf(selectMode && feed in feedsSelected) }
                        fun toggleSelected() {
                            isSelected = !isSelected
                            if (isSelected) feedsSelected.add(feed)
                            else feedsSelected.remove(feed)
                            Logd(TAG) { "toggleSelected: selected: ${feedsSelected.size}" }
                        }
                        val imageSize = 60
                        Row(Modifier.height(imageSize.dp).background(if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)) {
                            Box(modifier = Modifier.size(imageSize.dp)) {
                                AsyncImage(model = ImageRequest.Builder(context).data(feed.images.firstOrNull()?.href).memoryCachePolicy(CachePolicy.ENABLED).build(), imageLoader = imageLoader, placeholder = painterResource(R.drawable.ic_launcher_foreground), error = painterResource(R.drawable.ic_launcher_foreground), contentDescription = "imgvCover",
                                    colorFilter = if (!feed.inNormalVolume) ColorFilter.tint(color = Color.Gray.copy(alpha = 0.5f), blendMode = BlendMode.SrcAtop) else null,
                                    modifier = Modifier.fillMaxSize().clickable {
                                        Logd(TAG) { "icon clicked!" }
                                        if (!feed.isBuilding) {
                                            if (selectMode) toggleSelected()
                                            else navTo(FeedDetails(feedId = feed.id, modeName = FeedScreenMode.Info.name))
                                        }
                                    })
                                if (feed.rating != Rating.UNRATED.code) Icon(imageVector = ImageVector.vectorResource(Rating.fromCode(feed.rating).res), tint = buttonColor, contentDescription = "rating", modifier = Modifier.size((imageSize/4).dp).align(Alignment.BottomStart).background(MaterialTheme.colorScheme.surfaceContainerLow.copy(0.8f)))
                            }
                            Box(Modifier.weight(1f).fillMaxHeight().padding(start = 10.dp).combinedClickable(onClick = {
                                if (!feed.isBuilding) {
                                    if (selectMode) toggleSelected()
                                    else navTo(FeedDetails(feedId = feed.id))
                                }
                            }, onLongClick = {
                                if (!feed.isBuilding) {
                                    selectMode = !selectMode
                                    isSelected = selectMode
                                    feedsSelected.clear()
                                    if (selectMode) {
                                        feedsSelected.add(feed)
                                        val index = feedList.indexOfFirst { it.id == feed.id }
                                        longPressIndex = index
                                    } else {
                                        selectedSize = 0
                                        longPressIndex = -1
                                    }
                                }
                            })) {
                                Text(feed.title ?: "No title", color = textColor, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold), modifier = Modifier.align(Alignment.TopStart))
                                Row(modifier = Modifier.align(Alignment.BottomStart)) {
                                    if (feed.hasVideoMedia) Icon(imageVector = ImageVector.vectorResource(R.drawable.ic_videocam), tint = textColor, contentDescription = "hasVideo", modifier = Modifier.size(16.dp))
                                    if (feed.comment.isNotBlank()) Icon(imageVector = ImageVector.vectorResource(R.drawable.baseline_comment_24), tint = textColor, contentDescription = "comment", modifier = Modifier.size(16.dp))
                                    if (feed.tags.isNotEmpty()) Icon(imageVector = ImageVector.vectorResource(R.drawable.ic_tag), tint = textColor, contentDescription = "tags", modifier = Modifier.size(16.dp))
                                    if (feed.autoDownload || feed.autoEnqueue) Icon(imageVector = ImageVector.vectorResource(R.drawable.outline_automation_24), tint = textColor, contentDescription = "tags", modifier = Modifier.size(16.dp))
                                    if (feed.scoreCount > 0) {
                                        Spacer(Modifier.width(5.dp))
                                        val scoreText = remember(feed.score, feed.scoreCount) { (feed.score).toString() + "(" + feed.scoreCount + ")" }
                                        Text(scoreText, style = MaterialTheme.typography.bodyMedium)
                                    }
                                    //                                    Logd(TAG) { "episodesCount: ${feed.id} ${feed.episodesCount} ${feed.totleDuration}" }
                                    Spacer(Modifier.width(5.dp))
                                    val measureString = remember(feed.episodesCount, feed.totleDuration) { formatWithGrouping(feed.episodesCount.toLong()) + " : " + durationInHours(feed.totleDuration/1000, false) }
                                    Text(measureString, color = textColor, style = MaterialTheme.typography.bodyMedium)
                                    Spacer(modifier = Modifier.weight(1f))
                                    Text(feed.sortInfo, color = textColor, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            if (feed.lastUpdateFailed) Icon(imageVector = ImageVector.vectorResource(R.drawable.ic_error), tint = Color.Red, contentDescription = "error")
                        }
                    }
                }
            }
            if (selectMode) {
                Row(modifier = Modifier.align(Alignment.TopEnd).background(MaterialTheme.colorScheme.surfaceContainerLow), horizontalArrangement = Arrangement.spacedBy(15.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(imageVector = ImageVector.vectorResource(R.drawable.baseline_arrow_upward_24), tint = buttonColor, contentDescription = null, modifier = Modifier.padding(start = 10.dp).width(35.dp).height(35.dp).clickable {
                        feedsSelected.clear()
                        for (i in 0..longPressIndex) feedsSelected.add(feedList[i])
                        selectedSize = feedsSelected.size
                        Logd(TAG) { "selectedIds: ${feedsSelected.size}" }
                    })
                    Icon(imageVector = ImageVector.vectorResource(R.drawable.baseline_arrow_downward_24), tint = buttonColor, contentDescription = null, modifier = Modifier.width(35.dp).height(35.dp).clickable {
                        feedsSelected.clear()
                        for (i in longPressIndex..<feedList.size) feedsSelected.add(feedList[i])
                        selectedSize = feedsSelected.size
                        Logd(TAG) { "selectedIds: ${feedsSelected.size}" }
                    })
                    var selectAllRes by remember { mutableIntStateOf(R.drawable.ic_select_all) }
                    Icon(imageVector = ImageVector.vectorResource(selectAllRes), tint = buttonColor, contentDescription = null, modifier = Modifier.width(35.dp).height(35.dp).clickable {
                        if (selectedSize != feedList.size) {
                            feedsSelected.clear()
                            feedsSelected.addAll(feedList)
                            selectAllRes = R.drawable.ic_select_none
                        } else {
                            feedsSelected.clear()
                            longPressIndex = -1
                            selectAllRes = R.drawable.ic_select_all
                        }
                        selectedSize = feedsSelected.size
                        Logd(TAG) { "selectedIds: ${feedsSelected.size}" }
                    })
                    @Composable
                    fun FeedsSpeedDial(selected: List<Feed>, modifier: Modifier = Modifier) {
                        val bgColor = MaterialTheme.colorScheme.surfaceContainerLow
                        val fgColor = remember { complementaryColorOf(bgColor) }
                        if (isFeedsOptionsExpanded) CommonPopupCard(onDismiss = { isFeedsOptionsExpanded = false }) {
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { feedsOptionsMap.entries.forEachIndexed { _, entry -> entry.value() } }
                        }
                        FloatingActionButton(containerColor = bgColor, contentColor = fgColor, onClick = { isFeedsOptionsExpanded = !isFeedsOptionsExpanded }) { Icon(Icons.Filled.Menu, "Menu") }
                    }
                    FeedsSpeedDial(feedsSelected, modifier = Modifier.padding(start = 16.dp))
                }
            }
        }
    }
}

enum class FeedSortIndex(val code: Int, val res: Int) {
    Feed(0, R.string.feed),
    Date(1, R.string.date),
    Time(2, R.string.time),
    Count(3, R.string.count);
}

enum class FeedPropertySortIndex(val code: Int, val res: Int) {
    Title(0, R.string.title),
    Author(1, R.string.author),
    Rating(2, R.string.rating_label),
    Score(3, R.string.score),
    ScoreCount(4, R.string.score_count),
    Updated(5, R.string.update),
    FullUpdate(6, R.string.full_update),
    Commented(7, R.string.commented),
    Visited(8, R.string.visit),
    PlayedFrom(9, R.string.played_from),
    TotleDuration(10, R.string.total_duration),
}

enum class FeedDateSortIndex(val code: Int, val res: Int) {
    Publish(0, R.string.publish_date),
    Downloaded(1, R.string.downloaded_label),
    Played(2, R.string.played),
    Commented(3, R.string.commented),
    Rated(4, R.string.rating_label),
}

enum class FeedTimeSortIndex(val code: Int, val res: Int) {
    Total(0, R.string.total_duration),
    Min(1, R.string.min_duration),
    Max(2, R.string.max_duration),
    Average(3, R.string.average_duration);
}
