package ac.mdiq.podcini.ui.compose

import ac.mdiq.podcini.PodciniApp.Companion.appIOScope
import ac.mdiq.podcini.R
import ac.mdiq.podcini.playback.actQueueFlow
import ac.mdiq.podcini.playback.theatres
import ac.mdiq.podcini.shared.Accessibility
import ac.mdiq.podcini.shared.getEntityId
import ac.mdiq.podcini.shared.nowInMillis
import ac.mdiq.podcini.sourcing.clientByEpisode
import ac.mdiq.podcini.sourcing.download.DownloadStatus
import ac.mdiq.podcini.sourcing.download.Downloader.Companion.downloadStatesFlow
import ac.mdiq.podcini.sourcing.download.EpisodeDLManager
import ac.mdiq.podcini.storage.database.addRemoteToMiscSyndicate
import ac.mdiq.podcini.storage.database.addToAssQueue
import ac.mdiq.podcini.storage.database.addToQueue
import ac.mdiq.podcini.storage.database.deleteEpisodesWarnLocalRepeat
import ac.mdiq.podcini.storage.database.inQueueEpisodeIdSet
import ac.mdiq.podcini.storage.database.realm
import ac.mdiq.podcini.storage.database.smartRemoveFromQueues
import ac.mdiq.podcini.storage.database.upsert
import ac.mdiq.podcini.storage.model.Episode
import ac.mdiq.podcini.storage.model.Feed
import ac.mdiq.podcini.storage.model.PlayQueue
import ac.mdiq.podcini.storage.specs.EpisodeState
import ac.mdiq.podcini.storage.specs.MediaType
import ac.mdiq.podcini.storage.specs.Rating
import ac.mdiq.podcini.storage.utils.durationStringFull
import ac.mdiq.podcini.ui.actions.ActionButton
import ac.mdiq.podcini.ui.actions.ButtonTypes
import ac.mdiq.podcini.ui.actions.EpisodeAction
import ac.mdiq.podcini.ui.actions.NoAction
import ac.mdiq.podcini.ui.actions.SwipeActions
import ac.mdiq.podcini.ui.screens.FeedDetails
import ac.mdiq.podcini.ui.screens.FeedScreenMode
import ac.mdiq.podcini.ui.screens.handleBackSubScreens
import ac.mdiq.podcini.ui.screens.navTo
import ac.mdiq.podcini.utils.EventFlow
import ac.mdiq.podcini.utils.FlowEvent
import ac.mdiq.podcini.utils.Logd
import ac.mdiq.podcini.utils.NetworkUtils.imageLoader
import ac.mdiq.podcini.utils.NetworkUtils.mobileAllowEpisodeDownload
import ac.mdiq.podcini.utils.NetworkUtils.networkMonitor
import ac.mdiq.podcini.utils.formatDateTimeFlex
import ac.mdiq.podcini.utils.formatLargeInteger
import ac.mdiq.podcini.utils.formatShortFileSize
import ac.mdiq.podcini.utils.stripDateTimeLines
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val TAG = "EpisodesVM"

var showSwipeActionsDialog by mutableStateOf(false)

@Composable
fun InforBar(swipeActions: SwipeActions?, content: @Composable (RowScope.()->Unit)) {
    Row {
        if (swipeActions != null) {
            Icon(imageVector = ImageVector.vectorResource(swipeActions.left.iconRes), tint = buttonColor, contentDescription = "left_action_icon", modifier = Modifier.width(24.dp).height(24.dp).clickable { showSwipeActionsDialog = true })
            Icon(imageVector = ImageVector.vectorResource(R.drawable.baseline_arrow_left_alt_24), tint = textColor, contentDescription = "left_arrow", modifier = Modifier.width(24.dp).height(24.dp))
        }
        Spacer(modifier = Modifier.weight(1f))
        content()
        Spacer(modifier = Modifier.weight(1f))
        if (swipeActions != null) {
            Icon(imageVector = ImageVector.vectorResource(R.drawable.baseline_arrow_right_alt_24), tint = textColor, contentDescription = "right_arrow", modifier = Modifier.width(24.dp).height(24.dp))
            Icon(imageVector = ImageVector.vectorResource(swipeActions.right.iconRes), tint = buttonColor, contentDescription = "right_action_icon", modifier = Modifier.width(24.dp).height(24.dp).clickable { showSwipeActionsDialog = true })
        }
    }
}

enum class LayoutMode(val code: Int) {
    Normal(0), WideImage(1), FeedTitle(2);
}

enum class StatusRowMode {
    Normal, Comment, Tags, Todos;
}

@Composable
fun EpisodeLazyColumn(episodes: List<Episode>, feed: Feed? = null, isExternal: Boolean = false, curQueue: PlayQueue? = null,
                      lazyListState: LazyListState = rememberLazyListState(), scrollToOnStart: Int = -1,
                      layoutMode: Int = LayoutMode.Normal.code,
                      showCoverImage: Boolean = true, forceFeedImage: Boolean = false,
                      statusRowMode: StatusRowMode = StatusRowMode.Normal,
                      swipeActions: SwipeActions? = null,
                      refreshCB: (()->Unit)? = null, selectModeCB: ((Boolean)->Unit)? = null,
                      showActionButtons: Boolean = true, preferSingleAction: Boolean = false,
                      actionButtonType: ButtonTypes? = null, actionButtonCB: ((Episode, ButtonTypes)->Unit)? = null) {

    var selectMode by remember { mutableStateOf(false) }
    val selected = remember { mutableStateListOf<Episode>() }
    val scope = rememberCoroutineScope()
    var longPressIndex by remember { mutableIntStateOf(-1) }
    val context by rememberUpdatedState(LocalContext.current)
    val localTime = remember { nowInMillis() }

    fun multiSelectCB(index: Int, aboveOrBelow: Int): List<Episode> {
        return when (aboveOrBelow) {
            0 -> episodes
            -1 -> if (index < episodes.size) episodes.subList(0, index+1) else episodes
            1 -> if (index < episodes.size) episodes.subList(index, episodes.size) else episodes
            else -> listOf()
        }
    }

    var leftSwipeCB: ((Episode)->Unit)? = null
    var rightSwipeCB: ((Episode)->Unit)? = null
    val leftActionState = remember { mutableStateOf<EpisodeAction>(NoAction()) }
    val rightActionState = remember { mutableStateOf<EpisodeAction>(NoAction()) }
    if (swipeActions != null) {
        leftActionState.value = swipeActions.left
        rightActionState.value = swipeActions.right
        leftSwipeCB = {
            if (leftActionState.value is NoAction) showSwipeActionsDialog = true
            else leftActionState.value.performAction(it)
        }
        rightSwipeCB = {
            if (rightActionState.value is NoAction) showSwipeActionsDialog = true
            else rightActionState.value.performAction(it)
        }
        if (showSwipeActionsDialog) swipeActions.SwipeActionsSettingDialog(onDismiss = { showSwipeActionsDialog = false })
    }

    var showChooseRatingDialog by remember { mutableStateOf(false) }
    var showAddCommentDialog by remember { mutableStateOf(false) }
    var showEditTagsDialog by remember { mutableStateOf(false) }
    var showIgnoreDialog by remember { mutableStateOf(false) }
    var futureState by remember { mutableStateOf(EpisodeState.UNSPECIFIED) }
    var showPlayStateDialog by remember { mutableStateOf(false) }
    var showPutToQueueDialog by remember { mutableStateOf(false) }
    var showShelveDialog by remember { mutableStateOf(false) }
    var showMulticastDialog by remember { mutableStateOf(false) }
    var showEraseDialog by remember { mutableStateOf(false) }
    var showDeleteCaptionsDialog by remember { mutableStateOf(false) }
    val clientEpisodes = remember { mutableListOf<Episode>() }
    var showAddEpisodesDialog by remember { mutableStateOf(false) }

    @Composable
    fun OpenDialogs() {
        if (showAddEpisodesDialog) ConfirmAddToFeed(onDismiss = { showAddEpisodesDialog = false }) { toFeed->
            val existing = toFeed.episodes
            for (episode in clientEpisodes) {
                if (existing.firstOrNull { it.identifyingValue == episode.identifyingValue } != null) continue
                Logd(TAG) { "addToFeed adding new episode: ${episode.title}" }
                episode.id = getEntityId()
                episode.feedId = toFeed.id
                appIOScope.launch { upsert(episode) {} }
            }
            EventFlow.postStickyEvent(FlowEvent.FeedUpdatingEvent(false))
        }
        if (showChooseRatingDialog) ChooseRatingDialog(selected) { showChooseRatingDialog = false }
        if (showAddCommentDialog) {
            val editCommentText = rememberTextFieldState(initialText = "")
            CommentEditingDialog(textState = editCommentText, autoSave = false, onDismiss = { showAddCommentDialog = false },
                onSave = { for (e in selected) upsert(e) { it.addComment(editCommentText.text.toString()) } })
        }
        if (showEditTagsDialog) TagSettingDialog(TagType.Episode, setOf(), multiples = true, onDismiss = { showEditTagsDialog = false }) { tags ->
            appIOScope.launch { for (e in selected) upsert(e) { it.tags.addAll(tags) }  }
        }
        if (showPlayStateDialog) PlayStateDialog(selected, onDismiss = { showPlayStateDialog = false }, futureCB = { futureState = it }, ignoreCB = { showIgnoreDialog = true })
        if (showPutToQueueDialog) PutToQueueDialog(selected) { showPutToQueueDialog = false }
        if (showShelveDialog) ShelveDialog(selected) { showShelveDialog = false }
        if (showMulticastDialog) MulticastDialog(selected) { showMulticastDialog = false }

        if (showEraseDialog && feed != null) EraseEpisodesDialog(selected, feed, onDismiss = { showEraseDialog = false })
        if (showDeleteCaptionsDialog) DeleteCaptionsDialog(selected, onDismiss = { showDeleteCaptionsDialog = false })

        if (showIgnoreDialog) IgnoreEpisodesDialog(selected, onDismiss = { showIgnoreDialog = false })
        if (futureState in listOf(EpisodeState.AGAIN, EpisodeState.FOREVER, EpisodeState.LATER)) FutureStateDialog(selected, futureState, onDismiss = { futureState = EpisodeState.UNSPECIFIED })
    }

    OpenDialogs()

    DisposableEffect(episodeForInfo) {
        if (episodeForInfo != null) handleBackSubScreens.add(TAG)
        else handleBackSubScreens.remove(TAG)
        onDispose { handleBackSubScreens.remove(TAG) }
    }
    BackHandler(enabled = handleBackSubScreens.contains(TAG)) {
        Logd(TAG) { "BackHandler" }
        episodeForInfo = null
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            Logd(TAG) { "LifecycleEventObserver: $event" }
            when (event) {
                Lifecycle.Event.ON_START -> {}
                Lifecycle.Event.ON_STOP -> {}
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    @Composable
    fun BoxScope.TheLazyList() {
        LaunchedEffect(episodes.size, scrollToOnStart) {
            val lifecycleState = lifecycleOwner.lifecycle.currentState
            Logd(TAG) { "LaunchedEffect(scrollToOnStart) ${episodes.size} $scrollToOnStart ${lazyListState.firstVisibleItemIndex} $lifecycleState" }
            if (episodes.size > 5 && lifecycleState >= Lifecycle.State.RESUMED && scrollToOnStart >= 0) lazyListState.scrollToItem(scrollToOnStart)
        }

        val swipeVelocityThreshold = 1500f
        val swipeDistanceThreshold = with(LocalDensity.current) { 100.dp.toPx() }
        val useFeedImage = remember(feed?.useEpisodeImage) { feed?.useFeedImage() == true }

        val titleMaxLines = if (layoutMode == LayoutMode.Normal.code) { if (statusRowMode == StatusRowMode.Comment) 1 else 2 } else 3
        //        val density = LocalDensity.current
        val imageWidth = if (layoutMode == LayoutMode.WideImage.code) 150.dp else 56.dp
        val imageHeight = if (layoutMode == LayoutMode.WideImage.code) 100.dp else 56.dp

        val downloadStates by downloadStatesFlow.collectAsStateWithLifecycle()
        val player0 by theatres[0].mPlayerFlow.collectAsStateWithLifecycle()
        val player1 by theatres[1].mPlayerFlow.collectAsStateWithLifecycle()
        val playWhenReady0 by player0?.playWhenReadyFlow?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(false) }
        val playWhenReady1 by player1?.playWhenReadyFlow?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(false) }
        val curMedia0 by player0?.curMediaFlow?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) }
        val curMedia1 by player1?.curMediaFlow?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) }

        //        Logd(TAG) { "outside of LazyColumn" }
        if (episodes.isEmpty()) Box(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) { Text(stringResource(R.string.list_is_empty)) }
        else {
            LazyColumn(state = lazyListState, modifier = Modifier.fillMaxWidth().padding(horizontal = 5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                items(items = episodes, key = { it.id }) { episode_ ->
                    val episode by rememberUpdatedState(episode_)
                    val actionButton by remember(episode.id, preferSingleAction) {
                        mutableStateOf(when {
                            preferSingleAction -> ActionButton(episode, feed = feed, preferSingle = preferSingleAction)
                            actionButtonType != null -> ActionButton(episode, feed = feed, typeInit = actionButtonType)
                            else -> ActionButton(episode)
                        })
                    }
                    var showAltActionsDialog by remember(episode.id) { mutableStateOf(false) }
                    var isSelected by remember(episode.id, selectMode, selected.size) { mutableStateOf(selectMode && episode in selected) }
                    fun toggleSelected(e: Episode) {
                        isSelected = !isSelected
                        if (isSelected) selected.add(e)
                        else selected.remove(e)
                    }

                    val velocityTracker = remember { VelocityTracker() }
                    val offsetX = remember(episode.id) { Animatable(0f) }

                    Box(modifier = Modifier.fillMaxWidth().pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = { velocityTracker.resetTracking() },
                            onHorizontalDrag = { change, dragAmount -> //                            Logd(TAG) { "detectHorizontalDragGestures onHorizontalDrag $dragAmount" }
                                if (abs(dragAmount) > 4) {
                                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                                    scope.launch { offsetX.snapTo(offsetX.value + dragAmount) }
                                }
                            },
                            onDragEnd = { //                            Logd(TAG) { "detectHorizontalDragGestures onDragEnd" }
                                scope.launch {
                                    val velocity = velocityTracker.calculateVelocity().x
                                    val distance = offsetX.value //                                Logd(TAG) { "detectHorizontalDragGestures velocity: $velocity distance: $distance" }
                                    val shouldSwipe = abs(distance) > swipeDistanceThreshold && abs(velocity) > swipeVelocityThreshold
                                    if (shouldSwipe) {
                                        if (distance > 0) rightSwipeCB?.invoke(episode)
                                        else leftSwipeCB?.invoke(episode)
                                    }
                                    offsetX.animateTo(targetValue = 0f, animationSpec = tween(300))
                                }
                            },
                        )
                    }.graphicsLayer { translationX = offsetX.value }) {
                        Column {
                            @Composable
                            fun TitleColumn(modifier: Modifier) {
                                Column(modifier.padding(horizontal = 5.dp).combinedClickable(onClick = {
                                    Logd(TAG) { "clicked: ${episode.title}" }
                                    if (selectMode) toggleSelected(episode)
                                    else episodeForInfo = episode
                                }, onLongClick = {
                                    selectMode = !selectMode
                                    selectModeCB?.invoke(selectMode)
                                    isSelected = selectMode
                                    selected.clear()
                                    if (selectMode) {
                                        selected.add(episode)
                                        val index = episodes.indexOfFirst { it.id == episode.id }
                                        longPressIndex = index
                                    } else longPressIndex = -1
                                    Logd(TAG) { "long clicked: ${episode.title}" }
                                })) {
                                    Text(episode.title ?: "", color = textColor, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = titleMaxLines, overflow = TextOverflow.Ellipsis)
                                    @Composable
                                    fun Comment() {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            val playState = remember(episode.playState) { EpisodeState.fromCode(episode.playState) }
                                            Icon(imageVector = ImageVector.vectorResource(playState.res), tint = playState.color ?: buttonColor, contentDescription = "playState", modifier = Modifier.background(if (episode.playState >= EpisodeState.SKIPPED.code) Color.Green.copy(alpha = 0.6f) else MaterialTheme.colorScheme.surface).size(16.dp))
                                            if (episode.rating != Rating.UNRATED.code) Icon(imageVector = ImageVector.vectorResource(Rating.fromCode(episode.rating).res), tint = buttonColor, contentDescription = "rating", modifier = Modifier.size(16.dp))
                                            val comment = remember(episode.comment) { stripDateTimeLines(episode.comment).replace("\n", "  ") }
                                            Spacer(Modifier.width(10.dp))
                                            Text(comment, color = textColor, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                        }
                                    }

                                    @Composable
                                    fun Tags() {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            val playState = remember(episode.playState) { EpisodeState.fromCode(episode.playState) }
                                            Icon(imageVector = ImageVector.vectorResource(playState.res), tint = playState.color ?: buttonColor, contentDescription = "playState", modifier = Modifier.background(if (episode.playState >= EpisodeState.SKIPPED.code) Color.Green.copy(alpha = 0.6f) else MaterialTheme.colorScheme.surface).size(16.dp))
                                            if (episode.rating != Rating.UNRATED.code) Icon(imageVector = ImageVector.vectorResource(Rating.fromCode(episode.rating).res), tint = buttonColor, contentDescription = "rating", modifier = Modifier.size(16.dp))
                                            val tags = remember(episode.tags.size) { episode.tags.joinToString(",") }
                                            Spacer(Modifier.width(10.dp))
                                            Text(tags, color = textColor, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        }
                                    }

                                    @Composable
                                    fun Todos() {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            val playState = remember(episode.playState) { EpisodeState.fromCode(episode.playState) }
                                            Icon(imageVector = ImageVector.vectorResource(playState.res), tint = playState.color ?: buttonColor, contentDescription = "playState", modifier = Modifier.background(if (episode.playState >= EpisodeState.SKIPPED.code) Color.Green.copy(alpha = 0.6f) else MaterialTheme.colorScheme.surface).size(16.dp))
                                            if (episode.rating != Rating.UNRATED.code) Icon(imageVector = ImageVector.vectorResource(Rating.fromCode(episode.rating).res), tint = buttonColor, contentDescription = "rating", modifier = Modifier.size(16.dp))
                                            val todos = remember(episode.todos.size) { episode.todos.filter { !it.completed }.joinToString(" | ") { it.title + if (it.dueTime > 0) ("D:" + formatDateTimeFlex(it.dueTime)) else "" } }
                                            Spacer(Modifier.width(10.dp))
                                            Text(todos, color = textColor, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        }
                                    }

                                    @Composable
                                    fun StatusRow() {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (episode.mediaType == MediaType.VIDEO) Icon(imageVector = ImageVector.vectorResource(R.drawable.ic_videocam), tint = textColor, contentDescription = "isVideo", modifier = Modifier.size(16.dp))
                                            val playState = remember(episode.playState) { EpisodeState.fromCode(episode.playState) }
                                            Icon(imageVector = ImageVector.vectorResource(playState.res), tint = playState.color ?: buttonColor, contentDescription = "playState", modifier = Modifier.background(if (episode.playState >= EpisodeState.SKIPPED.code) Color.Green.copy(alpha = 0.6f) else MaterialTheme.colorScheme.surface).size(16.dp))
                                            if (episode.rating != Rating.UNRATED.code) Icon(imageVector = ImageVector.vectorResource(Rating.fromCode(episode.rating).res), tint = buttonColor, contentDescription = "rating", modifier = Modifier.size(16.dp))
                                            if (episode.comment.isNotBlank()) Icon(imageVector = ImageVector.vectorResource(R.drawable.baseline_comment_24), tint = buttonColor, contentDescription = "comment", modifier = Modifier.size(16.dp))
                                            if (episode.todos.isNotEmpty()) Icon(imageVector = ImageVector.vectorResource(R.drawable.outline_task_alt_24), tint = buttonColor, contentDescription = "todos", modifier = Modifier.size(16.dp))
                                            if (episode.related.isNotEmpty()) Icon(imageVector = ImageVector.vectorResource(R.drawable.outline_brand_family_24), tint = buttonColor, contentDescription = "related", modifier = Modifier.size(16.dp))
                                            if (episode.tags.isNotEmpty()) Icon(imageVector = ImageVector.vectorResource(R.drawable.ic_tag), tint = buttonColor, contentDescription = "tags", modifier = Modifier.size(16.dp))
                                            if (episode.marks.isNotEmpty()) Icon(imageVector = ImageVector.vectorResource(R.drawable.outline_bookmark_flag_24), tint = buttonColor, contentDescription = "marks", modifier = Modifier.size(16.dp))
                                            if (episode.clips.isNotEmpty()) Icon(imageVector = ImageVector.vectorResource(R.drawable.baseline_fiber_manual_record_24), tint = buttonColor, contentDescription = "recorded", modifier = Modifier.size(16.dp))
                                            if (episode.chapters.isNotEmpty()) Icon(imageVector = ImageVector.vectorResource(R.drawable.baseline_list_alt_24), tint = buttonColor, contentDescription = "chapters", modifier = Modifier.size(16.dp))
                                            if (episode.transcriptMetas.isNotEmpty()) Icon(imageVector = ImageVector.vectorResource(R.drawable.outline_closed_caption_24), tint = buttonColor, contentDescription = "transcripts", modifier = Modifier.size(16.dp))
                                            if (episode.captionCues.isNotEmpty()) Icon(imageVector = ImageVector.vectorResource(R.drawable.outline_description_24), tint = buttonColor, contentDescription = "captions", modifier = Modifier.size(16.dp))
                                            if (episode.accessibility >= Accessibility.MEMBERSHIP.code) Icon(imageVector = ImageVector.vectorResource(R.drawable.paid_24px), tint = Color.Red, contentDescription = "accessibility", modifier = Modifier.size(16.dp))
                                            val dateSizeText = remember(episode.id, episode.duration, episode.size) {
                                                " · " + formatDateTimeFlex(episode.pubDate) + " · " + durationStringFull(episode.duration) + (if (episode.size > 0) " · " + formatShortFileSize(episode.size) else "") + (if (episode.viewCount > 0) " · " + formatLargeInteger(episode.viewCount) else "") + (if (episode.likeCount > 0) " · " + formatLargeInteger(episode.likeCount) else "")
                                            }
                                            Text(dateSizeText, color = textColor, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    when (layoutMode) {
                                        LayoutMode.Normal.code -> {
                                            when (statusRowMode) {
                                                StatusRowMode.Comment -> Comment()
                                                StatusRowMode.Tags -> Tags()
                                                StatusRowMode.Todos -> Todos()
                                                else -> StatusRow()
                                            }
                                        }
                                        LayoutMode.WideImage.code -> {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                val playState = remember(episode.playState) { EpisodeState.fromCode(episode.playState) }
                                                Icon(imageVector = ImageVector.vectorResource(playState.res), tint = playState.color ?: buttonColor, contentDescription = "playState", modifier = Modifier.background(if (episode.playState >= EpisodeState.SKIPPED.code) Color.Green.copy(alpha = 0.6f) else MaterialTheme.colorScheme.surface).size(16.dp))
                                                if (episode.rating != Rating.UNRATED.code) Icon(imageVector = ImageVector.vectorResource(Rating.fromCode(episode.rating).res), tint = buttonColor, contentDescription = "rating", modifier = Modifier.size(16.dp))
                                                if (episode.mediaType == MediaType.VIDEO) Icon(imageVector = ImageVector.vectorResource(R.drawable.ic_videocam), tint = textColor, contentDescription = "isVideo", modifier = Modifier.size(16.dp))
                                                val dateSizeText = remember(episode.id, episode.duration, episode.size) { " · " + durationStringFull(episode.duration) + (if (episode.size > 0) " · " + formatShortFileSize(episode.size) else "") }
                                                Text(dateSizeText, color = textColor, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                val dateSizeText = remember { formatDateTimeFlex(episode.pubDate) }
                                                Text(dateSizeText, color = textColor, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                if (episode.viewCount > 0) {
                                                    val viewText = remember { " · " + formatLargeInteger(episode.viewCount) }
                                                    Text(viewText, color = textColor, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Icon(imageVector = ImageVector.vectorResource(R.drawable.baseline_people_alt_24), tint = textColor, contentDescription = "people", modifier = Modifier.size(16.dp))
                                                }
                                                if (episode.likeCount > 0) {
                                                    val likeText = remember { " · " + formatLargeInteger(episode.likeCount) }
                                                    Text(likeText, color = textColor, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Icon(imageVector = ImageVector.vectorResource(R.drawable.baseline_thumb_up_24), tint = textColor, contentDescription = "likes", modifier = Modifier.size(16.dp))
                                                }
                                            }
                                        }
                                        LayoutMode.FeedTitle.code -> {
                                            Logd(TAG) { "title: ${episode.feed?.title}" }
                                            Text(episode.feed?.title ?: "", color = textColor, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            when (statusRowMode) {
                                                StatusRowMode.Comment -> Comment()
                                                StatusRowMode.Tags -> Tags()
                                                StatusRowMode.Todos -> Todos()
                                                else -> StatusRow()
                                            }
                                        }
                                    }
                                    when (episode.playState) {
                                        EpisodeState.AGAIN.code, EpisodeState.FOREVER.code, EpisodeState.LATER.code -> {
                                            val dueText = remember(episode.repeatTime) { if (episode.repeatTime > 0) "D:" + formatDateTimeFlex(episode.repeatTime) else "" }
                                            if (dueText.isNotBlank()) {
                                                val bgColor = if (localTime > episode.repeatTime) Color.Cyan else MaterialTheme.colorScheme.surface
                                                Text(dueText, color = textColor, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.background(bgColor))
                                            }
                                        }
                                        EpisodeState.SKIPPED.code -> {
                                            val dateSizeText = remember(episode.id) {
                                                (if (episode.lastPlayedTime > 0) "P:" + formatDateTimeFlex(episode.lastPlayedTime) else "") + (if (episode.playbackCompletionTime > 0) " · C:" + formatDateTimeFlex(episode.playbackCompletionTime) else "") + (if (episode.playStateSetTime > 0) " · S:" + formatDateTimeFlex(episode.playStateSetTime) else "") + (if (episode.playedDuration > 0) " · " + durationStringFull(episode.playedDuration) else "")
                                            }
                                            Text(dateSizeText, color = textColor, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        else -> {}
                                    }
                                }
                            }
                            Row(Modifier.background(if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)) {
                                if (showCoverImage && (feed == null || !useFeedImage)) {
                                    Box(modifier = Modifier.width(imageWidth).height(imageHeight).clickable {
                                        when {
                                            selectMode -> toggleSelected(episode)
                                            feed == null && episode.feed != null && !episode.feed!!.isSynthetic() -> navTo(FeedDetails(feedId = episode.feed!!.id, modeName = FeedScreenMode.Info.name))
                                            else -> episodeForInfo = episode
                                        }
                                    }) {
                                        AsyncImage(model = ImageRequest.Builder(context).data(episode.imageLocation(forceFeedImage)).memoryCachePolicy(CachePolicy.ENABLED).build(), imageLoader = imageLoader, placeholder = painterResource(R.drawable.ic_launcher_foreground), error = painterResource(R.drawable.ic_launcher_foreground), contentDescription = "imgvCover", modifier = Modifier.fillMaxSize())
                                        if (episode.feed != null && episode.feed!!.useFeedImage() && episode.feed!!.rating != Rating.UNRATED.code) Icon(imageVector = ImageVector.vectorResource(Rating.fromCode(episode.feed!!.rating).res), tint = buttonColor, contentDescription = "rating", modifier = Modifier.width(imageWidth / 4).height(imageHeight / 4).align(Alignment.BottomStart).background(MaterialTheme.colorScheme.surfaceContainerLow))
                                    }
                                }
                                Box(Modifier.weight(1f).wrapContentHeight()) {
                                    TitleColumn(modifier = Modifier.fillMaxWidth())
                                    if (showActionButtons) {
                                        val dlStats = downloadStates[episode.downloadUrl]
                                        if (dlStats != null) {
                                            actionButton.processing.intValue = -1
                                            if (dlStats is DownloadStatus.Running) {
                                                actionButton.type = ButtonTypes.CANCEL
                                                actionButton.processing.intValue = dlStats.progress
                                            }
                                        }
                                        LaunchedEffect(episode.fileUrl) { actionButton.update(episode) }
                                        LaunchedEffect(playWhenReady0, curMedia0?.id, playWhenReady1, curMedia1?.id, actionButton.speaking) {
                                            when {
                                                episode.id == curMedia0?.id -> {
                                                    Logd(TAG) { "playerStat: $playWhenReady0 episode: ${episode.title}" }
                                                    if (playWhenReady0) actionButton.type = ButtonTypes.PAUSE
                                                    else actionButton.update(episode)
                                                }
                                                episode.id == curMedia1?.id -> {
                                                    Logd(TAG) { "playerStat: $playWhenReady1 episode: ${episode.title}" }
                                                    if (playWhenReady1) actionButton.type = ButtonTypes.PAUSE
                                                    else actionButton.update(episode)
                                                }
                                                actionButton.speaking.value -> actionButton.type = ButtonTypes.PAUSE
                                                actionButton.type == ButtonTypes.PAUSE -> actionButton.update(episode)
                                            }
                                        }
                                        Box(contentAlignment = Alignment.BottomCenter, modifier = Modifier.size(50.dp).align(Alignment.BottomEnd).pointerInput(Unit) {
                                            detectTapGestures(onLongPress = { showAltActionsDialog = true }, onTap = {
                                                val actType = actionButton.type
                                                actionButton.onClick()
                                                actionButtonCB?.invoke(episode, actType)
                                            })
                                        }) {
                                            Icon(imageVector = ImageVector.vectorResource(actionButton.drawable), tint = buttonColor, contentDescription = null, modifier = Modifier.size(33.dp))
                                            if (actionButton.processing.intValue > -1) CircularProgressIndicator(progress = { 0.01f * actionButton.processing.intValue }, strokeWidth = 4.dp, color = textColor, modifier = Modifier.size(37.dp).offset(y = 4.dp))
                                        }
                                        if (showAltActionsDialog) actionButton.AltActionsDialog(isExternal, onDismiss = { showAltActionsDialog = false })
                                    }
                                }
                            }

                            if (showActionButtons && (episode.position > 0 || curMedia0?.id == episode.id || curMedia1?.id == episode.id)) {
                                fun calcProg(): Float {
                                    val pos = episode.position
                                    val dur = episode.duration
                                    return if (dur > 0 && pos >= 0 && dur >= pos) 1f * pos / dur else 0f
                                }

                                val prog = remember(episode.id, episode.position) { calcProg() }
                                val posText = remember(episode.id, episode.position) { durationStringFull(episode.position) }
                                val durText = remember(episode.id, episode.duration) { durationStringFull(episode.duration) }
                                Row {
                                    Text(posText, color = textColor, style = MaterialTheme.typography.bodySmall)
                                    LinearProgressIndicator(progress = { prog }, modifier = Modifier.weight(1f).height(4.dp).align(Alignment.CenterVertically))
                                    Text(durText, color = textColor, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
            if (selectMode) {
                var areDownloadable by remember { mutableStateOf(false) }
                var areDeletable by remember { mutableStateOf(false) }
                var areInAnyQueue by remember { mutableStateOf(false) }
                var canAddToAssQueue by remember { mutableStateOf(false) }
                var canAddToActQueue by remember { mutableStateOf(false) }
                var haveCaptions by remember { mutableStateOf(false) }
                val isdInQueues = remember { inQueueEpisodeIdSet() }
                LaunchedEffect(selected.size) {
                    areDownloadable = false
                    areDeletable = false
                    areInAnyQueue = false
                    haveCaptions = false
                    canAddToAssQueue = false
                    canAddToActQueue = false
                    for (e in selected) {
                        val f = e.feed
                        if (!e.fileUrl.isNullOrBlank()) areDeletable = true
                        if (e.id in isdInQueues) areInAnyQueue = true
                        if (e.captionCues.isNotEmpty()) haveCaptions = true
                        if (!actQueueFlow.value.contains(e)) canAddToActQueue = true
                        val assQ = f?.queue
                        if (assQ != null && !assQ.contains(e)) canAddToAssQueue = true
                        val client = clientByEpisode(e)
                        if (e.fileUrl.isNullOrBlank() && f?.isLocal != true && (client == null || client.supportDownload)) areDownloadable = true
                        if (areDownloadable && areDeletable && areInAnyQueue && haveCaptions && canAddToAssQueue && canAddToActQueue) break
                    }
                }
                Row(modifier = Modifier.align(Alignment.TopEnd).background(MaterialTheme.colorScheme.surfaceContainerLow), horizontalArrangement = Arrangement.spacedBy(15.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(imageVector = ImageVector.vectorResource(R.drawable.baseline_arrow_upward_24), tint = buttonColor, contentDescription = null, modifier = Modifier.padding(start = 10.dp).width(35.dp).height(35.dp).clickable {
                            selected.clear()
                            val eList = multiSelectCB(longPressIndex, -1)
                            if (eList.isEmpty()) for (i in 0..longPressIndex) selected.add(episodes[i])
                            else selected.addAll(eList)
                            Logd(TAG) { "selectedIds: ${selected.size}" }
                        })
                    Icon(imageVector = ImageVector.vectorResource(R.drawable.baseline_arrow_downward_24), tint = buttonColor, contentDescription = null, modifier = Modifier.width(35.dp).height(35.dp).clickable {
                            selected.clear()
                            val eList = multiSelectCB(longPressIndex, 1)
                            if (eList.isEmpty()) for (i in longPressIndex..<episodes.size) selected.add(episodes[i])
                            else selected.addAll(eList)
                            Logd(TAG) { "selectedIds: ${selected.size}" }
                        })
                    var selectAllRes by remember { mutableIntStateOf(R.drawable.ic_select_all) }
                    Icon(imageVector = ImageVector.vectorResource(selectAllRes), tint = buttonColor, contentDescription = null, modifier = Modifier.width(35.dp).height(35.dp).clickable {
                            if (selected.size != episodes.size) {
                                selected.clear()
                                val eList = multiSelectCB(longPressIndex, 0)
                                if (eList.isEmpty()) for (e in episodes) selected.add(e)
                                else selected.addAll(eList)
                                selectAllRes = R.drawable.ic_select_none
                            } else {
                                selected.clear()
                                longPressIndex = -1
                                selectAllRes = R.drawable.ic_select_all
                            }
                            Logd(TAG) { "selectedIds: ${selected.size}" }
                        })
                    @Composable
                    fun EpisodeSpeedDial(modifier: Modifier = Modifier) {
                        var isExpanded by remember { mutableStateOf(false) }
                        val bgColor = MaterialTheme.colorScheme.surfaceContainerLow
                        val fgColor = remember { complementaryColorOf(bgColor) }
                        fun onOperation() {
                            isExpanded = false
                            selectModeCB?.invoke(selectMode)
                            selectMode = false
                        }

                        val options = mutableListOf<@Composable () -> Unit>({
                            if (!isExternal) Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.clickable { showPlayStateDialog = true; onOperation() }) {
                                Icon(imageVector = ImageVector.vectorResource(id = R.drawable.ic_mark_played), contentDescription = "Set played state")
                                Text(stringResource(id = R.string.set_play_state_label))
                            }
                        }, {
                            if (!isExternal) Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.clickable { onOperation(); showChooseRatingDialog = true }) {
                                Icon(imageVector = Icons.Filled.Star, contentDescription = "Set rating")
                                Text(stringResource(id = R.string.set_rating_label))
                            }
                        }, {
                            if (!isExternal) Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.clickable { onOperation(); showEditTagsDialog = true }) {
                                Icon(imageVector = ImageVector.vectorResource(id = R.drawable.baseline_label_24), contentDescription = "Edit tags")
                                Text(stringResource(id = R.string.edit_tags))
                            }
                        }, {
                            if (!isExternal) Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.clickable { onOperation(); showAddCommentDialog = true }) {
                                Icon(imageVector = ImageVector.vectorResource(id = R.drawable.baseline_comment_24), contentDescription = "Add comment")
                                Text(stringResource(id = R.string.add_comments))
                            }
                        }, {
                            if (!isExternal && areDownloadable) Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.clickable {
                                onOperation()
                                if (mobileAllowEpisodeDownload || !networkMonitor.isNetworkRestricted) EpisodeDLManager.manager.downloadNow(selected, true)
                                else {
                                    confirm(title = context.getString(R.string.confirm_mobile_download_dialog_title), message = context.getString(if (networkMonitor.isNetworkRestricted && networkMonitor.isVpnOverWifi) R.string.confirm_mobile_download_dialog_message_vpn else R.string.confirm_mobile_download_dialog_message), confirmRes = R.string.confirm_mobile_download_dialog_download_later, cancelRes = R.string.cancel_label, neutralRes = R.string.confirm_mobile_download_dialog_allow_this_time, onConfirm = { EpisodeDLManager.manager.download(selected) }, onNeutral = { EpisodeDLManager.manager.downloadNow(selected, true) })
                                }
                            }) {
                                Icon(imageVector = ImageVector.vectorResource(id = R.drawable.ic_download), contentDescription = "Download")
                                Text(stringResource(id = R.string.download_label))
                            }
                        }, {
                            if (!isExternal && canAddToAssQueue) Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.clickable { onOperation(); appIOScope.launch { selected.forEach { addToAssQueue(listOf(it)) } } }) {
                                Icon(imageVector = ImageVector.vectorResource(id = R.drawable.ic_playlist_play), contentDescription = "Add to associated or active queue")
                                Text(stringResource(id = R.string.add_to_associated_queue))
                            }
                        }, {
                            if (!isExternal && canAddToActQueue) Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.clickable { onOperation(); appIOScope.launch { addToQueue(selected, actQueueFlow.value) } }) {
                                Icon(imageVector = ImageVector.vectorResource(id = R.drawable.ic_playlist_play), contentDescription = "Add to active queue")
                                Text(stringResource(id = R.string.add_to_active_queue))
                            }
                        }, {
                            if (!isExternal) Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.clickable { onOperation(); showPutToQueueDialog = true }) {
                                Icon(imageVector = ImageVector.vectorResource(id = R.drawable.ic_playlist_play), contentDescription = "Add to queue...")
                                Text(stringResource(id = R.string.add_to_queue))
                            }
                        }, {
                            if (!isExternal && areInAnyQueue) Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.clickable { onOperation(); appIOScope.launch { for (e in selected) smartRemoveFromQueues(e) } }) {
                                Icon(imageVector = ImageVector.vectorResource(id = R.drawable.ic_playlist_remove), contentDescription = "Remove from active queue")
                                Text(stringResource(id = R.string.remove_from_all_queues))
                            }
                        })
                        if (selected.isNotEmpty()) {
                            if (curQueue != null && !isExternal) {
                                options.add {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.clickable { onOperation(); appIOScope.launch { for (e in selected) smartRemoveFromQueues(e, listOf(curQueue)) } }) {
                                        Icon(imageVector = ImageVector.vectorResource(id = R.drawable.ic_playlist_remove), contentDescription = "Remove from active queue")
                                        Text(stringResource(id = R.string.remove_from_cur_queue))
                                    }
                                }
                            }
                            if (!isExternal && selected.size > 1) options.add {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.clickable {
                                    onOperation()
                                    appIOScope.launch {
                                        realm.write {
                                            val selected_ = query(Episode::class, "id IN $0", selected.map { it.id }.toList()).find()
                                            for (e in selected_) {
                                                for (e1 in selected_) {
                                                    if (e.id == e1.id) continue
                                                    Logd(TAG) { "set related: ${e.id} ${e1.id}" }
                                                    e.related.add(e1)
                                                }
                                            }
                                        }
                                    }
                                }) {
                                    Icon(imageVector = Icons.Filled.Delete, contentDescription = "Set related")
                                    Text(stringResource(id = R.string.set_related))
                                }
                            }
                            if (!isExternal) options.add {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.clickable { onOperation(); showShelveDialog = true }) {
                                    Icon(imageVector = ImageVector.vectorResource(id = R.drawable.baseline_shelves_24), contentDescription = "Shelve")
                                    Text(stringResource(id = R.string.shelve_label))
                                }
                            }
                            if (isExternal) options.add {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.clickable {
                                    onOperation()
                                    appIOScope.launch {
                                        clientEpisodes.clear()
                                        for (e in selected) {
                                            val client = clientByEpisode(e)
                                            if (client != null) {
                                                e.feedType = client.attributes?.feedType
                                                clientEpisodes.add(e)
                                            } else addRemoteToMiscSyndicate(e)
                                        }
                                        if (clientEpisodes.isNotEmpty()) showAddEpisodesDialog = true
                                    }
                                }) {
                                    Icon(Icons.Filled.AddCircle, contentDescription = "Reserve episodes")
                                    Text(stringResource(id = R.string.reserve_episodes))
                                }
                            }
                            if (!isExternal && areDeletable) options.add {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.clickable {
                                    onOperation()
                                    appIOScope.launch {
                                        realm.write {
                                            for (e_ in selected) {
                                                val e = findLatest(e_)
                                                if (e == null || (!e.downloaded && e.feed?.isLocal != true)) continue
                                                val almostEnded = e.hasAlmostEnded()
                                                if (almostEnded) {
                                                    if (e.playState < EpisodeState.PLAYED.code) e.setPlayState(EpisodeState.PLAYED)
                                                    e.playbackCompletionTime = nowInMillis()
                                                }
                                            }
                                        }
                                        deleteEpisodesWarnLocalRepeat(selected)
                                    }
                                }) {
                                    Icon(imageVector = Icons.Filled.Delete, contentDescription = "Delete media")
                                    Text(stringResource(id = R.string.delete_episode_media))
                                }
                            }
                            if (feed != null && !isExternal) options.add {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.clickable { onOperation(); showEraseDialog = true }) {
                                    Icon(imageVector = ImageVector.vectorResource(id = R.drawable.baseline_delete_forever_24), contentDescription = "Erase episodes")
                                    Text(stringResource(id = R.string.erase_episodes))
                                }
                            }
                            if (!isExternal && haveCaptions) options.add {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.clickable { onOperation(); showDeleteCaptionsDialog = true }) {
                                    Icon(imageVector = ImageVector.vectorResource(id = R.drawable.baseline_delete_forever_24), contentDescription = "Delete captions")
                                    Text(stringResource(id = R.string.delete_captions))
                                }
                            }
                            if (!isExternal) options.add {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.clickable { onOperation(); showMulticastDialog = true }) {
                                    Icon(imageVector = Icons.Filled.Share, contentDescription = "Multicast")
                                    Text(stringResource(id = R.string.multicast_to_devices))
                                }
                            }
                        }
                        if (isExpanded) CommonPopupCard(onDismiss = { isExpanded = false }) {
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { options.forEachIndexed { _, entry -> entry() } }
                        }
                        FloatingActionButton(containerColor = bgColor, contentColor = fgColor, onClick = { isExpanded = !isExpanded }) { Icon(Icons.Filled.Menu, "Menu") }
                    }
                    EpisodeSpeedDial(modifier = Modifier.padding(start = 16.dp))
                }
            }
        }
    }

    if (refreshCB != null) {
        var refreshing by remember { mutableStateOf(false) }
        PullToRefreshBox(modifier = Modifier.fillMaxSize(), isRefreshing = refreshing, indicator = {}, onRefresh = {
            refreshing = true
            refreshCB.invoke()
            refreshing = false
        }) { TheLazyList() }
    } else Box { TheLazyList() }
}
