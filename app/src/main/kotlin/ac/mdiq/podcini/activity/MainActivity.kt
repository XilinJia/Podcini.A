package ac.mdiq.podcini.activity

import ac.mdiq.podcini.BuildConfig
import ac.mdiq.podcini.PodciniApp.Companion.appIOScope
import ac.mdiq.podcini.R
import ac.mdiq.podcini.config.AppConfig.initialize
import ac.mdiq.podcini.config.AppConfig.isInitialized
import ac.mdiq.podcini.config.AppConfig.startLiveMonitor
import ac.mdiq.podcini.playback.TTSEngine.closeTTS
import ac.mdiq.podcini.playback.cast.BaseActivity
import ac.mdiq.podcini.shared.nowInMillis
import ac.mdiq.podcini.sourcing.AppGatewayRegistry
import ac.mdiq.podcini.sourcing.feed.FeedUpdateManager
import ac.mdiq.podcini.sourcing.feed.FeedUpdateManager.runOrAsk
import ac.mdiq.podcini.sourcing.feed.FeedUpdateManager.scheduleUpdateTaskOnce
import ac.mdiq.podcini.storage.database.appAttribsFlow
import ac.mdiq.podcini.storage.database.appPrefsFlow
import ac.mdiq.podcini.storage.database.migrationProg
import ac.mdiq.podcini.storage.database.migrationStep
import ac.mdiq.podcini.storage.database.realm
import ac.mdiq.podcini.storage.database.upsert
import ac.mdiq.podcini.storage.model.Episode
import ac.mdiq.podcini.storage.specs.EpisodeState
import ac.mdiq.podcini.storage.utils.autoBackup
import ac.mdiq.podcini.sync.SyncService
import ac.mdiq.podcini.sync.queue.SynchronizationQueueSink
import ac.mdiq.podcini.ui.compose.PodciniTheme
import ac.mdiq.podcini.ui.compose.confirm
import ac.mdiq.podcini.ui.compose.episodeForInfo
import ac.mdiq.podcini.ui.screens.Facets
import ac.mdiq.podcini.ui.screens.FeedDetails
import ac.mdiq.podcini.ui.screens.OnlineSearch
import ac.mdiq.podcini.ui.screens.Library
import ac.mdiq.podcini.ui.screens.MainScreen
import ac.mdiq.podcini.ui.screens.OnlineFeed
import ac.mdiq.podcini.ui.screens.Queues
import ac.mdiq.podcini.ui.screens.QuickAccess
import ac.mdiq.podcini.ui.screens.Search
import ac.mdiq.podcini.ui.screens.SheetPos
import ac.mdiq.podcini.ui.screens.Statistics
import ac.mdiq.podcini.ui.screens.navTo
import ac.mdiq.podcini.ui.screens.setFeedsSearcherAndText
import ac.mdiq.podcini.ui.screens.setSearchTerms
import ac.mdiq.podcini.ui.screens.sheetState
import ac.mdiq.podcini.utils.CrashReportWriter.Companion.crashLogFile
import ac.mdiq.podcini.utils.EventFlow
import ac.mdiq.podcini.utils.FlowEvent
import ac.mdiq.podcini.utils.Logd
import ac.mdiq.podcini.utils.Logt
import ac.mdiq.podcini.utils.logProcess
import ac.mdiq.podcini.utils.timeIt
import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.StrictMode
import android.provider.Settings
import android.view.View
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : BaseActivity() {
    private var intentState by mutableStateOf<Intent?>(null)

    private var hasFeedUpdateObserverStarted = false

//    private var hasInitialized = mutableStateOf(false)

    sealed interface RequirementStep {
        val id: String
        val condition: () -> Boolean
        data class RuntimePermission(
            val permission: String,
            override val condition: () -> Boolean = { true }
        ) : RequirementStep {
            override val id: String = permission
        }
        data class IgnoreBatteryOptimizations(
            override val condition: () -> Boolean = { true }
        ) : RequirementStep {
            override val id: String = "IGNORE_BATTERY_OPTIMIZATIONS"
        }
    }

    @Composable
    private fun OrderedRequirementsFlow(steps: List<RequirementStep>, triggerKey: Any = steps, onComplete: (results: Map<String, Boolean>) -> Unit) {
        val context = LocalContext.current
        val activeSteps = remember(triggerKey, steps) { steps.filter { it.condition() }.distinctBy { it.id } }
        var currentIndex by remember(triggerKey, activeSteps) { mutableIntStateOf(0) }
        val results = remember(triggerKey, activeSteps) { mutableStateMapOf<String, Boolean>() }
        val permissionLauncher = rememberLauncherForActivityResult(contract = ActivityResultContracts.RequestPermission()) { granted ->
            activeSteps.getOrNull(currentIndex)?.let { step -> results[step.id] = granted }
            currentIndex += 1
        }
        fun Context.isIgnoringBatteryOptimizationsSafe(): Boolean {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            return pm.isIgnoringBatteryOptimizations(packageName)
        }
        val batterySettingsLauncher = rememberLauncherForActivityResult(contract = ActivityResultContracts.StartActivityForResult()) {
            activeSteps.getOrNull(currentIndex)?.let { step -> results[step.id] = context.isIgnoringBatteryOptimizationsSafe() }
            currentIndex += 1
        }
        LaunchedEffect(triggerKey, currentIndex, activeSteps) {
            if (currentIndex >= activeSteps.size) {
                onComplete(results.toMap())
                return@LaunchedEffect
            }
            val step = activeSteps[currentIndex]
            if (!step.condition()) {
                currentIndex += 1
                return@LaunchedEffect
            }
            when (step) {
                is RequirementStep.RuntimePermission -> {
                    val granted = ContextCompat.checkSelfPermission(context, step.permission) == PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        results[step.id] = true
                        currentIndex += 1
                    } else permissionLauncher.launch(step.permission)
                }
                is RequirementStep.IgnoreBatteryOptimizations -> {
                    if (context.isIgnoringBatteryOptimizationsSafe()) {
                        results[step.id] = true
                        currentIndex += 1
                    } else batterySettingsLauncher.launch(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply { data = "package:$packageName".toUri() })
                }
            }
        }
    }

    public override fun onCreate(savedInstanceState: Bundle?) {
        if (BuildConfig.DEBUG) {
            val builder = StrictMode.ThreadPolicy.Builder()
                .detectAll()  // Enable all detections
                .penaltyLog()  // Log violations to the console
                .penaltyDropBox()
            StrictMode.setThreadPolicy(builder.build())
        }
        super.onCreate(savedInstanceState)

        timeIt("$TAG after handleNavIntent")

//        if (savedInstanceState != null) hasInitialized.value = savedInstanceState.getBoolean(INIT_KEY, false)
//        if (!hasInitialized.value) hasInitialized.value = true

        title = "Podcini.MainActivity"

        setContent {
            val initialized by isInitialized.collectAsStateWithLifecycle()
            if (!initialized) {
                val step by migrationStep.collectAsStateWithLifecycle()
                val prog by migrationProg.collectAsStateWithLifecycle()
                MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        Column(verticalArrangement = Arrangement.Center) {
                            AsyncImage(model = R.drawable.teaser, contentDescription = "Teaser", modifier = Modifier.fillMaxWidth())
                            Text(text = stringResource(R.string.init_text), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                            Text(text = "$step: $prog" , style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            } else {
                PodciniTheme {
                    intentState?.let {
                        var startFlow by remember { mutableStateOf(true) }
                        var permissionSummary by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
                        val requestItems = remember {
                            buildList {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(RequirementStep.RuntimePermission(permission = Manifest.permission.POST_NOTIFICATIONS))
                                add(RequirementStep.IgnoreBatteryOptimizations())
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(RequirementStep.RuntimePermission(permission = Manifest.permission.BLUETOOTH_CONNECT))
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) add(RequirementStep.RuntimePermission(permission = "android.permission.ACCESS_LOCAL_NETWORK"))
                            }
                        }
                        if (startFlow) {
                            OrderedRequirementsFlow(steps = requestItems, triggerKey = startFlow) { results ->
                                startFlow = false
                                permissionSummary = results
                            }
                        }
                        MainScreen()
                    }
                }
            }
        }

        window.decorView.postOnAnimation {
            lifecycleScope.launch(Dispatchers.IO) {
                initialize()
                AppGatewayRegistry.ensureSourceClients()
                startLiveMonitor()

                logProcess(TAG, "onCreate")

                withContext(Dispatchers.Main) {
                    handleNavIntent()
                    intentState = intent

                    timeIt("$TAG after setContent")
                    if (savedInstanceState == null) {
                        timeIt("$TAG after checking permission")
                        val currentVersion = packageManager.getPackageInfo(packageName, 0).versionName ?: "0"
                        if (currentVersion != appPrefsFlow!!.value.lastVersion) {
                            appIOScope.launch {
                                upsert(appPrefsFlow!!.value) { it.lastVersion = currentVersion }
                                crashLogFile.delete()
                            }
                        }
                        SynchronizationQueueSink.setServiceStarterImpl { SyncService.sync() }
                        scheduleUpdateTaskOnce(replace = false)
                    }

                    appIOScope.launch { SynchronizationQueueSink.syncNowIfNotSyncedRecently() }

                    WorkManager.getInstance(this@MainActivity).getWorkInfosByTagLiveData(FeedUpdateManager.WORK_TAG_FEED_UPDATE).observe(this@MainActivity) { workInfos: List<WorkInfo> ->
                        if (!hasFeedUpdateObserverStarted) {
                            hasFeedUpdateObserverStarted = true
                            return@observe
                        }
                        var isRefreshingFeeds = false
                        for (workInfo in workInfos) {
                            when (workInfo.state) {
                                WorkInfo.State.RUNNING, WorkInfo.State.ENQUEUED -> isRefreshingFeeds = true
                                else -> {}
                            }
                        }
                        EventFlow.postStickyEvent(FlowEvent.FeedUpdatingEvent(isRefreshingFeeds))
                    }
                    timeIt("$TAG end of onCreate")
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(Extras.generated_view_id.name, View.generateViewId())
//        outState.putBoolean(INIT_KEY, hasInitialized.value)
    }

    override fun onDestroy() {
        Logd(TAG) { "onDestroy" }
        WorkManager.getInstance(this).pruneWork()
        WorkManager.getInstance(applicationContext).pruneWork()
        closeTTS()
        super.onDestroy()
    }

    public override fun onStart() {
        super.onStart()
        procFlowEvents()
        timeIt("$TAG end of onStart")
    }

    override fun onStop() {
        super.onStop()
        cancelFlowEvents()
    }

    private var firstStart = true
    override fun onResume() {
        super.onResume()
        if (!isInitialized.value) return

        autoBackup()

//        if (!firstStart && appPrefsFlow?.value?.loadExternalApp == true && sourceClients.isEmpty())
//            AppGatewayRegistry.initialize(true, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate))

        if (appPrefsFlow!!.value.loadExternalApp && appAttribsFlow!!.value.langsPreferred.isEmpty()) {
            val appLocales = AppCompatDelegate.getApplicationLocales()
            val activeAppLocale = if (!appLocales.isEmpty) appLocales[0] else Resources.getSystem().configuration.locales[0]
            Logd(TAG) { "activeAppLocale?.language: ${activeAppLocale?.language} ${activeAppLocale?.toLanguageTag()}"}
            if (activeAppLocale?.language != "en") Logt(TAG, getString(R.string.locale_note))
        }

        firstStart = false
        val curTime = nowInMillis()
        Logd(TAG) { "onResume curTime: $curTime postRepeatsTime: ${appPrefsFlow!!.value.postRepeatsTime}" }
        if ((curTime - appPrefsFlow!!.value.postRepeatsTime) > 3600000L * 24)
            appIOScope.launch {
                val count = realm.query(Episode::class).query("playState == ${EpisodeState.AGAIN.code} OR playState == ${EpisodeState.FOREVER.code}").query("repeatTime <= $curTime").count().find()
                upsert(appPrefsFlow!!.value) { it.postRepeatsTime = curTime }
                if (count > 0) confirm(title = getString(R.string.repeats_past_due), message = getString(R.string.repeats_past_due_sum, count), confirmRes = R.string.OK, cancelRes = R.string.no,
                        onConfirm = { navTo(Facets(modeName = QuickAccess.Due.name)) })
            }

        timeIt("$TAG end of onResume")
    }

    private var eventSink: Job?     = null
    private var eventStickySink: Job? = null
    private fun cancelFlowEvents() {
        eventSink?.cancel()
        eventSink = null
        eventStickySink?.cancel()
        eventStickySink = null
    }
    // TODO: not needed
    private fun procFlowEvents() {
        if (eventSink == null) eventSink = lifecycleScope.launch { EventFlow.events.collectLatest { event -> Logd(TAG) { "Received event: ${event.TAG}" } } }
        if (eventStickySink == null) eventStickySink = lifecycleScope.launch { EventFlow.stickyEvents.collectLatest { event -> Logd(TAG) { "Received sticky event: ${event.TAG}" } } }
    }

    private fun handleNavIntent() {
        Logd(TAG) { "handleNavIntent()" }
        episodeForInfo = null
        if (sheetState.value == SheetPos.Expanded) sheetState.value = SheetPos.Partial
        when {
            intent.hasExtra(Extras.feed_id.name) -> {
                val feedId = intent.getLongExtra(Extras.feed_id.name, 0)
                Logd(TAG) { "handleNavIntent: feedId: $feedId" }
                if (feedId > 0) navTo(FeedDetails(feedId = feedId))
            }
            intent.hasExtra(Extras.queue_id.name) -> {
                val queueId = intent.getLongExtra(Extras.queue_id.name, 0)
                Logd(TAG) { "handleNavIntent: queueId: $queueId" }
                if (queueId >= 0) navTo(Queues(id = queueId))
            }
            intent.hasExtra(Extras.facet_name.name) -> {
                val facetName = intent.getStringExtra(Extras.facet_name.name)
                Logd(TAG) { "handleNavIntent: facetName: $facetName" }
                if (!facetName.isNullOrEmpty()) QuickAccess.entries.find { it.name == facetName }?.let { navTo(Facets(modeName = it.name)) }
            }
            intent.hasExtra(Extras.feed_url.name) -> {
                val feedurl = intent.getStringExtra(Extras.feed_url.name)
                val isShared = intent.getBooleanExtra(Extras.isShared.name, false)
                val source = intent.getStringExtra(Extras.source.name) ?: ""
                Logd(TAG) { "handleNavIntent feedurl: $feedurl" }
                if (!feedurl.isNullOrBlank()) navTo(OnlineFeed(url = feedurl, source = source, shared = isShared))
            }
            intent.hasExtra(Extras.search_string.name) -> {
                Logd(TAG) { "handleNavIntent search_string" }
                setFeedsSearcherAndText(query = intent.getStringExtra(Extras.search_string.name))
                navTo(OnlineSearch())
            }
            intent.getBooleanExtra(Extras.open_player.name, false) -> {
                Logd(TAG) { "handleNavIntent open_player" }
                sheetState.value = SheetPos.Expanded
            }
            intent.hasExtra("shortcut_route") -> {
                val route = intent.getStringExtra("shortcut_route")
                Logd(TAG) { "intent.hasExtra(shortcut_route) route $route" }
                val screen = when (route) {
                    "Queues" -> Queues()
                    "Facets" -> Facets()
                    "library" -> Library
                    "FindFeeds" -> OnlineSearch()
                    "Statistics" -> Statistics
                    else -> Library
                }
                navTo(screen)
            }
            else -> {
                // deeplink
                val uri = intent.data
                if (uri?.path == null) return
                Logd(TAG) { "Handling deeplink: $uri" }
                when (uri.path) {
                    "/deeplink/search" -> {
                        val query = uri.getQueryParameter("query") ?: return
                        setSearchTerms(query)
                        navTo(Search)
                    }
                    "/deeplink/main" -> {
                        val feature = uri.getQueryParameter("page") ?: return
                        when (feature) {
                            "FACETS" -> navTo(Facets())
                            "QUEUES" -> navTo(Queues())
                            "LIBRARY" -> navTo(Library)
                            "STATISTCS" -> navTo(Statistics)
                            else -> Logt(TAG, getString(R.string.app_action_not_found) + feature)
                        }
                    }
                    else -> {}
                }
            }
        }
        if (intent.getBooleanExtra(Extras.refresh_on_start.name, false)) {
            Logd(TAG) { "handleNavIntent refresh_on_start" }
            runOrAsk()
        }

        // to avoid handling the intent twice when the configuration changes    TODO: this is not a good way
//        setIntent(Intent(this@MainActivity, MainActivity::class.java))
    }

    @SuppressLint("MissingSuperCall")
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNavIntent()
    }

    @Suppress("EnumEntryName")
    enum class Extras {
        lastVersion,
        queue_id,
        facet_name,
        feed_id,
        feed_url,
        refresh_on_start,
        generated_view_id,
        search_string,
        isShared,
        source,
        open_player
    }

    companion object {
        private const val TAG = "MainActivity"
        // have to keep, otherwise release build may fail?!

//        private const val INIT_KEY = "app_init_state"

        fun Context.findActivity(): Activity? {
            var context = this
            while (context is ContextWrapper) {
                if (context is Activity) return context
                context = context.baseContext
            }
            return null
        }
    }
}
