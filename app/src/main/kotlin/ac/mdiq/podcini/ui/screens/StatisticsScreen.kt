package ac.mdiq.podcini.ui.screens

import ac.mdiq.podcini.PodciniApp.Companion.appIOScope
import ac.mdiq.podcini.R
import ac.mdiq.podcini.shared.nowInMillis
import ac.mdiq.podcini.storage.database.appAttribsFlow
import ac.mdiq.podcini.storage.database.feedsMap
import ac.mdiq.podcini.storage.database.realm
import ac.mdiq.podcini.storage.database.upsert
import ac.mdiq.podcini.storage.model.Episode
import ac.mdiq.podcini.storage.model.Feed
import ac.mdiq.podcini.storage.specs.EpisodeState
import ac.mdiq.podcini.storage.specs.EpisodeState.Companion.fromCode
import ac.mdiq.podcini.storage.specs.Rating
import ac.mdiq.podcini.storage.utils.durationStringShort
import ac.mdiq.podcini.ui.compose.CommonPopupCard
import ac.mdiq.podcini.ui.compose.ConfirmDialog
import ac.mdiq.podcini.ui.compose.DatesFilterDialog
import ac.mdiq.podcini.ui.compose.EpisodeLazyColumn
import ac.mdiq.podcini.ui.compose.borderColor
import ac.mdiq.podcini.ui.compose.buttonColor
import ac.mdiq.podcini.ui.compose.filterChipBorder
import ac.mdiq.podcini.ui.compose.textColor
import ac.mdiq.podcini.utils.Logd
import ac.mdiq.podcini.utils.LogeFor
import ac.mdiq.podcini.utils.Logs
import ac.mdiq.podcini.utils.NetworkUtils.imageLoader
import ac.mdiq.podcini.utils.format
import ac.mdiq.podcini.utils.formatMMDDYY
import ac.mdiq.podcini.utils.formatShortFileSize
import android.view.Gravity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DividerDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.reflect.KMutableProperty1
import kotlin.reflect.full.memberProperties
import kotlin.reflect.jvm.jvmErasure
import kotlin.time.Clock
import kotlin.time.Instant

class StatisticsVM: ViewModel() {
    internal var statisticsState by mutableIntStateOf(0)
    internal val selectedTabIndex = mutableIntStateOf(0)

    var date by mutableStateOf(Clock.System.now().toLocalDateTime(TimeZoneContext.System.currentTimeZone()).date)

    var statsResult by mutableStateOf(StatisticsResult())

    var chartData by mutableStateOf<LineChartData?>(null)
    var timeFilterFrom by mutableLongStateOf(appAttribsFlow!!.value.statisticsFrom)
    var timeFilterTo by mutableLongStateOf(appAttribsFlow!!.value.statisticsUntil.takeIf { it != 0L } ?: Long.MAX_VALUE)
}

@Composable
fun OverviewNumbers(stats: StatisticsItem, nd: Int = 1) {
    fun everageBy(num: Int): String {
        if (nd == 1) return num.toString()
        return (1f*num/nd).format(2)
    }
    Column {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.statistics_spent_total)+": ", color = textColor, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            Text("${durationStringShort(stats.timeSpent * 1000 / nd, true)} / ${durationStringShort(stats.durationTotal * 1000 / nd, true)}", color = textColor, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.statistics_started_total)+": ", color = textColor, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            Text("${everageBy(stats.numStarted)} / ${everageBy(stats.episodesTotal)}", color = textColor, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        }
        if (stats.numStarted > 0) Row(modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.started)+": ", color = textColor, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            Text("${everageBy(stats.numStarted)} (${durationStringShort(stats.timePlayed*1000/nd, true)} ${durationStringShort(stats.durationStarted * 1000 / nd, true)})", color = textColor, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        }
        if (stats.numPlayed > 0) Row(modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.played)+": ", color = textColor, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            Text("${everageBy(stats.numPlayed)} (${durationStringShort(stats.durationPlayed * 1000 / nd, true)})", color = textColor, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        }
        if (stats.numSkipped > 0) Row(modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.skipped)+": ", color = textColor, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            Text("${everageBy(stats.numSkipped)} (${durationStringShort(stats.durationSkipped * 1000 / nd, true)})", color = textColor, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        }
        if (stats.numPassed > 0) Row(modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.passed)+": ", color = textColor, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            Text("${everageBy(stats.numPassed)} (${durationStringShort(stats.durationPassed * 1000 / nd, true)})", color = textColor, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        }
        if (stats.numIgnored > 0) Row(modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.ignored)+": ", color = textColor, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            Text("${everageBy(stats.numIgnored)} (${durationStringShort(stats.durationIgnored * 1000 / nd, true)})", color = textColor, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        }
        if (stats.numToRepeat > 0) Row(modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.to_repeart)+": ", color = textColor, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            Text(everageBy(stats.numToRepeat), color = textColor, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        }
        if (stats.numRated > 0) Row(modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.rated)+": ", color = textColor, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            Text("${everageBy(stats.numRated)} [${everageBy(stats.numSuper)} ${everageBy(stats.numGood)} ${everageBy(stats.numOK)} ${everageBy(stats.numBad)} ${everageBy(stats.numTrash)}]", color = textColor, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        }
        if (stats.numCommented > 0) Row(modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.commented)+": ", color = textColor, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            Text(everageBy(stats.numCommented), color = textColor, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        }
        if (stats.numTodos > 0) Row(modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.todos)+": ", color = textColor, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            Text(everageBy(stats.numTodos), color = textColor, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        }
    }
}


@ExperimentalMaterial3Api
@Composable
fun StatisticsScreen() {
    val lifecycleOwner = LocalLifecycleOwner.current
    val context by rememberUpdatedState(LocalContext.current)
    val drawerController = LocalDrawerController.current

    val vm: StatisticsVM = viewModel()

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_CREATE -> {}
                Lifecycle.Event.ON_START -> {}
                Lifecycle.Event.ON_STOP -> {}
                Lifecycle.Event.ON_DESTROY -> {}
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            vm.chartData = null
            vm.statsResult = StatisticsResult()
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val showResetDialog = remember { mutableStateOf(false) }
    var showFilterDialog by remember { mutableStateOf(false) }

    @Composable
    fun MyTopAppBar() {
        var expanded by remember { mutableStateOf(false) }
        val buttonAltColor = lerp(MaterialTheme.colorScheme.tertiary, Color.Green, 0.5f)
        Box {
            TopAppBar(title = { Text("") }, navigationIcon = { Icon(imageVector = ImageVector.vectorResource(R.drawable.ic_chart_box), contentDescription = "Open Drawer", modifier = Modifier.padding(horizontal = 7.dp).clickable { drawerController?.open() }) },
                actions = {
                    if (vm.selectedTabIndex.intValue <= 2) {
                        IconButton(onClick = { showFilterDialog = true }) {
                            val filterColor = if (vm.timeFilterFrom > 0L || vm.timeFilterTo < Long.MAX_VALUE) buttonAltColor else textColor
                            Icon(imageVector = ImageVector.vectorResource(R.drawable.ic_filter), tint = filterColor, contentDescription = "filter")
                        }
                    }
                    IconButton(onClick = { expanded = true }) { Icon(Icons.Default.MoreVert, contentDescription = "Menu") }
                    DropdownMenu(expanded = expanded, border = BorderStroke(1.dp, borderColor), onDismissRequest = { expanded = false }) {
                        if (vm.selectedTabIndex.intValue == 0 || vm.selectedTabIndex.intValue == 1) DropdownMenuItem(text = { Text(stringResource(R.string.statistics_reset_data)) }, onClick = {
                            showResetDialog.value = true
                            expanded = false
                        })
                    }
                })
            HorizontalDivider(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(), thickness = DividerDefaults.Thickness, color = MaterialTheme.colorScheme.outlineVariant)
        }
    }

    @Composable
    fun Overview() {
        var numDays by remember { mutableIntStateOf(1) }
        var periodText by remember { mutableStateOf("") }
        var statsOfDay by remember { mutableStateOf(StatisticsResult()) }

        fun loadDailyStats() {
            Logd(TAG) { "loadDailyStats" }
            statsOfDay = resultBetween(vm.date.atStartOfDayIn(TimeZoneContext.System.currentTimeZone()).toEpochMilliseconds(), vm.date.plus(1, DateTimeUnit.DAY).atStartOfDayIn(TimeZoneContext.System.currentTimeZone()).toEpochMilliseconds())
        }

        LaunchedEffect(vm.statisticsState) {
            if (vm.chartData == null) {
                withContext(Dispatchers.IO) {
                    loadDailyStats()
                    try {
                        Logd(TAG) { "loadStatistics" }
                        vm.statsResult = resultBetween(vm.timeFilterFrom, vm.timeFilterTo)
                        val tz = TimeZoneContext.System.currentTimeZone()
                        val dateFrom = Instant.fromEpochMilliseconds(if (vm.timeFilterFrom != 0L) vm.timeFilterFrom else vm.statsResult.oldestDate).toLocalDateTime(tz).date
                        val dateTo = Instant.fromEpochMilliseconds(if (vm.timeFilterTo != Long.MAX_VALUE) vm.timeFilterTo else nowInMillis()).toLocalDateTime(tz).date
                        numDays = dateFrom.daysUntil(dateTo) + 1
                        periodText = "${dateFrom.formatMMDDYY()} to ${dateTo.formatMMDDYY()}"
                    } catch (error: Throwable) { Logs(TAG, error, "loadStatistics failed") }
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth(0.90f).verticalScroll(rememberScrollState())) {
            Row {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { vm.date = vm.date.minus(7, DateTimeUnit.DAY); loadDailyStats() }) { Text("-7", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.weight(0.2f))
                TextButton(onClick = { vm.date = vm.date.minus(1, DateTimeUnit.DAY); loadDailyStats() }) { Text("-", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.weight(0.2f))
                val dateText = remember(vm.date) { if (vm.date == Clock.System.now().toLocalDateTime(TimeZoneContext.System.currentTimeZone()).date) context.getString(R.string.statistics_today) else vm.date.formatMMDDYY() }
                TextButton(onClick = {
                    facetsMode = QuickAccess.Custom
                    facetsCustomTag = dateText
                    facetsCustomQuery = realm.query(Episode::class).query("id IN $0", statsOfDay.episodes.map { it.id })
                    navTo(Facets(modeName = QuickAccess.Custom.name))
                }) { Text(dateText, style = MaterialTheme.typography.headlineSmall) }
                Spacer(Modifier.weight(0.2f))
                TextButton(onClick = {
                    if (vm.date < Clock.System.now().toLocalDateTime(TimeZoneContext.System.currentTimeZone()).date) {
                        vm.date = vm.date.plus(1, DateTimeUnit.DAY)
                        loadDailyStats()
                    } }) {
                    val plusText = remember(vm.date) { if (vm.date >= Clock.System.now().toLocalDateTime(TimeZoneContext.System.currentTimeZone()).date) "" else "+" }
                    Text(plusText, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.weight(0.2f))
                TextButton(onClick = {
                    if (vm.date.plus(6, DateTimeUnit.DAY) < Clock.System.now().toLocalDateTime(TimeZoneContext.System.currentTimeZone()).date) {
                        vm.date = vm.date.plus(7, DateTimeUnit.DAY)
                        loadDailyStats()
                    } }) {
                    val plusText = remember(vm.date) { if (vm.date.plus(6, DateTimeUnit.DAY) >= Clock.System.now().toLocalDateTime(TimeZoneContext.System.currentTimeZone()).date) "" else "+7" }
                    Text(plusText, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.weight(1f))
            }
            OverviewNumbers(statsOfDay.statItem)
            TextButton(onClick = { showFilterDialog = true }, modifier = Modifier.padding(top = 20.dp)) { Text(periodText, style = MaterialTheme.typography.headlineSmall) }
            OverviewNumbers(vm.statsResult.statItem)
            Text(stringResource(R.string.daily_average), style = MaterialTheme.typography.headlineSmall, color = textColor, modifier = Modifier.padding(top = 20.dp))
            OverviewNumbers(vm.statsResult.statItem, numDays)
        }
    }

    var showMeasureByOptions by remember { mutableStateOf(false) }
    var measureBy by remember { mutableStateOf(MeasureBy.TimePlayed) }
    var showCombined by remember { mutableStateOf(false) }
    if (showMeasureByOptions) CommonPopupCard(onDismiss = { showMeasureByOptions = false }) {
        Column(modifier = Modifier.padding(5.dp)) {
            Text(stringResource(R.string.time))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(10.dp)) {
                for (by in MeasureBy.entries) {
                    if (by.code > 2) break
                    FilterChip(label = { Text(stringResource(by.res)) }, onClick = { vm.chartData = null; measureBy = by;showMeasureByOptions = false }, selected = measureBy == by, border = filterChipBorder(measureBy == by))
                }
            }
            Text(stringResource(R.string.duration))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(10.dp)) {
                for (by in MeasureBy.entries) {
                    if (by.code < 10) continue
                    if (by.code >= 20) break
                    if (by.code == 10 && !showCombined) continue
                    FilterChip(label = { Text(stringResource(by.res)) }, onClick = { vm.chartData = null; measureBy = by;showMeasureByOptions = false }, selected = measureBy == by, border = filterChipBorder(measureBy == by))
                }
            }
            Text(stringResource(R.string.count))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(10.dp)) {
                for (by in MeasureBy.entries) {
                    if (by.code < 20) continue
                    if (by.code >= 30) break
                    if (by.code == 20 && !showCombined) continue
                    FilterChip(label = { Text(stringResource(by.res)) }, onClick = { vm.chartData = null; measureBy = by;showMeasureByOptions = false }, selected = measureBy == by, border = filterChipBorder(measureBy == by))
                }
            }
            Text(stringResource(R.string.edit))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(10.dp)) {
                for (by in MeasureBy.entries) {
                    if (by.code < 30) continue
                    if (by.code == 30 && !showCombined) continue
                    FilterChip(label = { Text(stringResource(by.res)) }, onClick = { vm.chartData = null; measureBy = by;showMeasureByOptions = false }, selected = measureBy == by, border = filterChipBorder(measureBy == by))
                }
            }
        }
    }

    @Composable
    fun HorizontalLineChart(lineChartData: LineChartData, modifier: Modifier = Modifier) {
        val data = lineChartData.values
        val total = data.sum()
        Row(modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp).height(20.dp)) {
            if (total > 0f) {
                data.forEachIndexed { index, value ->
                    val fraction = value / total
                    if (fraction > 0f) Box(modifier = Modifier.weight(fraction).fillMaxHeight().background(lineChartData.colorOfItem(index)))
                }
            }
        }
    }

    @Composable
    fun FeedsList(statisticsData: StatisticsResult, lineChartData: LineChartData, infoCB: @Composable (FeedStatistics)->Unit) {
        val lazyListState = rememberLazyListState()
        var showFeedStats by remember { mutableStateOf(false) }
        var feedId by remember { mutableLongStateOf(0L) }
        var feedTitle by remember { mutableStateOf("") }
        if (showFeedStats) FeedStatisticsDialog(feedTitle, feedId, vm.timeFilterFrom, vm.timeFilterTo, showOpenFeed = true) { showFeedStats = false }
        LazyColumn(state = lazyListState, modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(statisticsData.feedStats, key = { _, item -> item.feed.id }) { index, feedStats ->
                Row(Modifier.background(MaterialTheme.colorScheme.surface).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(model = ImageRequest.Builder(context).data(feedStats.feed.images.firstOrNull()?.href).memoryCachePolicy(CachePolicy.ENABLED).build(), imageLoader = imageLoader, contentDescription = "imgvCover", placeholder = painterResource(R.drawable.ic_launcher_foreground), error = painterResource(R.drawable.ic_launcher_foreground), contentScale = ContentScale.FillBounds,
                        modifier = Modifier.padding(end = 5.dp).width(40.dp).height(90.dp).clickable { navTo(FeedDetails(feedId=feedStats.feed.id, modeName=FeedScreenMode.Info.name)) })
                    Column(modifier = Modifier.clickable {
                        feedId = feedStats.feed.id
                        feedTitle = feedStats.feed.title ?: "No title"
                        showFeedStats = true
                    }) {
                        val chipColor = lineChartData.colorOfItem(index)
                        Text("⬤" + (feedStats.feed.title?:"No title"), maxLines = 1, color = chipColor, style = MaterialTheme.typography.bodyMedium)
                        infoCB(feedStats)
                    }
                }
            }
        }
    }

    @Composable
    fun Feeds() {
        LaunchedEffect(vm.statisticsState, measureBy) {
            if (measureBy.code % 10 == 0) measureBy = MeasureBy.TimePlayed
            showCombined = false
            if (vm.statisticsState >= 0) {
                withContext(Dispatchers.IO) {
                    try {
                        Logd(TAG) { "loadStatistics" }
                        vm.statsResult = resultBetween(vm.timeFilterFrom, vm.timeFilterTo)
                        val chartValues = MutableList(vm.statsResult.feedStats.size) { 0f }
                        vm.statsResult.feedStats.sortWith { stat1, stat2 -> (stat2.item.measureBy(measureBy) - stat1.item.measureBy(measureBy)).toInt() }
                        for (i in vm.statsResult.feedStats.indices) chartValues[i] = vm.statsResult.feedStats[i].item.measureBy(measureBy).toFloat()
                        vm.chartData = LineChartData(chartValues)
                    } catch (error: Throwable) { Logs(TAG, error, "loadStatistics failed") }
                }
            }
        }
        if (vm.chartData != null) Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Spacer(Modifier.height(10.dp))
            HorizontalLineChart(vm.chartData!!)
            Spacer(Modifier.height(10.dp))
            Row {
                Text(stringResource(R.string.measured_by), color = textColor)
                Text(stringResource(measureBy.res), color = buttonColor, modifier = Modifier.clickable { showMeasureByOptions = !showMeasureByOptions })
            }
            FeedsList(vm.statsResult, vm.chartData!!) { stat -> OverviewNumbers(stats = stat.item) }
        }
    }

    @Composable
    fun MonthlyStats() {
        var monthStats by remember { mutableStateOf<List<MonthlyStatistics>>(listOf()) }
        var monthlyMax by remember { mutableFloatStateOf(1f) }

        LaunchedEffect(vm.statisticsState, monthStats.size, measureBy) {
            showCombined = true
            if (vm.statisticsState >= 0) withContext(Dispatchers.IO) {
                val medias = realm.query(Episode::class).query(getStatsQueryText(vm.timeFilterFrom, vm.timeFilterTo)).find()
                val groupdMedias = medias.groupBy {
                    val millis = if (it.lastPlayedTime > 0L) it.lastPlayedTime else it.playStateSetTime
                    val dateTime = Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZoneContext.System.currentTimeZone())
                    "${dateTime.year}-${dateTime.month.number}"
                }
                val orderedGroupedItems = groupdMedias.toList().sortedBy {
                    val [key, _] = it
                    val year = key.substringBefore("-").toInt()
                    val month = key.substringAfter("-").toInt()
                    year * 12 + month
                }.toMap()
                val months: MutableList<MonthlyStatistics> = mutableListOf()
                for (key in orderedGroupedItems.keys) {
                    val episodes = orderedGroupedItems[key] ?: continue
                    val mItem = MonthlyStatistics()
                    mItem.year = key.substringBefore("-").toInt()
                    mItem.month = key.substringAfter("-").toInt()
                    mItem.stats = resultOf(episodes)
                    months.add(mItem)
                }
                monthlyMax = if (measureBy.code % 10 != 0) months.maxOf { it.stats.statItem.measureBy(measureBy) }.toFloat() else months.maxOf {
                    val item = it.stats.statItem
                    item.combined(measureBy).sumOf { s -> item.measureBy(s) }
                }.toFloat()
                Logd(TAG) { "loadMongthStats monthlyMaxDataValue: $monthlyMax"}
                monthStats = months
            }
        }

        fun onMonthClicked(index: Int) {
            val year = monthStats[index].year
            val month = monthStats[index].month
            val start = LocalDate(year, month, 1).atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()
            val nextMonth = if (month == 12) LocalDate(year + 1, 1, 1) else LocalDate(year, month + 1, 1)
            val end = nextMonth.atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds() - 1000
            val episodes = resultBetween(start, end).episodes
            if (episodes.isNotEmpty()) {
                facetsMode = QuickAccess.Custom
                facetsCustomTag = "$year.$month"
                facetsCustomQuery = realm.query(Episode::class).query("id IN $0", episodes.map { it.id })
                navTo(Facets(modeName = QuickAccess.Custom.name))
            }
        }

        Column {
            val barWidth = 25.dp
            val spaceBetweenBars = 5.dp
            val chartHeight = 150.dp
            val barColor = Color(CHART_COLORS[0])
            var segRes by remember { mutableStateOf(listOf<Int>()) }
            BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp).border(1.dp, borderColor)) {
                val minContentWidth = maxWidth
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()).widthIn(min = minContentWidth).padding(horizontal = spaceBetweenBars), horizontalArrangement = Arrangement.spacedBy(spaceBetweenBars), verticalAlignment = Alignment.Bottom) {
                    monthStats.forEachIndexed { index, ms ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(modifier = Modifier.width(barWidth).height(chartHeight), contentAlignment = Alignment.BottomCenter) {
                                if (measureBy.code % 10 != 0) {
                                    segRes = listOf()
                                    val ratio = if (monthlyMax > 0f) (ms.stats.statItem.measureBy(measureBy) / monthlyMax).coerceIn(0f, 1f) else 0f
                                    Box(modifier = Modifier.fillMaxWidth().fillMaxHeight(ratio).background(barColor).clickable { onMonthClicked(index) })
                                } else {
                                    val item = ms.stats.statItem
                                    val segments = item.combined(measureBy)
                                    segRes = segments.map { it.res }
                                    Column(modifier = Modifier.width(barWidth).height(chartHeight).clickable { onMonthClicked(index) }, verticalArrangement = Arrangement.Bottom) {
                                        segments.forEachIndexed { index, seg ->
                                            val segRatio = if (monthlyMax > 0f) (item.measureBy(seg) / monthlyMax).coerceIn(0f, 1f) else 0f
                                            Box(modifier = Modifier.fillMaxWidth().height(chartHeight * segRatio).background(Color(CHART_COLORS[index % CHART_COLORS.size])))
                                        }
                                    }
                                }
                            }
                            HorizontalDivider(modifier = Modifier.width(barWidth), color = barColor.copy(alpha = 0.4f))
                            Box(modifier = Modifier.width(barWidth).height(20.dp), contentAlignment = Alignment.Center) {
                                Text(text = ms.month.toString(), color = textColor, style = MaterialTheme.typography.bodyMedium, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
            if (segRes.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(10.dp)) {
                    for (i in segRes.indices) Text(stringResource(segRes[i]), color = Color(CHART_COLORS[i % CHART_COLORS.size]))
                }
            }
            Spacer(Modifier.height(10.dp))
            Row {
                Text(stringResource(R.string.measured_by), color = textColor)
                Text(stringResource(measureBy.res), color = buttonColor, modifier = Modifier.clickable { showMeasureByOptions = !showMeasureByOptions })
            }
            val lazyListState = rememberLazyListState()
            LazyColumn(state = lazyListState, modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 30.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(monthStats) { index, item ->
                    Row(Modifier.background(MaterialTheme.colorScheme.surface).clickable { onMonthClicked(index) }) {
                        Column {
                            Text("${item.year}-${item.month}", color = textColor, style = MaterialTheme.typography.headlineSmall)
                            OverviewNumbers(item.stats.statItem)
                        }
                    }
                }
            }
        }
    }

    @Composable
    fun DownloadStats() {
        var downloadstatsData by remember { mutableStateOf<StatisticsResult?>(null) }
        var downloadChartData by remember { mutableStateOf<LineChartData?>(null) }

        fun loadDownloadStatistics() {
            downloadstatsData = resultBetween(0, Long.MAX_VALUE, forDL = true)
            downloadstatsData!!.feedStats.sortWith { stat1, stat2 -> (stat2.item.totalDownloadSize - stat1.item.totalDownloadSize).toInt() }
            val dataValues = MutableList(downloadstatsData!!.feedStats.size) { 0f }
            for (i in downloadstatsData!!.feedStats.indices) dataValues[i] = downloadstatsData!!.feedStats[i].item.totalDownloadSize.toFloat()
            downloadChartData = LineChartData(dataValues)
        }

        LaunchedEffect(Unit) {
            if (downloadstatsData == null) loadDownloadStatistics()
        }

        if (downloadstatsData != null && downloadChartData != null) Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.total_size_downloaded_podcasts), color = textColor, modifier = Modifier.padding(top = 20.dp, bottom = 10.dp))
            Text(formatShortFileSize(downloadChartData!!.sum.toLong()), color = textColor)
            Spacer(Modifier.height(5.dp))
            HorizontalLineChart(downloadChartData!!)
            Spacer(Modifier.height(5.dp))
            FeedsList(downloadstatsData!!, downloadChartData!!) { stat ->
                val info = ("${formatShortFileSize(stat.item.totalDownloadSize)} • " + "${stat.item.episodesDownloadCount}"+context.getString(R.string.episodes_suffix))
                Text(info, color = textColor, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 2.dp))
            }
        }
    }

    fun setTimeFilter(timeFilterFrom_: Long, timeFilterTo_: Long) {
        vm.timeFilterFrom = timeFilterFrom_
        vm.timeFilterTo = timeFilterTo_
        appIOScope.launch {
            upsert(appAttribsFlow!!.value) {
                it.statisticsFrom = timeFilterFrom_
                it.statisticsUntil = timeFilterTo_
            }
        }
    }

    ConfirmDialog(titleRes = R.string.statistics_reset_data, message = stringResource(R.string.statistics_reset_data_msg), showDialog = showResetDialog) {
        setTimeFilter(0L, Long.MAX_VALUE)
        appIOScope.launch {
            try {
                while (realm.query(Episode::class).query("playedDuration != 0 || timeSpent != 0").count().find() > 0) {
                    realm.write {
                        val mediaAll = query(Episode::class).query("playedDuration != 0 || timeSpent != 0").find()
                        if (mediaAll.isNotEmpty()) {
                            Logd(TAG) { "mediaAll: ${mediaAll.size}" }
                            for (m in mediaAll) {
                                Logd(TAG) { "m: ${m.title}" }
                                m.playedDuration = 0
                                m.timeSpent = 0
                                m.timeSpentOnStart = 0
                                m.startTime = 0
                            }
                        }
                    }
                }
                vm.chartData = null
                vm.statisticsState++
            } catch (error: Throwable) { Logs(TAG, error) }
        }
    }
    if (showFilterDialog) DatesFilterDialog(from = vm.timeFilterFrom, to = vm.timeFilterTo, oldestDate = vm.statsResult.oldestDate, onDismiss = { showFilterDialog = false} ) { from, to ->
        Logd(TAG) { "confirm DatesFilterDialog ${vm.timeFilterFrom} $from ${vm.timeFilterTo} $to" }
        setTimeFilter(from, to)
        vm.chartData = null
        vm.statisticsState++
    }
    val tabTitles = listOf(R.string.overview, R.string.feeds, R.string.months_statistics_label, R.string.downloads_label)
    Scaffold(topBar = { MyTopAppBar() }) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding).fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                tabTitles.forEachIndexed { index, titleRes ->
                    Tab(modifier = Modifier.wrapContentWidth().padding(horizontal = 2.dp, vertical = 4.dp).background(shape = RoundedCornerShape(8.dp),
                        color = if (vm.selectedTabIndex.intValue == index) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else { Color.Transparent }),
                        selected = vm.selectedTabIndex.intValue == index,
                        onClick = { vm.selectedTabIndex.intValue = index },
                        text = { Text(text = stringResource(titleRes), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                            color = if (vm.selectedTabIndex.intValue == index) MaterialTheme.colorScheme.primary else { MaterialTheme.colorScheme.onSurface }) }
                    )
                }
            }
            when (vm.selectedTabIndex.intValue) {
                0 -> Overview()
                1 -> Feeds()
                2 -> MonthlyStats()
                3 -> DownloadStats()
            }
        }
    }
}

class LineChartData(val values: MutableList<Float>) {
    val sum: Float

    init {
        var valueSum = 0f
        for (datum in values) valueSum += datum
        this.sum = valueSum
    }
    fun colorOfItem(index: Int): Color {
        val pc = if (sum == 0f) 0f else values[index] / sum
        if (pc <= 0.002) return Color.Gray
        return Color(CHART_COLORS[index % CHART_COLORS.size])
    }
}

private val CHART_COLORS = listOf(
    -0x1F5000, -0xDF7718, -0xC74FB8, -0x6FDF58, -0x6F4701,
    -0xC7DF01, -0x006000, -0xD74F60, -0x77BFD0, -0x175788,
    -0xEF2F68, -0xFF3728, -0x009800, -0xFF97F8, -0x77A000,
    -0x00DF01, -0x579F48, -0x1FE000, -0x379788, -0x5FB800,
    -0x17E7B8, -0x7F8000, -0x673F88, -0x9F77B8, -0x3FFF78,
    -0x007768, -0x879F01, -0x3F8000, -0x67AF90, -0x7757E8,
    -0xFF9F28, -0xA73000, -0xFF4710, -0x7F7730, -0x3F97E0,
    -0x3F6F01, -0xE75F90, -0x4757A0, -0x07FF70, -0x478FA8,
    -0x47FFE8, -0x0097A8, -0xA7A000, -0x9F9F68, -0xFF7FA0,
    -0x1F7F40, -0x4FFFC0, -0x47FF01, -0x87B780, -0xFF7000
)

enum class MeasureBy(val code: Int, val res: Int) {
    TimePlayed(1, R.string.played_time),
    Spend(2, R.string.spent),

    AllDurations(10, R.string.combined),
    Total(11, R.string.total),
    Started(12, R.string.started),
    Played(13, R.string.played),
    Skipped(14, R.string.skipped),
    Passed(15, R.string.passed),
    Ignored(16, R.string.ignored),

    AllCounts(20, R.string.combined),
    Episodes(21, R.string.episodes_label),
    NumStarted(22, R.string.started),
    NumPlayed(23, R.string.played),
    NumSkipped(24, R.string.skipped),
    NumPassed(25, R.string.passed),
    NumIgnored(26, R.string.ignored),

    AllEdits(30, R.string.combined),
    Comment(31, R.string.comments),
    Rated(32, R.string.rated),
    Repeat(33, R.string.to_repeart),
    Todos(34, R.string.todos)
}

class StatisticsItem {
    var timePlayed: Long = 0L  // in seconds, Respects speed, listening twice, ...
    var timeSpent: Long = 0L  // in seconds, actual time spent playing

    var durationTotal: Long = 0L   // total time, in seconds
    var durationStarted: Long = 0L  // in seconds, total duration of episodes started playing
    var durationPlayed: Long = 0L
    var durationSkipped: Long = 0L
    var durationPassed: Long = 0L
    var durationIgnored: Long = 0L

    var episodesTotal: Int = 0    // Number of episodes.
    var numStarted: Int = 0  // Episodes that are actually played.
    var numPlayed: Int = 0
    var numSkipped: Int = 0
    var numPassed: Int = 0
    var numIgnored: Int = 0

    var numToRepeat: Int = 0

    var numCommented: Int = 0

    var numRated: Int = 0

    var numSuper: Int = 0
    var numGood: Int = 0
    var numOK: Int = 0
    var numBad: Int = 0
    var numTrash: Int = 0

    var numTodos: Int = 0

    var totalDownloadSize: Long = 0L  // Simply sums up the size of download podcasts.
    var episodesDownloadCount: Long = 0L   // Stores the number of episodes downloaded.
}

fun StatisticsItem.measureBy(by: MeasureBy): Long {
    return when (by) {
        MeasureBy.TimePlayed -> timePlayed
        MeasureBy.Spend -> timeSpent

        MeasureBy.AllDurations -> -10L
        MeasureBy.Total -> durationTotal
        MeasureBy.Started -> durationStarted
        MeasureBy.Played -> durationPlayed
        MeasureBy.Skipped -> durationSkipped
        MeasureBy.Passed -> durationPassed
        MeasureBy.Ignored -> durationIgnored

        MeasureBy.AllCounts -> -20L
        MeasureBy.Episodes -> episodesTotal.toLong()
        MeasureBy.NumStarted -> numStarted.toLong()
        MeasureBy.NumPlayed -> numPlayed.toLong()
        MeasureBy.NumSkipped -> numSkipped.toLong()
        MeasureBy.NumPassed -> numPassed.toLong()
        MeasureBy.NumIgnored -> numIgnored.toLong()

        MeasureBy.AllEdits -> -30L
        MeasureBy.Comment -> numCommented.toLong()
        MeasureBy.Rated -> numRated.toLong()
        MeasureBy.Repeat -> numToRepeat.toLong()
        MeasureBy.Todos -> numTodos.toLong()
    }
}


fun StatisticsItem.combined(by: MeasureBy): List<MeasureBy> {
    return when (by) {
        MeasureBy.AllDurations -> listOf(MeasureBy.Started, MeasureBy.Played, MeasureBy.Skipped, MeasureBy.Passed, MeasureBy.Ignored)
        MeasureBy.AllCounts -> listOf(MeasureBy.NumStarted, MeasureBy.NumPlayed, MeasureBy.NumSkipped, MeasureBy.NumPassed, MeasureBy.NumIgnored)
        MeasureBy.AllEdits -> listOf(MeasureBy.Comment, MeasureBy.Rated, MeasureBy.Repeat, MeasureBy.Todos)
        else -> listOf()
    }
}

class FeedStatistics {
    var feed: Feed = Feed()
    val item: StatisticsItem = StatisticsItem()
}

class MonthlyStatistics {
    var year: Int = 0
    var month: Int = 0
    var stats: StatisticsResult = StatisticsResult()
}

class StatisticsResult {
    var feedStats: MutableList<FeedStatistics> = mutableListOf()
    var statItem: StatisticsItem = StatisticsItem()
    var episodes: List<Episode> = listOf()
    var oldestDate: Long = 0L
}

private const val TAG = "StatisticsScreen"

private fun getStatsQueryText(timeFrom: Long, timeTo: Long): String {
    var qs = "(lastPlayedTime > $timeFrom AND lastPlayedTime < $timeTo)"
    val onStateTime = "playStateSetTime > $timeFrom AND playStateSetTime < $timeTo"
    qs += " OR ($onStateTime AND playState == ${EpisodeState.PLAYED.code})"
    qs += " OR ($onStateTime AND playState == ${EpisodeState.SKIPPED.code})"
    qs += " OR ($onStateTime AND playState == ${EpisodeState.PASSED.code})"
    qs += " OR ($onStateTime AND playState == ${EpisodeState.IGNORED.code})"
    qs += " OR (ratingTime > $timeFrom AND ratingTime < $timeTo)"
    qs += " OR (commentTime > $timeFrom AND commentTime < $timeTo)"
    qs += " OR (ANY todos.id BETWEEN {$timeFrom, $timeTo})"
    return qs
}

private fun resultOf(episodes: List<Episode>, feedId: Long = 0L, forDL: Boolean = false): StatisticsResult {
    val result = StatisticsResult()
    result.episodes = episodes

    val groupdMedias = episodes.groupBy { it.feedId ?: 0L }
    result.oldestDate = Long.MAX_VALUE
    for ([fid, episodes] in groupdMedias) {
        val feed = feedsMap[fid] ?: continue
        Logd(TAG) { "resultOf feed: ${feed.title}" }
        val fStat = FeedStatistics()
        fStat.feed = feed
        fStat.item.episodesTotal = episodes.size
        for (e in episodes) {
            if (feedId != 0L || !forDL) {
                if (e.lastPlayedTime > 0L && e.lastPlayedTime < result.oldestDate) result.oldestDate = e.lastPlayedTime
                if (e.playStateSetTime > 0L && e.playStateSetTime < result.oldestDate) result.oldestDate = e.playStateSetTime
                if (e.duration > 0) fStat.item.durationTotal += e.duration
                else LogeFor(TAG, e.id, "episode duration abnormal: ${e.duration} state: ${fromCode(e.playState).name} ${e.title}")
                Logd(TAG) { "resultOf e.playState: ${e.playState} e.timeSpent: ${e.timeSpent} ${e.playedDuration} ${e.title}" }
                //                    if (tSpent > 3 * max(e.playedDuration, 60000)) {
                //                        Logt(TAG, "timeSpent: ${e.timeSpent} > playedDuration: ${e.playedDuration} ${e.title}")
                ////                        tSpent = e.playedDuration.toLong()
                //                    }
                when (e.playState) {
                    EpisodeState.PLAYED.code -> {
                        fStat.item.numPlayed++
                        fStat.item.durationPlayed += e.duration
                    }
                    EpisodeState.SKIPPED.code -> {
                        fStat.item.numSkipped++
                        fStat.item.durationSkipped += e.duration
                    }
                    EpisodeState.PASSED.code -> {
                        fStat.item.numPassed++
                        fStat.item.durationPassed += e.duration
                    }
                    EpisodeState.IGNORED.code -> {
                        fStat.item.numIgnored++
                        fStat.item.durationIgnored += e.duration
                    }
                    EpisodeState.AGAIN.code, EpisodeState.FOREVER.code -> fStat.item.numToRepeat++
                }
                if (e.comment.isNotBlank()) fStat.item.numCommented++
                if (e.todos.isNotEmpty()) fStat.item.numTodos++
                if (e.rating != Rating.UNRATED.code) {
                    fStat.item.numRated++
                    when (e.rating) {
                        Rating.SUPER.code -> fStat.item.numSuper++
                        Rating.GOOD.code -> fStat.item.numGood++
                        Rating.OK.code -> fStat.item.numOK++
                        Rating.BAD.code -> fStat.item.numBad++
                        Rating.TRASH.code -> fStat.item.numTrash++
                    }
                }
                if (e.playedDuration > 0) {
                    fStat.item.numStarted++
                    fStat.item.timePlayed += e.playedDuration
                    fStat.item.durationStarted += e.duration
                    val tSpent = e.timeSpent
//                    if (tSpent > 3 * max(e.playedDuration, 60000)) {
//                        Logt(TAG, "timeSpent: ${e.timeSpent} > playedDuration: ${e.playedDuration} ${e.title}")
////                        tSpent = e.playedDuration.toLong()
//                    }
                    fStat.item.timeSpent += tSpent
                }
            }
            if (feedId != 0L || forDL) {
                if (e.downloaded) {
                    fStat.item.episodesDownloadCount += 1
                    if (e.size > 0) fStat.item.totalDownloadSize += e.size
                    else if (e.size < 0) LogeFor(TAG, e.id, "Episode media file has negative size: ${e.size}")
                }
            }
        }
        fStat.item.timePlayed /= 1000
        fStat.item.timeSpent /= 1000
        fStat.item.durationTotal /= 1000
        fStat.item.durationStarted /= 1000
        fStat.item.durationPlayed /= 1000
        fStat.item.durationSkipped /= 1000
        fStat.item.durationPassed /= 1000
        fStat.item.durationIgnored /= 1000
        result.feedStats.add(fStat)
    }
    if (result.feedStats.isNotEmpty()) {
        val item = StatisticsItem()
        result.statItem = result.feedStats.fold(item) { acc, stats ->
            val properties = StatisticsItem::class.memberProperties
            properties.forEach { prop ->
                val setter = prop as? KMutableProperty1<StatisticsItem, *> ?: throw IllegalStateException("Property ${prop.name} is not mutable")
                val propertyType = prop.returnType.jvmErasure
                when (propertyType) {
                    Int::class -> {
                        @Suppress("UNCHECKED_CAST")
                        val typedSetter = setter as KMutableProperty1<StatisticsItem, Int>
                        val accValue = typedSetter.get(acc)
                        val statsValue = typedSetter.get(stats.item)
                        typedSetter.set(item, accValue + statsValue)
                    }
                    Long::class -> {
                        @Suppress("UNCHECKED_CAST")
                        val typedSetter = setter as KMutableProperty1<StatisticsItem, Long>
                        val accValue = typedSetter.get(acc)
                        val statsValue = typedSetter.get(stats.item)
                        typedSetter.set(item, accValue + statsValue)
                    }
                    else -> throw IllegalStateException("Unsupported property type: ${prop.name}")
                }
            }
            item
        }
    }
    return result
}

private fun resultBetween(timeFrom: Long, timeTo: Long, feedId: Long = 0L, forDL: Boolean = false): StatisticsResult {
    val qs0 = getStatsQueryText(timeFrom, timeTo)
    val queryString = when {
        forDL -> "fileUrl != nil"
        feedId != 0L -> "feedId == $feedId AND ($qs0)"
        else -> "($qs0)"
    }
    val episodes = realm.query(Episode::class).query(queryString).find()
    Logd(TAG) { "resultFrom queryString: [${episodes.size}] $queryString" }
    return resultOf(episodes, feedId, forDL)
}

@Composable
fun FeedStatisticsDialog(title: String, feedId: Long, timeFrom: Long, timeTo: Long, showOpenFeed: Boolean = false, onDismiss: () -> Unit) {
    var fStat by remember { mutableStateOf(FeedStatistics()) }
    var episodes by remember { mutableStateOf<List<Episode>>(listOf())  }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) {
        try {
            val data = resultBetween(timeFrom, timeTo, feedId)
            if (data.feedStats.isNotEmpty()) fStat = data.feedStats[0]
            episodes = data.episodes
        } catch (error: Throwable) { Logs(TAG, error, "loadStatistics failed") }
    } }
    Popup(alignment = Alignment.Center, onDismissRequest = { onDismiss() }, properties = PopupProperties(focusable = false, dismissOnClickOutside = false)) {
        val dialogWindowProvider = LocalView.current.parent as? DialogWindowProvider
        dialogWindowProvider?.window?.setGravity(Gravity.TOP)
        Surface(shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, borderColor), modifier = Modifier.fillMaxWidth(0.95f).fillMaxHeight(0.85f)) {
            Column(modifier = Modifier.fillMaxWidth(0.90f)) {
                Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) { Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                OverviewNumbers(fStat.item)
                HorizontalDivider(thickness = 1.dp)
                Row {
                    Text(stringResource(R.string.downloaded_label)+": ", color = textColor, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                    Text("${fStat.item.episodesDownloadCount} ${formatShortFileSize(fStat.item.totalDownloadSize)}", color = textColor, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(5.dp))
                HorizontalDivider(thickness = 5.dp)
                Box(modifier = Modifier.weight(1f)) { EpisodeLazyColumn(episodes, showCoverImage = false, showActionButtons = false) }
                HorizontalDivider()
                Row {
                    TextButton(onClick = { onDismiss() }) { Text(text = stringResource(R.string.cancel_label)) }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = {
                        facetsMode = QuickAccess.Custom
                        facetsCustomTag = title
                        facetsCustomQuery = realm.query(Episode::class).query("id IN $0", episodes.map { it.id })
                        navTo(Facets(modeName = QuickAccess.Custom.name))
                        onDismiss()
                    }) { Text(text = stringResource(R.string.episodes_label)) }
                    if (showOpenFeed) {
                        Spacer(Modifier.weight(0.5f))
                        TextButton(onClick = { navTo(FeedDetails(feedId = feedId)); onDismiss() }) { Text(text = stringResource(R.string.open_feed)) }
                    }
                }
            }
        }
    }
}


