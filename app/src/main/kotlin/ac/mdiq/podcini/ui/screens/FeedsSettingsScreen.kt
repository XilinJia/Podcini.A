package ac.mdiq.podcini.ui.screens

import ac.mdiq.podcini.PodciniApp.Companion.appIOScope
import ac.mdiq.podcini.R
import ac.mdiq.podcini.playback.PlaybackStarter
import ac.mdiq.podcini.playback.forcePlaybackReset
import ac.mdiq.podcini.playback.theatres
import ac.mdiq.podcini.sourcing.SourceGatewayClient
import ac.mdiq.podcini.sourcing.clientByFeed
import ac.mdiq.podcini.sourcing.clientsHaveMultiQ
import ac.mdiq.podcini.sourcing.feed.Updater
import ac.mdiq.podcini.sourcing.typeClientMap
import ac.mdiq.podcini.storage.database.appPrefsFlow
import ac.mdiq.podcini.storage.database.feedById
import ac.mdiq.podcini.storage.database.prefStreamOverDownload
import ac.mdiq.podcini.storage.database.queuesLive
import ac.mdiq.podcini.storage.database.realm
import ac.mdiq.podcini.storage.database.upsert
import ac.mdiq.podcini.storage.model.AutoDLEQ
import ac.mdiq.podcini.storage.model.Feed
import ac.mdiq.podcini.storage.model.Feed.AutoDeleteAction
import ac.mdiq.podcini.storage.model.Feed.Companion.DEFAULT_INTERVALS
import ac.mdiq.podcini.storage.model.Feed.Companion.FeedAutoDeleteOptions
import ac.mdiq.podcini.storage.model.Feed.Companion.INTERVAL_UNITS
import ac.mdiq.podcini.storage.model.Feed.Companion.MAX_NATURAL_SYNTHETIC_ID
import ac.mdiq.podcini.storage.model.Feed.Companion.MAX_SYNTHETIC_ID
import ac.mdiq.podcini.storage.model.allVolumes
import ac.mdiq.podcini.storage.specs.AutoDLEQPolicy
import ac.mdiq.podcini.storage.specs.EpisodeSortOrder
import ac.mdiq.podcini.storage.specs.FeedAutoDLEQFilter
import ac.mdiq.podcini.storage.specs.FeedType
import ac.mdiq.podcini.storage.specs.VideoMode
import ac.mdiq.podcini.storage.specs.VolumeAdaptionSetting
import ac.mdiq.podcini.storage.utils.durationStringAdapt
import ac.mdiq.podcini.ui.actions.ButtonTypes
import ac.mdiq.podcini.ui.actions.playActions
import ac.mdiq.podcini.ui.actions.streamActions
import ac.mdiq.podcini.ui.compose.AmendSyntheticFeed
import ac.mdiq.podcini.ui.compose.CommonPopupCard
import ac.mdiq.podcini.ui.compose.CustomTextStyles
import ac.mdiq.podcini.ui.compose.EpisodeSortDialog
import ac.mdiq.podcini.ui.compose.EpisodesFilterDialog
import ac.mdiq.podcini.ui.compose.NumberEditor
import ac.mdiq.podcini.ui.compose.PlaybackSpeedDialog
import ac.mdiq.podcini.ui.compose.SetAVQuality
import ac.mdiq.podcini.ui.compose.TagSettingDialog
import ac.mdiq.podcini.ui.compose.TagType
import ac.mdiq.podcini.ui.compose.VideoModeDialog
import ac.mdiq.podcini.ui.compose.borderColor
import ac.mdiq.podcini.ui.compose.buttonColor
import ac.mdiq.podcini.ui.compose.filterChipBorder
import ac.mdiq.podcini.ui.compose.textColor
import ac.mdiq.podcini.ui.compose.trackAsTextField
import ac.mdiq.podcini.utils.Logd
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DividerDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.xilinjia.krdb.ext.query
import io.github.xilinjia.krdb.ext.toRealmList
import io.github.xilinjia.krdb.notifications.SingleQueryChange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "FeedSettingsScreen"

var feedsToSet: List<Feed> = listOf()

@Composable
fun FeedsSettingsScreen() {
    val lifecycleOwner = LocalLifecycleOwner.current
    val drawerController = LocalDrawerController.current
    val appPrefs by appPrefsFlow!!.collectAsStateWithLifecycle()

    var feedFlow by remember { mutableStateOf<Flow<SingleQueryChange<Feed>>>(emptyFlow()) }
    var feedToSet by remember { mutableStateOf(if (feedsToSet.isNotEmpty()) feedsToSet[0] else Feed()) }
    val extClient: SourceGatewayClient? = remember(feedToSet.type) { if (feedToSet.type.isNullOrBlank()) null else typeClientMap[feedToSet.type!!] }

    var audioType by remember { mutableStateOf(feedToSet.audioTypeSetting.tag) }

    var audioQuality by remember { mutableStateOf(feedToSet.audioQualitySetting.tag) }
    var videoQuality by remember { mutableStateOf(feedToSet.videoQualitySetting.tag) }

    var autoDeleteSummaryResId by remember { mutableIntStateOf(R.string.global_default) }
    var curPrefQueue by remember { mutableStateOf(feedToSet.queueText) }
    var autoDeletePolicy by remember { mutableStateOf(AutoDeleteAction.GLOBAL.name) }
    var videoModeSummaryResId by remember { mutableIntStateOf(R.string.global_default) }

    fun refresh() {
        audioType = feedToSet.audioTypeSetting.tag
        audioQuality = feedToSet.audioQualitySetting.tag
        videoQuality = feedToSet.videoQualitySetting.tag
        videoModeSummaryResId = when (feedToSet.videoModePolicy) {
            VideoMode.DEFAULT -> R.string.global_default
            VideoMode.WINDOW -> R.string.video_mode_window
            VideoMode.FULL_SCREEN -> R.string.video_mode_fullscreen
            VideoMode.AUDIO_ONLY -> R.string.video_mode_audio_only
        }
        when (feedToSet.autoDeleteAction) {
            AutoDeleteAction.GLOBAL -> {
                autoDeleteSummaryResId = R.string.global_default
                autoDeletePolicy = AutoDeleteAction.GLOBAL.tag
            }
            AutoDeleteAction.ALWAYS -> {
                autoDeleteSummaryResId = R.string.always
                autoDeletePolicy = AutoDeleteAction.ALWAYS.tag
            }
            AutoDeleteAction.NEVER -> {
                autoDeleteSummaryResId = R.string.never
                autoDeletePolicy = AutoDeleteAction.NEVER.tag
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            Logd(TAG) { "LifecycleEventObserver event: $event" }
            when (event) {
                Lifecycle.Event.ON_CREATE -> if (feedsToSet.size == 1) feedFlow = realm.query<Feed>("id == $0", feedsToSet[0].id).first().asFlow()
                Lifecycle.Event.ON_START -> {}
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

    LaunchedEffect(feedToSet) {
        Logd(TAG) { "LaunchedEffect feed" }
        refresh()
    }

    val feedChange by feedFlow.collectAsStateWithLifecycle(initialValue = null)
    feedChange?.obj?.let { feedToSet = it }

    
    @Composable
    fun MyTopAppBar() {
        Box {
            TopAppBar(title = { Text(text = stringResource(R.string.feed_settings_label), fontSize = 20.sp, fontWeight = FontWeight.Bold) }, navigationIcon = { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back or drawer", modifier = Modifier.padding(horizontal = 7.dp).clickable { if (!navBack()) drawerController?.open() }) } )
            HorizontalDivider(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(), thickness = DividerDefaults.Thickness, color = MaterialTheme.colorScheme.outlineVariant)
        }
    }

    @Composable
    fun TitleSummarySwitch(titleRes: Int, summaryRes: Int, iconRes: Int, initVal: Boolean, cb: ((Boolean)->Unit)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                if (iconRes > 0) Icon(ImageVector.vectorResource(id = iconRes), "", tint = textColor)
                Spacer(modifier = Modifier.width(20.dp))
                Text(text = stringResource(titleRes), style = CustomTextStyles.titleCustom, color = textColor)
                Spacer(modifier = Modifier.weight(1f))
                var checked by remember { mutableStateOf(initVal) }
                Switch(checked = checked, modifier = Modifier.height(24.dp), onCheckedChange = {
                    checked = it
                    cb.invoke(it)
                })
            }
            Text(text = stringResource(summaryRes), style = MaterialTheme.typography.bodyMedium, color = textColor)
        }
    }

    Scaffold(topBar = { MyTopAppBar() }) { innerPadding ->
        val focusManager = LocalFocusManager.current
        Column(modifier = Modifier.padding(innerPadding).padding(start = 5.dp, end = 5.dp).verticalScroll(rememberScrollState()).background(MaterialTheme.colorScheme.surface), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // edit title
            if (feedsToSet.size == 1) {
                Column {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(text = stringResource(R.string.title), style = CustomTextStyles.titleCustom)
                        Spacer(Modifier.weight(1f))
                        var showDialog by remember { mutableStateOf(false) }
                        if (showDialog) CommonPopupCard(onDismiss = { showDialog = false }) { AmendSyntheticFeed(feedToSet, onDismiss = { showDialog = false }) {} }
                        IconButton(onClick = { showDialog = true }) { Icon(Icons.Default.Edit, contentDescription = "Edit title") }
                    }
                    Text(text = feedToSet.title?: "No title", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 15.dp))
                }
            } else Text(text = stringResource(R.string.multiple_podcasts), style = MaterialTheme.typography.titleMedium,  maxLines=1)
            //                    parent volume
            Column {
                val none = "None"
                var curVolumeName by remember { mutableStateOf(if (feedToSet.volumeId == -1L) none else allVolumes.find { it.id == feedToSet.volumeId }?.name ?: none ) }
                @Composable
                fun SetVolume(selectedOption: String, onDismiss: () -> Unit) {
                    CommonPopupCard(onDismiss = { onDismiss() }) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val custom = "Custom"
                            var selected by remember {mutableStateOf(if (selectedOption == none) none else custom)}
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = none == selected,
                                    onCheckedChange = {
                                        selected = none
                                        appIOScope.launch { realm.write { for (f in feedsToSet) { findLatest(f)?.volumeId = -1L } } }
                                        curVolumeName = selected
                                        onDismiss()
                                    })
                                Text(none)
                                Spacer(Modifier.width(50.dp))
                                Checkbox(checked = custom == selected, onCheckedChange = { selected = custom })
                                Text(custom)
                            }
                            if (selected == custom) {
                                Logd(TAG) { "volumes: ${allVolumes.size}" }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    val sortedVols = remember { allVolumes.sortedBy { it.name } }
                                    for (i in sortedVols.indices) {
                                        if (sortedVols[i].isLocal) continue
                                        FilterChip(label = { Text(sortedVols[i].name) }, selected = false, border = BorderStroke(1.dp, borderColor),
                                            onClick = {
                                                val v = sortedVols[i]
                                                appIOScope.launch { realm.write { for (f in feedsToSet) { findLatest(f)?.volumeId = v.id } } }
                                                curVolumeName = v.name
                                                onDismiss()
                                            })
                                    }
                                }
                            }
                        }
                    }
                }
                var showDialog by remember { mutableStateOf(false) }
                //                    var selectedOption by remember { mutableStateOf(feed.queueText ?: "None") }
                if (showDialog) SetVolume(selectedOption = curVolumeName, onDismiss = { showDialog = false })
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(ImageVector.vectorResource(id = R.drawable.rounded_books_movies_and_music_24), "", tint = textColor, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(20.dp))
                    Text(text = stringResource(R.string.pref_parent_volume), style = CustomTextStyles.titleCustom, color = buttonColor, modifier = Modifier.clickable { showDialog = true })
                }
                Text(text = curVolumeName + " : " + stringResource(R.string.pref_parent_volume_sum), style = MaterialTheme.typography.bodyMedium, color = textColor)
            }
            //                    tags
            var showTagsSettingDialog by remember { mutableStateOf(false) }
            if (showTagsSettingDialog) TagSettingDialog(TagType.Feed, feedToSet.tags, onDismiss = { showTagsSettingDialog = false }) { tags ->
                appIOScope.launch {
                    realm.write { for (f in feedsToSet) { findLatest(f)?.let {
                        it.tags.clear()
                        it.tags.addAll(tags)
                    } } }
                }
            }
            Column {
                Row(Modifier.fillMaxWidth()) {
                    Icon(ImageVector.vectorResource(id = R.drawable.ic_tag), "", tint = textColor)
                    Spacer(modifier = Modifier.width(20.dp))
                    Text(text = stringResource(R.string.tags_label), style = CustomTextStyles.titleCustom, color = buttonColor, modifier = Modifier.clickable { showTagsSettingDialog = true })
                }
                Text(text = stringResource(R.string.feed_tags_summary), style = MaterialTheme.typography.bodyMedium, color = textColor)
            }

            //                    associated queue
            Column {
                curPrefQueue = feedToSet.queueText
                @Composable
                fun SetAssociatedQueue(selectedOption: String, onDismiss: () -> Unit) {
                    CommonPopupCard(onDismiss = { onDismiss() }) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val custom = "Custom"
                            val none = "None"
                            var selected by remember {mutableStateOf(if (selectedOption == none) none else custom)}
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = none == selected,
                                    onCheckedChange = {
                                        selected = none
                                        appIOScope.launch {
                                            realm.write { for (f in feedsToSet) { findLatest(f)?.let {
                                                it.queue = null
                                                it.autoDownload = false
                                                it.autoEnqueue = false
                                            } } }
                                        }
                                        curPrefQueue = selected
                                        onDismiss()
                                    })
                                Text(none)
                                Spacer(Modifier.width(50.dp))
                                Checkbox(checked = custom == selected, onCheckedChange = { selected = custom })
                                Text(custom)
                            }
                            if (selected == custom) {
                                Logd(TAG) { "queues: ${queuesLive.size}" }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    for (i in queuesLive.indices) {
                                        FilterChip(label = { Text(queuesLive[i].name) }, selected = false, border = BorderStroke(1.dp, borderColor),
                                            onClick = {
                                                val q = queuesLive[i]
                                                appIOScope.launch { realm.write { for (f in feedsToSet) { findLatest(f)?.queue = q } } }
                                                curPrefQueue = q.name
                                                onDismiss()
                                            })
                                    }
                                }
                            }
                        }
                    }
                }
                var showDialog by remember { mutableStateOf(false) }
                var selectedOption by remember { mutableStateOf(feedToSet.queueText) }
                if (showDialog) SetAssociatedQueue(selectedOption = selectedOption, onDismiss = { showDialog = false })
                Row(Modifier.fillMaxWidth()) {
                    Icon(ImageVector.vectorResource(id = R.drawable.ic_playlist_play), "", tint = textColor)
                    Spacer(modifier = Modifier.width(20.dp))
                    Text(text = stringResource(R.string.pref_feed_associated_queue), style = CustomTextStyles.titleCustom, color = buttonColor,
                        modifier = Modifier.clickable {
                            selectedOption = feedToSet.queueText
                            showDialog = true
                        })
                }
                Text(text = curPrefQueue + " : " + stringResource(R.string.pref_feed_associated_queue_sum), style = MaterialTheme.typography.bodyMedium, color = textColor)
            }

            // feed type
            Column {
                var feedType by remember { mutableStateOf(FeedType.fromName(feedToSet.type)) }
                Logd(TAG) { "feedType: ${feedToSet.type}"}
                var showDialog by remember { mutableStateOf(false) }
                if (showDialog) CommonPopupCard(onDismiss = { showDialog = false }) {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                        for (type in FeedType.entries + listOf(null)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = type == feedType, onCheckedChange = { feedType = type })
                                Text(text = type?.name ?: "null", style = MaterialTheme.typography.bodyMedium, color = textColor, modifier = Modifier.padding(start = 10.dp))
                            }
                        }
                        Row {
                            Button({ showDialog = false }) { Text(stringResource(R.string.cancel_label)) }
                            Spacer(Modifier.weight(1f))
                            Button({
                                appIOScope.launch { realm.write { for (f in feedsToSet) { findLatest(f)?.type = feedType?.name } } }
                                showDialog = false
                            }) { Text(stringResource(R.string.confirm_label)) }
                        }
                    }
                }
                if (feedToSet.isSynthetic()) {
                    Row(Modifier.fillMaxWidth()) {
                        Icon(ImageVector.vectorResource(id = R.drawable.outline_square_dot_24), "", tint = textColor)
                        Spacer(modifier = Modifier.width(20.dp))
                        Text(text = stringResource(R.string.pref_feed_type), style = CustomTextStyles.titleCustom, color = buttonColor, modifier = Modifier.clickable { showDialog = true })
                    }
                }
                Text(text = (feedType?.name?:"null") + " : " + stringResource(R.string.pref_feed_type_sum), style = MaterialTheme.typography.bodyMedium, color = textColor, modifier = Modifier.combinedClickable(onClick = {}, onLongClick = { showDialog = true }))
            }

            // preferred language
            if (feedToSet.langSet.size > 1 || feedsToSet.size > 1) {
                Column(modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.preferred_languages), color = textColor, style = CustomTextStyles.titleCustom, fontWeight = FontWeight.Bold)
                        val name = remember { feedToSet.preferredLnaguages.joinToString(", ") }
                        val newName = rememberTextFieldState(initialText = name)
                        var showIcon by remember(newName.text) { mutableStateOf(newName.text != name) }
                        TextField(state = newName, lineLimits = TextFieldLineLimits.SingleLine, label = { Text("Case sensitive. Separate with ,", style = MaterialTheme.typography.labelSmall) }, modifier = Modifier.trackAsTextField(),
                            trailingIcon = {
                                if (showIcon) Icon(imageVector = Icons.Filled.Settings, contentDescription = "Settings icon", modifier = Modifier.size(30.dp).clickable(onClick = {
                                    appIOScope.launch {
                                        realm.write {
                                            for (f in feedsToSet) {
                                                findLatest(f)?.let { att ->
                                                    att.preferredLnaguages.clear()
                                                    att.preferredLnaguages.addAll(newName.text.split(',').map { it.trim() }.filter { it.isNotEmpty() })
                                                }
                                            }
                                        }
                                        val player0 = theatres[0].mPlayerFlow.value
                                        val episode0 = player0?.curMediaFlow?.value
                                        if (episode0?.feedId in feedsToSet.map { it.id }) withContext(Dispatchers.Main) {
                                            player0?.pause(false)
                                            player0?.clearFromCache(episode0!!.id.toString())
                                            player0?.startPlaying(episode0)
                                        }
                                    }
                                    focusManager.clearFocus()
                                    showIcon = false
                                }))
                        })
                    }
                    val langs = remember { feedToSet.langSet.joinToString(", ") }
                    Text("Candidates: $langs", color = textColor, style = MaterialTheme.typography.bodySmall)
                    Text(stringResource(R.string.preferred_languages_sum), color = textColor, style = MaterialTheme.typography.labelSmall)
                }
            }

            // audio type
            Column {
                var showDialog by remember { mutableStateOf(false) }
                @Composable
                fun SetAudioType(selectedOption: String, onDismiss: () -> Unit) {
                    CommonPopupCard(onDismiss = { onDismiss() }) {
                        var selected by remember {mutableStateOf(selectedOption)}
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Feed.AudioType.entries.forEach { option ->
                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = option.tag == selected,
                                        onCheckedChange = { isChecked ->
                                            selected = option.tag
                                            if (isChecked) Logd(TAG) { "$option is checked" }
                                            val type = Feed.AudioType.fromTag(selected)
                                            audioType = type.tag
                                            appIOScope.launch { realm.write { for (f in feedsToSet) { findLatest(f)?.audioType = type.code } } }
                                            onDismiss()
                                        }
                                    )
                                    Text(option.tag)
                                }
                            }
                        }
                    }
                }
                if (showDialog) SetAudioType(selectedOption = audioType, onDismiss = { showDialog = false })
                Row(Modifier.fillMaxWidth()) {
                    Icon(ImageVector.vectorResource(id = R.drawable.baseline_audiotrack_24), "", tint = textColor)
                    Spacer(modifier = Modifier.width(20.dp))
                    Text(text = stringResource(R.string.pref_feed_audio_type), style = CustomTextStyles.titleCustom, color = buttonColor, modifier = Modifier.clickable { showDialog = true })
                    Spacer(modifier = Modifier.width(30.dp))
                    Text(audioType, style = MaterialTheme.typography.bodyMedium, color = textColor)
                }
                Text(text = stringResource(R.string.pref_feed_audio_type_sum), style = MaterialTheme.typography.bodyMedium, color = textColor)
            }
                //                    video mode
            if ((feedToSet.id >= MAX_NATURAL_SYNTHETIC_ID && feedToSet.hasVideoMedia) || feedsToSet.size > 1) {
                Column {
                    Row(Modifier.fillMaxWidth()) {
                        var showDialog by remember { mutableStateOf(false) }
                        val isDemuxed = remember { clientByFeed(feedToSet)?.attributes?.hasSeparateAVs == true }
                        if (showDialog) VideoModeDialog(initMode = feedToSet.videoModePolicy, isDemuxed = isDemuxed, muxed = feedToSet.useMuxedVideo, onDismiss = { showDialog = false }) { mode, muxed ->
                            videoModeSummaryResId = when (mode) {
                                VideoMode.DEFAULT -> R.string.global_default
                                VideoMode.WINDOW -> R.string.video_mode_window
                                VideoMode.FULL_SCREEN -> R.string.video_mode_fullscreen
                                VideoMode.AUDIO_ONLY -> R.string.video_mode_audio_only
                            }
                            appIOScope.launch {
                                realm.write {
                                    for (f in feedsToSet) {
                                        if (f.hasVideoMedia) findLatest(f)?.let {
                                            it.videoModePolicy = mode
                                            it.useMuxedVideo = mode != VideoMode.AUDIO_ONLY && muxed
                                        }
                                    }
                                }
                                val media = theatres[0].mPlayerFlow.value?.curMediaFlow?.value
                                val isPlaying = theatres[0].mPlayerFlow.value?.isPlaying
                                if (media?.feedId in feedsToSet.map { it.id }) withContext(Dispatchers.Main) {
                                    forcePlaybackReset = true
                                    if (isPlaying == true) PlaybackStarter(media!!).shouldStreamThisTime(null).start()
                                    theatres[0].mPlayerFlow.value?.playingVideoFlow?.value = mode != VideoMode.AUDIO_ONLY
                                }
                            }
                        }
                        Icon(Icons.Filled.Delete, "", tint = textColor)
                        Spacer(modifier = Modifier.width(20.dp))
                        Text(text = stringResource(R.string.video_mode), style = CustomTextStyles.titleCustom, color = buttonColor, modifier = Modifier.clickable { showDialog = true })
                        Spacer(modifier = Modifier.width(30.dp))
                        Text(text = stringResource(videoModeSummaryResId), style = MaterialTheme.typography.bodyMedium, color = textColor)
                    }
                }
            }
            // qualities
            val haveMultiQ = remember(feedsToSet.size) { (feedsToSet.size > 1 && clientsHaveMultiQ()) }
            if (extClient?.attributes?.hasMultiQualities == true || feedToSet.isSynthetic() || haveMultiQ) {
                //                    audio quality
                if (extClient?.attributes?.hasVideo != true || (!feedToSet.useMuxedVideo && (extClient.attributes?.hasSeparateAVs == true || feedToSet.isSynthetic())) || haveMultiQ) Column {
                    var showDialog by remember { mutableStateOf(false) }
                    if (showDialog) SetAVQuality(selectedOption = audioQuality, onDismiss = { showDialog = false }) { type ->
                        audioQuality = type.tag
                        appIOScope.launch {
                            realm.write {
                                for (f in feedsToSet) {
                                    val client = clientByFeed(f)
                                    if (client?.attributes?.hasSeparateAVs == true) findLatest(f)?.let {
                                        if (!it.hasVideoMedia) it.hasVideoMedia = true
                                        it.audioQuality = type.code
                                    }
                                }
                            }
                            val media = theatres[0].mPlayerFlow.value?.curMediaFlow?.value
                            val isPlaying = theatres[0].mPlayerFlow.value?.isPlaying
                            if (media?.feedId in feedsToSet.map { it.id }) withContext(Dispatchers.Main) {
                                forcePlaybackReset = true
                                if (isPlaying == true) PlaybackStarter(media!!).shouldStreamThisTime(null).start()
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth()) {
                        Icon(ImageVector.vectorResource(id = R.drawable.baseline_audiotrack_24), "", tint = textColor)
                        Spacer(modifier = Modifier.width(20.dp))
                        Text(text = stringResource(R.string.pref_feed_audio_quality), style = CustomTextStyles.titleCustom, color = buttonColor,
                            modifier = Modifier.clickable {
//                                audioQuality = feed.audioQualitySetting.tag
                                showDialog = true
                            })
                        Spacer(modifier = Modifier.width(30.dp))
                        Text(audioQuality, style = MaterialTheme.typography.bodyMedium, color = textColor)
                    }
                    Text(text = stringResource(R.string.pref_feed_audio_quality_sum), style = MaterialTheme.typography.bodyMedium, color = textColor)
                }
                if (extClient?.attributes?.hasVideo == true && (feedToSet.useMuxedVideo || feedToSet.videoModePolicy != VideoMode.AUDIO_ONLY || extClient.attributes?.hasSeparateAVs == false || feedToSet.isSynthetic()) || haveMultiQ) {
                    //                    video quality
                    Column {
                        var showDialog by remember { mutableStateOf(false) }
                        if (showDialog) SetAVQuality(selectedOption = videoQuality, onDismiss = { showDialog = false }) { type->
                            videoQuality = type.tag
                            appIOScope.launch {
                                realm.write {
                                    for (f in feedsToSet) {
                                        val client = clientByFeed(f)
                                        if (client?.attributes?.hasMultiQualities == true && f.videoModePolicy != VideoMode.AUDIO_ONLY) findLatest(f)?.videoQuality = type.code
                                    }
                                }
                                val media = theatres[0].mPlayerFlow.value?.curMediaFlow?.value
                                val isPlaying = theatres[0].mPlayerFlow.value?.isPlaying
                                if (media?.feedId in feedsToSet.map { it.id }) withContext(Dispatchers.Main) {
                                    forcePlaybackReset = true
                                    if (isPlaying == true) PlaybackStarter(media!!).shouldStreamThisTime(null).start()
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth()) {
                            Icon(ImageVector.vectorResource(id = R.drawable.ic_videocam), "", tint = textColor)
                            Spacer(modifier = Modifier.width(20.dp))
                            Text(text = stringResource(R.string.pref_feed_video_quality), style = CustomTextStyles.titleCustom, color = buttonColor, modifier = Modifier.clickable { showDialog = true })
                            Spacer(modifier = Modifier.width(30.dp))
                            Text(videoQuality, style = MaterialTheme.typography.bodyMedium, color = textColor)
                        }
                        Text(text = stringResource(R.string.pref_feed_video_quality_sum), style = MaterialTheme.typography.bodyMedium, color = textColor)
                    }
                }
            }

            var autoDLEQIndex by remember { mutableIntStateOf(when {
                feedToSet.autoEnqueue -> 0
                feedToSet.autoDownload -> 2
                else -> 1
            }) }
            //                    prefer streaming
            var preferStreaming by remember { mutableStateOf(feedToSet.prefStreamOverDownload) }
            if (extClient?.supportDownload != false || !preferStreaming || feedsToSet.size > 1) {
                TitleSummarySwitch(R.string.pref_stream_over_download_title, R.string.pref_stream_over_download_sum, R.drawable.ic_stream, preferStreaming) {
                    preferStreaming = it
                    if (preferStreaming) {
                        prefStreamOverDownload = true
                        if (autoDLEQIndex == 2) autoDLEQIndex = 0
                    }
                    appIOScope.launch {
                        realm.write { for (f in feedsToSet) {
                            val client = clientByFeed(f)
                            if (client?.supportDownload != false || !preferStreaming) findLatest(f)?.let { f ->
                                f.prefStreamOverDownload = preferStreaming
                                if (preferStreaming) f.autoDownload = false
                            }
                        } }
                    }
                }
            }

            //                    preferred action
            val actions = remember { listOf("Auto") + (if (extClient?.supportDownload != false) playActions.map { it.name }  else listOf()) + streamActions.map { it.name } + listOf(ButtonTypes.TTS_NOW.name, ButtonTypes.TTS.name, ButtonTypes.WEBSITE.name) }
            val curAction = remember(feedToSet.prefActionType) { feedToSet.prefActionType ?: "Auto" }
            var showChooseAction by remember { mutableStateOf(false) }
            if (showChooseAction) Popup(onDismissRequest = { showChooseAction = false }, alignment = Alignment.TopStart, offset = IntOffset(100, 100), properties = PopupProperties(focusable = true)) {
                Card(modifier = Modifier.width(300.dp), shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, borderColor), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(10.dp)) {
                        for (action in actions) {
                            FilterChip(label = { Text(action) }, selected = curAction == action, border = filterChipBorder(curAction == action),
                                onClick = {
                                    if (action == "Auto") appIOScope.launch { realm.write { for (f in feedsToSet) { findLatest(f)?.let { it.prefActionType = null } } } }
                                    else {
                                        if (action in streamActions.map { it.name }) preferStreaming = true else if (action in playActions.map { it.name }) preferStreaming = false
                                        if (preferStreaming) {
                                            prefStreamOverDownload = true
                                            if (autoDLEQIndex == 2) autoDLEQIndex = 0
                                        }
                                        appIOScope.launch {
                                            realm.write {
                                                for (f in feedsToSet) {
                                                    findLatest(f)?.let {
                                                        it.prefActionType = action
                                                        it.prefStreamOverDownload = preferStreaming
                                                        if (preferStreaming) it.autoDownload = false
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    showChooseAction = false
                                })
                        }
                    }
                }
            }
            Column {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Icon(ImageVector.vectorResource(id = R.drawable.play_stream_svgrepo_com), "", tint = textColor)
                    Spacer(modifier = Modifier.width(20.dp))
                    Text(text = stringResource(R.string.preferred_action), style = CustomTextStyles.titleCustom, color = buttonColor, modifier = Modifier.clickable { showChooseAction = true })
                }
                Text(text = stringResource(R.string.preferred_action_sum), style = MaterialTheme.typography.bodyMedium, color = textColor)
            }

            //                    playback speed
            Column {
                Row(Modifier.fillMaxWidth()) {
                    val showDialog = remember { mutableStateOf(false) }
                    if (showDialog.value) PlaybackSpeedDialog(feedsToSet, initSpeed = feedToSet.playSpeed, maxSpeed = 3f,
                        onDismiss = { showDialog.value = false }) { newSpeed -> appIOScope.launch { realm.write { for (f in feedsToSet) { findLatest(f)?.playSpeed = newSpeed } } } }
                    Icon(ImageVector.vectorResource(id = R.drawable.ic_playback_speed), "", tint = textColor)
                    Spacer(modifier = Modifier.width(20.dp))
                    Text(text = stringResource(R.string.playback_speed), style = CustomTextStyles.titleCustom, color = buttonColor, modifier = Modifier.clickable { showDialog.value = true })
                }
                Text(text = stringResource(R.string.pref_feed_playback_speed_sum), style = MaterialTheme.typography.bodyMedium, color = textColor)
            }

            //              skip silence
            Column {
                Row(Modifier.fillMaxWidth()) {
                    Icon(ImageVector.vectorResource(id = R.drawable.ic_volume_adaption), "", tint = textColor)
                    Spacer(modifier = Modifier.width(20.dp))
                    Text(text = stringResource(R.string.pref_skip_silence_title), style = CustomTextStyles.titleCustom, color = textColor)
                }
                var selectedIndex by remember { mutableIntStateOf(0) }
                val options = listOf(stringResource(R.string.global), stringResource(R.string.off), stringResource(R.string.on))
                SingleChoiceSegmentedButtonRow {
                    options.forEachIndexed { index, label ->
                        SegmentedButton(
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                            onClick = {
                                selectedIndex = index
                                appIOScope.launch { realm.write { for (f in feedsToSet) { findLatest(f)?.let { f ->
                                    if (selectedIndex == 0) f.skipSilence = null
                                    else f.skipSilence = selectedIndex == 3
                                } } } }
                            },
                            selected = index == selectedIndex
                        ) { Text(label) }
                    }
                }
                Text(text = stringResource(R.string.pref_skip_silence_sum), style = MaterialTheme.typography.bodyMedium, color = textColor)
            }
            //                    auto skip
            Column {
                Row(Modifier.fillMaxWidth()) {
                    val showDialog = remember { mutableStateOf(false) }
                    @Composable
                    fun AutoSkipDialog(onDismiss: () -> Unit) {
                        CommonPopupCard(onDismiss = onDismiss) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                var intro by remember { mutableIntStateOf((feedToSet.introSkip)) }
                                NumberEditor(intro, label = stringResource(R.string.skip_first_hint), nz = false, instant = true, modifier = Modifier) { intro = it }
                                var ending by remember { mutableIntStateOf((feedToSet.endingSkip)) }
                                NumberEditor(ending, label = stringResource(R.string.skip_last_hint), nz = false, instant = true, modifier = Modifier) { ending = it }
                                Button(onClick = {
                                    appIOScope.launch {
                                        realm.write { for (f in feedsToSet) { findLatest(f)?.let {
                                            it.introSkip = intro
                                            it.endingSkip = ending
                                        } } }
                                    }
                                    onDismiss()
                                }) { Text(stringResource(R.string.confirm_label)) }
                            }
                        }
                    }
                    if (showDialog.value) AutoSkipDialog(onDismiss = { showDialog.value = false })
                    Icon(ImageVector.vectorResource(id = R.drawable.ic_skip_24dp), "", tint = textColor)
                    Spacer(modifier = Modifier.width(20.dp))
                    Text(text = stringResource(R.string.pref_feed_skip), style = CustomTextStyles.titleCustom, color = buttonColor, modifier = Modifier.clickable { showDialog.value = true })
                }
                Text(text = stringResource(R.string.pref_feed_skip_sum), style = MaterialTheme.typography.bodyMedium, color = textColor)
            }
            //                    volume adaption
            Column {
                Row(Modifier.fillMaxWidth()) {
                    val showDialog = remember { mutableStateOf(false) }
                    @Composable
                    fun VolumeAdaptionDialog(onDismiss: () -> Unit) {
                        CommonPopupCard(onDismiss = { onDismiss() }) {
                            val [selectedOption, onOptionSelected] = remember { mutableStateOf(feedToSet.volumeAdaptionSetting ) }
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                VolumeAdaptionSetting.entries.forEach { item ->
                                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(checked = (item == selectedOption),
                                            onCheckedChange = {
                                                Logd(TAG) { "row clicked: $item $selectedOption" }
                                                if (item != selectedOption) {
                                                    onOptionSelected(item)
                                                    appIOScope.launch { realm.write { for (f in feedsToSet) { findLatest(f)?.volumeAdaptionSetting = item } } }
                                                    onDismiss()
                                                }
                                            }
                                        )
                                        Text(text = stringResource(item.resId), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 16.dp))
                                    }
                                }
                            }
                        }
                    }
                    if (showDialog.value) VolumeAdaptionDialog(onDismiss = { showDialog.value = false })
                    Icon(ImageVector.vectorResource(id = R.drawable.ic_volume_adaption), "", tint = textColor)
                    Spacer(modifier = Modifier.width(20.dp))
                    Text(text = stringResource(R.string.volume_adaptation), style = CustomTextStyles.titleCustom, color = buttonColor, modifier = Modifier.clickable { showDialog.value = true })
                }
                Text(text = stringResource(R.string.volume_adaptation_summary), style = MaterialTheme.typography.bodyMedium, color = textColor)
            }
            // transcript start pos
            Column(modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.caption_start), color = textColor, style = CustomTextStyles.titleCustom, fontWeight = FontWeight.Bold, modifier = Modifier.weight(0.5f))
                    var showIcon by remember { mutableStateOf(false) }
                    val startStrings = remember { durationStringAdapt(feedToSet.transcriptStartPos).split(":") }
                    var minutes by remember { mutableIntStateOf(if (startStrings.size > 1) startStrings[1].toIntOrNull() ?: 0 else 0) }
                    var seconds by remember { mutableIntStateOf(if (startStrings.isNotEmpty()) startStrings[0].toIntOrNull() ?: 0 else 0) }
                    NumberEditor(minutes, stringResource(R.string.minute), nz = true, instant = true, modifier = Modifier.weight(0.4f)) {
                        minutes = it
                        showIcon = true
                    }
                    NumberEditor(seconds, stringResource(R.string.second), nz = true, instant = true, modifier = Modifier.weight(0.4f)) {
                        seconds = it
                        showIcon = true
                    }
                    if (showIcon) Icon(imageVector = Icons.Filled.Settings, contentDescription = "Settings icon", modifier = Modifier.padding(start = 10.dp).size(30.dp).clickable {
                        appIOScope.launch {
                            val startms = (minutes * 60 + seconds) * 1000
                            realm.write { for (f in feedsToSet) findLatest(f)?.let { it.transcriptStartPos = startms } }
                        }
                        showIcon = false
                    })
                }
                Text(stringResource(R.string.transcript_start_sum), color = textColor, style = MaterialTheme.typography.labelSmall)
            }

            HorizontalDivider(modifier = Modifier.fillMaxWidth(), thickness = DividerDefaults.Thickness, color = MaterialTheme.colorScheme.outlineVariant)
            //                    max episodes
            if (feedToSet.id > MAX_SYNTHETIC_ID || feedsToSet.size > 1) {
                var episodesLimit by remember { mutableIntStateOf(feedToSet.limitEpisodesCount) }
                Column {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Refresh, "", tint = textColor)
                        Spacer(modifier = Modifier.width(20.dp))
                        Text(text = stringResource(R.string.limit_episodes_to), style = CustomTextStyles.titleCustom, color = textColor)
                        Spacer(modifier = Modifier.weight(1f))
                        NumberEditor(feedToSet.limitEpisodesCount, label = "0 = unlimited", nz = false, modifier = Modifier.width(150.dp)) {
                            episodesLimit = it
                            appIOScope.launch { realm.write { for (f in feedsToSet) if (f.id > MAX_SYNTHETIC_ID) findLatest(f)?.limitEpisodesCount = it } }
                        }
                    }
                    Text(text = stringResource(R.string.limit_episodes_to_sum), style = MaterialTheme.typography.bodyMedium, color = textColor)
                }
                if (episodesLimit > 0) {
                    var trimOrder by remember { mutableStateOf(feedToSet.sortForTrim) }
                    val ad = remember(trimOrder) { (trimOrder.code % 2).let { if (it == 0) "Desc" else "Asc" } }
                    Text(text = "${stringResource(R.string.trim_episodes_by)}: ${stringResource(trimOrder.res)} $ad", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = (trimOrder != EpisodeSortOrder.DATE_DESC), onCheckedChange = { checked->
                            trimOrder = if (checked) feedToSet.episodeSortOrder else EpisodeSortOrder.DATE_DESC
                            appIOScope.launch { realm.write { for (f in feedsToSet) findLatest(f)?.let { it.sortForTrim = trimOrder } } }
                        })
                        Text(text = stringResource(R.string.Use_current_order), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }

            var useEpisodeImage by remember { mutableStateOf(feedToSet.useEpisodeImage) }
            var useWideLayout by remember { mutableStateOf(feedToSet.useWideLayout) }
            TitleSummarySwitch(R.string.use_episode_image, R.string.use_episode_image_summary, R.drawable.outline_broken_image_24, useEpisodeImage) {
                useEpisodeImage = it
                appIOScope.launch {
                    realm.write {
                        for (f in feedsToSet) {
                            val f_ = findLatest(f)
                            f_?.useEpisodeImage = it
                            if (!it) {
                                useWideLayout = false
                                f_?.useWideLayout = false
                            }
                        }
                    }
                }
            }
            if (useEpisodeImage) {
                TitleSummarySwitch(R.string.use_wide_layout, R.string.use_wide_layout_summary, R.drawable.rounded_responsive_layout_24, useWideLayout) {
                    useWideLayout = it
                    appIOScope.launch { realm.write { for (f in feedsToSet) { findLatest(f)?.useWideLayout = it } } }
                }
            }

            // sorting
            var showSortDialog by remember { mutableStateOf(false) }
            if (showSortDialog) {
                EpisodeSortDialog(initOrder = feedToSet.episodeSortOrder, onDismiss = { showSortDialog = false }) { order ->
                    appIOScope.launch { realm.write { for (f in feedsToSet) { findLatest(f)?.let { f -> f.episodeSortOrder = order ?: EpisodeSortOrder.DATE_DESC } } } }
                }
            }
            Column {
                Row(Modifier.fillMaxWidth()) {
                    Icon(ImageVector.vectorResource(id = R.drawable.arrows_sort), "", tint = textColor)
                    Spacer(modifier = Modifier.width(20.dp))
                    Text(text = stringResource(R.string.sort), style = CustomTextStyles.titleCustom, color = buttonColor, modifier = Modifier.clickable { showSortDialog = true })
                }
                Text(text = stringResource(R.string.sort_sum), style = MaterialTheme.typography.bodyMedium, color = textColor)
            }
            // filtering
            var showFilterDialog by remember {  mutableStateOf(false) }
            if (showFilterDialog) {
                EpisodesFilterDialog(filter_ = feedToSet.episodeFilter, onDismiss = { showFilterDialog = false }) { filter ->
                    appIOScope.launch { realm.write { for (f in feedsToSet) { findLatest(f)?.let { f -> f.episodeFilter = filter } } } }
                }
            }
            Column {
                Row(Modifier.fillMaxWidth()) {
                    Icon(ImageVector.vectorResource(id = R.drawable.ic_filter), "", tint = textColor)
                    Spacer(modifier = Modifier.width(20.dp))
                    Text(text = stringResource(R.string.filter), style = CustomTextStyles.titleCustom, color = buttonColor, modifier = Modifier.clickable { showFilterDialog = true })
                }
                Text(text = stringResource(R.string.filter_sum), style = MaterialTheme.typography.bodyMedium, color = textColor)
            }

            HorizontalDivider(modifier = Modifier.fillMaxWidth(), thickness = DividerDefaults.Thickness, color = MaterialTheme.colorScheme.outlineVariant)
            // automation
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(ImageVector.vectorResource(id = R.drawable.outline_automation_24), "", tint = textColor)
                Spacer(modifier = Modifier.width(20.dp))
                Text(text = stringResource(R.string.automation), style = CustomTextStyles.titleCustom, color = textColor)
            }

            //                    refresh
            if ((feedToSet.inNormalVolume && feedToSet.id > MAX_SYNTHETIC_ID) || feedToSet.liveSearchString.isNotBlank() || feedsToSet.size > 1) {
                var autoUpdate by remember { mutableStateOf(feedToSet.keepUpdated) }
                TitleSummarySwitch(R.string.keep_updated, R.string.keep_updated_summary, R.drawable.ic_refresh, autoUpdate) {
                    autoUpdate = it
                    appIOScope.launch { realm.write { for (f in feedsToSet) { if (f.id > MAX_SYNTHETIC_ID || f.liveSearchString.isNotBlank()) findLatest(f)?.keepUpdated = autoUpdate } } }
                }
                var acceptTiny by remember { mutableStateOf(feedToSet.acceptTinyEpisodes) }
                TitleSummarySwitch(R.string.accept_tiny_episodes, R.string.accept_tiny_episodes_sum, R.drawable.ic_refresh, acceptTiny) {
                    acceptTiny = it
                    appIOScope.launch { realm.write { for (f in feedsToSet) { if (f.id > MAX_SYNTHETIC_ID || f.liveSearchString.isNotBlank()) findLatest(f)?.acceptTinyEpisodes = acceptTiny } } }
                }
            }

            SingleChoiceSegmentedButtonRow {
                val dleqOptions = listOf(stringResource(R.string.enqueue), stringResource(R.string.off), stringResource(R.string.download))
                dleqOptions.forEachIndexed { index, label ->
                    val isOptionEnabled = when (index) {
                        0 -> (feedToSet.inNormalVolume && curPrefQueue != "None") || feedsToSet.size > 1
                        2 -> ((feedToSet.inNormalVolume && extClient?.supportDownload != false) || feedsToSet.size > 1) && appPrefs.enableAutoDl && !preferStreaming
                        else -> true
                    }
                    SegmentedButton(shape = SegmentedButtonDefaults.itemShape(index = index, count = dleqOptions.size), enabled = isOptionEnabled,  selected = index == autoDLEQIndex,
                        onClick = {
                            autoDLEQIndex = index
                            appIOScope.launch {
                                realm.write {
                                    for (f in feedsToSet) { findLatest(f)?.let { f ->
                                        f.autoEnqueue = autoDLEQIndex == 0
                                        f.autoDownload = false
                                        if (autoDLEQIndex == 2 && clientByFeed(f)?.supportDownload != false) f.autoDownload = true
                                        if (f.autoDLEQs.isEmpty()) f.autoDLEQs.add(AutoDLEQ())
                                        else f.autoDLEQs[0] = AutoDLEQ()
                                    } }
                                }
                            }
                        }
                    ) { Text(label, maxLines = 1) }
                }
            }

            if (autoDLEQIndex == 1 && (feedToSet.inNormalVolume || feedsToSet.size > 1)) {
                Text(text = stringResource(R.string.auto_enqueue_sum), style = MaterialTheme.typography.bodyMedium, color = textColor)
                if (curPrefQueue == "None") Text(text = stringResource(R.string.auto_enqueue_sum1), style = MaterialTheme.typography.bodyMedium, color = textColor)
                Text(text = stringResource(R.string.auto_download_sum), style = MaterialTheme.typography.bodyMedium, color = textColor)
                if (!appPrefs.enableAutoDl) Text(text = stringResource(R.string.auto_download_disabled_sum), style = MaterialTheme.typography.bodyMedium, color = textColor)
            }

            if (autoDLEQIndex in listOf(0, 2)) {
                var newValue by remember { mutableIntStateOf((feedToSet.autoDLMaxEpisodes)) }
                @Composable
                fun SetAutoDLEQCacheDialog(onDismiss: () -> Unit) {
                    var tmpVal by remember { mutableIntStateOf((feedToSet.autoDLMaxEpisodes)) }
                    CommonPopupCard(onDismiss = onDismiss) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            NumberEditor(tmpVal, label = stringResource(R.string.max_episodes_cache), nz = false, instant = true, modifier = Modifier) { tmpVal = it }
                            //                    counting played
                            var countingPlayed by remember { mutableStateOf(feedToSet.countingPlayed) }
                            if (autoDLEQIndex == 2) Column {
                                HorizontalDivider(modifier = Modifier.fillMaxWidth().padding(top = 5.dp))
                                Row(Modifier.fillMaxWidth()) {
                                    Checkbox(checked = countingPlayed, modifier = Modifier.height(24.dp), onCheckedChange = { countingPlayed = it })
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(text = stringResource(R.string.pref_auto_download_counting_played_title), style = MaterialTheme.typography.bodyMedium, color = textColor)
                                }
                                Text(text = stringResource(R.string.pref_auto_download_counting_played_summary), style = MaterialTheme.typography.labelSmall, color = textColor)
                                HorizontalDivider(modifier = Modifier.fillMaxWidth().padding(top = 5.dp))
                            }
                            Button(onClick = {
                                if (tmpVal > 0) {
                                    appIOScope.launch {
                                        realm.write { for (f in feedsToSet) { findLatest(f)?.let {
                                            it.autoDLMaxEpisodes = tmpVal
                                            if (autoDLEQIndex == 2) it.countingPlayed = countingPlayed
                                        } } }
                                    }
                                    newValue = tmpVal
                                    onDismiss()
                                }
                            }) { Text(stringResource(R.string.confirm_label)) }
                        }
                    }
                }
                //                    episode cache
                Column(modifier = Modifier.padding(start = 20.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        val showDialog = remember { mutableStateOf(false) }
                        if (showDialog.value) SetAutoDLEQCacheDialog(onDismiss = { showDialog.value = false })
                        Text(text = stringResource(R.string.pref_episode_cache_title), style = CustomTextStyles.titleCustom, color = buttonColor, modifier = Modifier.clickable { showDialog.value = true })
                        Spacer(modifier = Modifier.width(30.dp))
                        Text(newValue.toString(), style = MaterialTheme.typography.bodyMedium, color = textColor)
                    }
                    Text(text = stringResource(R.string.pref_episode_cache_summary), style = MaterialTheme.typography.bodyMedium, color = textColor)
                }

                //                    include Soon
                Column(modifier = Modifier.padding(start = 20.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        Text(text = stringResource(R.string.pref_auto_download_include_soon_title), style = CustomTextStyles.titleCustom, color = textColor)
                        Spacer(modifier = Modifier.weight(1f))
                        var checked by remember { mutableStateOf(feedToSet.autoDLSoon) }
                        Switch(checked = checked, modifier = Modifier.height(24.dp),
                            onCheckedChange = {
                                checked = it
                                appIOScope.launch { realm.write { for (f in feedsToSet) { findLatest(f)?.autoDLSoon = checked } } }
                            }
                        )
                    }
                    Text(text = stringResource(R.string.pref_auto_download_include_soon_summary), style = MaterialTheme.typography.bodyMedium, color = textColor)
                }

                @Composable
                fun ConfigAutoDLEQ(index: Int) {
                    Text(text = stringResource(R.string.algorithm) + " ${index+1}: ", style = CustomTextStyles.titleCustom, color = textColor, modifier = Modifier.padding(start = 20.dp))
                    if (feedsToSet.isNotEmpty() && feedToSet.autoDLEQs.isEmpty()) feedToSet = feedById(feedsToSet[0].id, force = true) ?: (Feed().apply { autoDLEQs.add(AutoDLEQ()) } )
                    val autoDLEQ = remember(feedToSet.autoDLEQs.size, index) { if (feedToSet.autoDLEQs.isEmpty()) AutoDLEQ() else feedToSet.autoDLEQs[index] }
                    val [selectedPolicy, onPolicySelected] = remember(autoDLEQ) { mutableStateOf(autoDLEQ.autoDLPolicy) }
                    var episodesSortOrder by remember(autoDLEQ) { mutableStateOf(autoDLEQ.episodesSortOrderADL) }
                    var episodeFilter by remember(autoDLEQ) { mutableStateOf(autoDLEQ.episodeFilterADL) }
                    @Composable
                    fun AutoDLEQPolicyDialog(onDismiss: () -> Unit) {
                        AlertDialog(modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.tertiary, MaterialTheme.shapes.extraLarge), onDismissRequest = { onDismiss() },
                            title = { Text(stringResource(R.string.feed_automation_policy), style = CustomTextStyles.titleCustom) },
                            text = {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    AutoDLEQPolicy.entries.forEach { policy ->
                                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                            Checkbox(checked = (policy == selectedPolicy), onCheckedChange = { onPolicySelected(policy) })
                                            Text(text = stringResource(policy.resId), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 8.dp))
                                        }
                                        if (selectedPolicy == AutoDLEQPolicy.ONLY_NEW && policy == selectedPolicy)
                                            Row(Modifier.fillMaxWidth().padding(start = 30.dp), verticalAlignment = Alignment.CenterVertically) {
                                                var replaceChecked by remember { mutableStateOf(selectedPolicy.replace) }
                                                Checkbox(checked = replaceChecked, onCheckedChange = {
                                                    replaceChecked = it
                                                    selectedPolicy.replace = it
                                                    policy.replace = it
                                                })
                                                Text(text = stringResource(R.string.replace), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp))
                                            }
                                    }
//                                    if (selectedPolicy == AutoDLEQPolicy.FILTER_SORT) Text(stringResource(R.string.current_filter_sort_sum), color = textColor, style = MaterialTheme.typography.labelSmall)
                                }
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    Logd(TAG) { "autoDLPolicy: ${selectedPolicy.name} ${selectedPolicy.replace}" }
                                    appIOScope.launch {
                                        realm.write { for (f in feedsToSet) { findLatest(f)?.let {
                                            Logd(TAG) { "feed episodeFilter: ${it.episodeFilter} episodeSortOrder: ${it.episodeSortOrder}" }
                                            it.autoDLEQs[index].autoDLPolicy = selectedPolicy
                                            if (selectedPolicy == AutoDLEQPolicy.FILTER_SORT) {
                                                it.autoDLEQs[index].episodeFilterADL = it.episodeFilter
                                                it.autoDLEQs[index].episodesSortOrderADL = it.episodeSortOrder
                                                episodesSortOrder = it.episodeSortOrder
                                                episodeFilter = it.episodeFilter
                                            }
                                        } } }
                                    }
                                    onDismiss()
                                }) { Text(stringResource(R.string.confirm_label)) }
                            },
                            dismissButton = { TextButton(onClick = { onDismiss() }) { Text(stringResource(R.string.cancel_label)) } }
                        )
                    }
                    //                    automation policy
                    Column(modifier = Modifier.padding(start = 20.dp, bottom = 5.dp)) {
                        Row(Modifier.fillMaxWidth()) {
                            val showDialog = remember { mutableStateOf(false) }
                            if (showDialog.value) AutoDLEQPolicyDialog(onDismiss = { showDialog.value = false })
                            Text(text = stringResource(R.string.feed_automation_policy) + ":", style = CustomTextStyles.titleCustom, color = buttonColor, modifier = Modifier.clickable { showDialog.value = true })
                            Text(stringResource(selectedPolicy.resId), modifier = Modifier.padding(start = 20.dp))
                        }
                    }
                    if (selectedPolicy != AutoDLEQPolicy.FILTER_SORT) {
                        @Composable
                        fun AutoDownloadFilterDialog(filter: FeedAutoDLEQFilter, inexcl: ADLIncExc, onDismiss: () -> Unit, onConfirmed: (FeedAutoDLEQFilter) -> Unit) {
                            fun toFilterString(words: List<String>): String {
                                val result = StringBuilder()
                                for (word in words) result.append("\"").append(word).append("\" ")
                                return result.toString()
                            }
                            Dialog(properties = DialogProperties(usePlatformDefaultWidth = false), onDismissRequest = onDismiss) {
                                Surface(modifier = Modifier.fillMaxWidth().padding(16.dp), shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, borderColor)) {
                                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(stringResource(R.string.episode_filters_label), fontSize = MaterialTheme.typography.headlineSmall.fontSize, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 4.dp))
                                        val termList = remember { if (inexcl == ADLIncExc.EXCLUDE) filter.excludeTerms.toMutableStateList() else filter.includeTerms.toMutableStateList() }
                                        var filterMinDuration by remember { mutableStateOf(filter.hasMinDurationFilter()) }
                                        var filterMaxDuration by remember { mutableStateOf(filter.hasMaxDurationFilter()) }
                                        var markPlayedChecked by remember { mutableStateOf(filter.markExcludedPlayed) }
                                        fun isFilterEnabled(): Boolean = termList.isNotEmpty() || filterMinDuration || filterMaxDuration || markPlayedChecked
                                        var filtermodifier by remember { mutableStateOf(isFilterEnabled()) }
                                        val textRes = remember { if (inexcl == ADLIncExc.EXCLUDE) R.string.exclude_terms else R.string.include_terms }
                                        Row {
                                            Checkbox(checked = filtermodifier, onCheckedChange = { isChecked ->
                                                filtermodifier = isChecked
                                                if (!filtermodifier) {
                                                    termList.clear()
                                                    filterMinDuration = false
                                                    filterMaxDuration = false
                                                    markPlayedChecked = false
                                                }
                                            })
                                            Text(text = stringResource(textRes), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                        }
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                            termList.forEach {
                                                FilterChip(onClick = {  }, label = { Text(it) }, selected = false,
                                                    trailingIcon = { Icon(imageVector = Icons.Filled.Close, contentDescription = "Close icon", modifier = Modifier.size(FilterChipDefaults.IconSize).clickable { termList.remove(it) }) })
                                            }
                                        }
                                        val text = rememberTextFieldState(initialText = "")
                                        fun setText() {
                                            if (text.text.isNotBlank()) {
                                                val newWord = text.text.toString().replace("\"", "").trim { it <= ' ' }
                                                if (newWord.isNotBlank() && newWord !in termList) {
                                                    termList.add(newWord)
                                                    text.edit { replace(0, length, "")}
                                                }
                                                filtermodifier = isFilterEnabled()
                                            }
                                        }
                                        TextField(state = text, placeholder = { Text(stringResource(R.string.add_term_hint)) }, keyboardOptions = KeyboardOptions.Default.copy(imeAction = ImeAction.Done),
                                            onKeyboardAction = { setText() },
                                            trailingIcon = { Icon(imageVector = Icons.Filled.Add, contentDescription = "Add term", modifier = Modifier.size(30.dp).clickable {
                                                setText(); focusManager.clearFocus()
                                            }) },
                                            textStyle = LocalTextStyle.current.copy(color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.bodyMedium.fontSize, fontWeight = FontWeight.Bold), modifier = Modifier.fillMaxWidth().trackAsTextField()
                                        )
                                        HorizontalDivider(modifier = Modifier.fillMaxWidth().padding(top = 5.dp))
                                        var filterMinDurationMinutes by remember { mutableIntStateOf((filter.minDurationFilter / 60)) }
                                        var filterMaxDurationMinutes by remember { mutableIntStateOf((filter.maxDurationFilter / 60)) }
                                        if (inexcl == ADLIncExc.EXCLUDE) {
                                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                                Checkbox(checked = filterMinDuration, onCheckedChange = { isChecked ->
                                                    filterMinDuration = isChecked
                                                    filtermodifier = isFilterEnabled()
                                                })
                                                Text(text = stringResource(R.string.exclude_shorter_than), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                                if (filterMinDuration) {
                                                    NumberEditor(filterMinDurationMinutes, stringResource(R.string.time_minutes), nz = true, instant = true, modifier = Modifier.width(50.dp).height(30.dp).border(1.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small)) {
                                                        filterMinDurationMinutes = it
                                                    }
                                                }
                                            }
                                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                                Checkbox(checked = filterMaxDuration, onCheckedChange = { isChecked ->
                                                    filtermodifier = isFilterEnabled()
                                                    filterMaxDuration = isChecked
                                                })
                                                Text(text = stringResource(R.string.exclude_longer_than), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                                if (filterMaxDuration) {
                                                    NumberEditor(filterMaxDurationMinutes, stringResource(R.string.time_minutes), nz = true, instant = true, modifier = Modifier.width(50.dp).height(30.dp).border(1.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small)) {
                                                        filterMaxDurationMinutes = it
                                                    }
                                                }
                                            }
                                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                                Checkbox(checked = markPlayedChecked, onCheckedChange = { isChecked ->
                                                    filtermodifier = isFilterEnabled()
                                                    markPlayedChecked = isChecked
                                                })
                                                Text(text = stringResource(R.string.mark_excluded_episodes_played), style = MaterialTheme.typography.bodyMedium)
                                            }
                                        }
                                        Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp)) {
                                            Button(onClick = {
                                                if (inexcl == ADLIncExc.EXCLUDE) {
                                                    if (filtermodifier) {
                                                        val minDuration = if (filterMinDuration) filterMinDurationMinutes * 60 else -1
                                                        val maxDuration = if (filterMaxDuration) filterMaxDurationMinutes * 60 else -1
                                                        val excludeFilter = toFilterString(termList)
                                                        onConfirmed(FeedAutoDLEQFilter(filter.includeFilterRaw, excludeFilter, minDuration, maxDuration, markPlayedChecked))
                                                    } else onConfirmed(FeedAutoDLEQFilter())
                                                } else {
                                                    if (filtermodifier) {
                                                        val includeFilter = toFilterString(termList)
                                                        onConfirmed(FeedAutoDLEQFilter(includeFilter, filter.excludeFilterRaw, filter.minDurationFilter, filter.maxDurationFilter, filter.markExcludedPlayed))
                                                    } else onConfirmed(FeedAutoDLEQFilter())
                                                }
                                                onDismiss()
                                            }) { Text(stringResource(R.string.confirm_label)) }
                                            Spacer(Modifier.weight(1f))
                                            Button(onClick = { onDismiss() }) { Text(stringResource(R.string.cancel_label)) }
                                        }
                                    }
                                }
                            }
                        }
                        //                    inclusive filter
                        Column(modifier = Modifier.padding(start = 20.dp)) {
                            Row(Modifier.fillMaxWidth()) {
                                val showDialog = remember { mutableStateOf(false) }
                                if (showDialog.value) AutoDownloadFilterDialog(autoDLEQ.autoDownloadFilter!!, ADLIncExc.INCLUDE, onDismiss = { showDialog.value = false }) { filter -> appIOScope.launch { realm.write { for (f in feedsToSet) { findLatest(f)?.autoDLEQs[index]?.autoDownloadFilter = filter } } } }
                                Text(text = stringResource(R.string.episode_inclusive_filters_label), style = CustomTextStyles.titleCustom, color = buttonColor, modifier = Modifier.clickable { showDialog.value = true })
                            }
                            Text(text = stringResource(R.string.episode_filters_description), style = MaterialTheme.typography.bodyMedium, color = textColor)
                        }
                        //                    exclusive filter
                        Column(modifier = Modifier.padding(start = 20.dp)) {
                            Row(Modifier.fillMaxWidth()) {
                                val showDialog = remember { mutableStateOf(false) }
                                if (showDialog.value) AutoDownloadFilterDialog(autoDLEQ.autoDownloadFilter!!, ADLIncExc.EXCLUDE, onDismiss = { showDialog.value = false }) { filter -> appIOScope.launch { realm.write { for (f in feedsToSet) { findLatest(f)?.autoDLEQs[index]?.autoDownloadFilter = filter } } } }
                                Text(text = stringResource(R.string.episode_exclusive_filters_label), style = CustomTextStyles.titleCustom, color = buttonColor, modifier = Modifier.clickable { showDialog.value = true })
                            }
                            Text(text = stringResource(R.string.episode_filters_description), style = MaterialTheme.typography.bodyMedium, color = textColor)
                        }
                    } else {
                        Column(modifier = Modifier.padding(start = 20.dp, bottom = 5.dp)) {
                            Text("Sorted by: " + stringResource(episodesSortOrder.res), modifier = Modifier.padding(start = 10.dp))
                            Text("Filtered by: ", modifier = Modifier.padding(start = 10.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.padding(start = 20.dp)) {
                                episodeFilter.propertySet.forEach { FilterChip(onClick = { }, label = { Text(it) }, selected = false) }
                            }
                        }
                    }
                }

                if (feedToSet.autoDLEQs.isNotEmpty() || feedsToSet.size > 1) ConfigAutoDLEQ(0)

                HorizontalDivider(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp), thickness = DividerDefaults.Thickness, color = MaterialTheme.colorScheme.outlineVariant)
                //                    second algorithm
                var enabledSecond by remember { mutableStateOf(feedToSet.enabledSecondDLEQ) }
                Column(modifier = Modifier.padding(start = 20.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        Text(text = stringResource(R.string.pref_enable_second_algorithm), style = CustomTextStyles.titleCustom, color = textColor)
                        Spacer(modifier = Modifier.weight(1f))
                        Switch(checked = enabledSecond, modifier = Modifier.height(24.dp),
                            onCheckedChange = { checked->
                                appIOScope.launch {
                                    realm.write { for (f in feedsToSet) {
                                        findLatest(f)?.let { f->
                                            if (checked) {
                                                if (f.autoDLEQs.size < 2) f.autoDLEQs.add(AutoDLEQ())
                                                else f.autoDLEQs[1] = AutoDLEQ()
                                            } else if (f.autoDLEQs.size == 2) f.autoDLEQs.removeAt(1)
                                            f.enabledSecondDLEQ = checked
                                        }
                                    } }
                                    enabledSecond = checked
                                }
                            }
                        )
                    }
                    Text(text = stringResource(R.string.pref_enable_second_algorithm_sum), style = MaterialTheme.typography.bodyMedium, color = textColor)
                }

                if (enabledSecond && (feedToSet.autoDLEQs.size > 1 || feedsToSet.size > 1)) ConfigAutoDLEQ(1)
            }

            //                    auto delete
            if (extClient?.supportDownload != false || feedsToSet.size > 1) {
                Column {
                    Row(Modifier.fillMaxWidth()) {
                        val showDialog = remember { mutableStateOf(false) }
                        @Composable
                        fun AutoDeleteDialog(onDismiss: () -> Unit) {
                            CommonPopupCard(onDismiss = { onDismiss() }) {
                                val [selectedOption, onOptionSelected] = remember { mutableStateOf(autoDeletePolicy) }
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FeedAutoDeleteOptions.forEach { text ->
                                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Checkbox(checked = (text == selectedOption),
                                                onCheckedChange = {
                                                    Logd(TAG) { "row clicked: $text $selectedOption" }
                                                    if (text != selectedOption) {
                                                        onOptionSelected(text)
                                                        val action_ = when (text) {
                                                            AutoDeleteAction.GLOBAL.tag -> AutoDeleteAction.GLOBAL
                                                            AutoDeleteAction.ALWAYS.tag -> AutoDeleteAction.ALWAYS
                                                            AutoDeleteAction.NEVER.tag -> AutoDeleteAction.NEVER
                                                            else -> AutoDeleteAction.GLOBAL
                                                        }
                                                        appIOScope.launch { realm.write { for (f in feedsToSet) {
                                                            val client = clientByFeed(f)
                                                            if (client?.supportDownload != false) findLatest(f)?.autoDeleteAction = action_
                                                        } } }
                                                        onDismiss()
                                                    }
                                                }
                                            )
                                            Text(text = text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 16.dp))
                                        }
                                    }
                                }
                            }
                        }
                        if (showDialog.value) AutoDeleteDialog(onDismiss = { showDialog.value = false })
                        Icon(Icons.Filled.Delete, "", tint = textColor)
                        Spacer(modifier = Modifier.width(20.dp))
                        Text(text = stringResource(R.string.auto_delete_episode), style = CustomTextStyles.titleCustom, color = buttonColor, modifier = Modifier.clickable { showDialog.value = true })
                    }
                    Text(text = stringResource(R.string.auto_delete_sum) + ": " + stringResource(autoDeleteSummaryResId), style = MaterialTheme.typography.bodyMedium, color = textColor)
                }
            }

            HorizontalDivider(modifier = Modifier.fillMaxWidth(), thickness = DividerDefaults.Thickness, color = MaterialTheme.colorScheme.outlineVariant)
            //                    repeat intervals
            Row(Modifier.fillMaxWidth()) {
                val showDialog = remember { mutableStateOf(false) }
                @Composable
                fun RepeatIntervalsDialog(onDismiss: () -> Unit) {
                    CommonPopupCard(onDismiss = onDismiss) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            var intervals = remember { feedToSet.repeatIntervals.toMutableList() }
                            if (intervals.isEmpty()) intervals = DEFAULT_INTERVALS.toMutableList()
                            val units = INTERVAL_UNITS.map { stringResource(it) }
                            for (i in intervals.indices) {
                                NumberEditor(intervals[i], label = "in " + units[i], nz = false, instant = true, modifier = Modifier) { intervals[i] = it }
                            }
                            Button(onClick = {
                                appIOScope.launch { realm.write { for (f in feedsToSet) { findLatest(f)?.repeatIntervals = intervals.toRealmList() } } }
                                onDismiss()
                            }) { Text(stringResource(R.string.confirm_label)) }
                        }
                    }
                }
                if (showDialog.value) RepeatIntervalsDialog(onDismiss = { showDialog.value = false })
                Icon(ImageVector.vectorResource(id = R.drawable.outline_repeat_24), "", tint = textColor)
                Spacer(modifier = Modifier.width(20.dp))
                Text(text = stringResource(R.string.pref_feed_intervals), style = CustomTextStyles.titleCustom, color = buttonColor, modifier = Modifier.clickable { showDialog.value = true })
            }
            Text(text = stringResource(R.string.pref_feed_intervals_sum), style = MaterialTheme.typography.bodyMedium, color = textColor)

            //                    authentication
            if ((feedToSet.id > 0 && !feedToSet.isLocal) || feedsToSet.size > 1) {
                Column {
                    Row(Modifier.fillMaxWidth()) {
                        val showDialog = remember { mutableStateOf(false) }
                        @Composable
                        fun AuthenticationDialog(onDismiss: () -> Unit) {
                            CommonPopupCard(onDismiss = onDismiss) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    val oldName = feedToSet.username?:""
                                    val newName = rememberTextFieldState(initialText = oldName)
                                    TextField(state = newName, label = { Text("Username") }, modifier = Modifier.trackAsTextField())
                                    val oldPW = feedToSet.password?:""
                                    val newPW = rememberTextFieldState(initialText = oldPW)
                                    TextField(state = newPW, label = { Text("Password") }, modifier = Modifier.trackAsTextField())
                                    Button(onClick = {
                                        if (newName.text.isNotEmpty() && oldName != newName.text) {
                                            appIOScope.launch {
                                                realm.write { for (f in feedsToSet) { if (!f.isLocal) findLatest(f)?.let {
                                                    it.username = newName.text.toString()
                                                    it.password = newPW.text.toString()
                                                } } }
                                                Updater(feedsToSet).start()
                                            }
                                            onDismiss()
                                        }
                                    }) { Text(stringResource(R.string.confirm_label)) }
                                }
                            }
                        }
                        if (showDialog.value) AuthenticationDialog(onDismiss = { showDialog.value = false })
                        Icon(ImageVector.vectorResource(id = R.drawable.ic_key), "", tint = textColor)
                        Spacer(modifier = Modifier.width(20.dp))
                        Text(text = stringResource(R.string.authentication_label), style = CustomTextStyles.titleCustom, color = buttonColor, modifier = Modifier.clickable { showDialog.value = true })
                    }
                    Text(text = stringResource(R.string.authentication_descr), style = MaterialTheme.typography.bodyMedium, color = textColor)
                }
            }
            // edit feed url
            if (feedToSet.id > MAX_SYNTHETIC_ID) {
                Column {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(text = "Podcast URL", style = CustomTextStyles.titleCustom)
                        Spacer(Modifier.weight(1f))
                        @Composable
                        fun EditUrlSettingsDialog(onDismiss: () -> Unit) {
                            val url = rememberTextFieldState(initialText = feedToSet.downloadUrl ?: "")
                            AlertDialog(modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.tertiary, MaterialTheme.shapes.extraLarge), onDismissRequest = onDismiss, title = { Text(stringResource(R.string.edit_url_menu)) },
                                text = {
                                    Column {
                                        Text(stringResource(R.string.edit_url_confirmation_msg))
                                        TextField(state = url, modifier = Modifier.fillMaxWidth().trackAsTextField())
                                    }
                                },
                                confirmButton = {
                                    TextButton(onClick = {
                                        appIOScope.launch {
                                            feedToSet = upsert(feedToSet) { it.downloadUrl = url.text.toString() }
                                            Updater(listOf(feedToSet)).start()
                                        }
                                        onDismiss()
                                    }) { Text("OK") }
                                },
                                dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel_label)) } }
                            )
                        }

                        var showDialog by remember { mutableStateOf(false) }
                        if (showDialog) EditUrlSettingsDialog { showDialog = false }
                        IconButton(onClick = { showDialog = true }) { Icon(Icons.Default.Edit, contentDescription = "Edit url") }
                    }
                    Text(text = feedToSet.downloadUrl ?: "", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(start = 15.dp))
                }
            }
        }
    }
}
