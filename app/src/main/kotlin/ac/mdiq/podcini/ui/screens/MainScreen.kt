package ac.mdiq.podcini.ui.screens

import ac.mdiq.podcini.R
import ac.mdiq.podcini.playback.theatres
import ac.mdiq.podcini.shared.nowInMillis
import ac.mdiq.podcini.storage.database.appAttribsFlow
import ac.mdiq.podcini.storage.database.appPrefsFlow
import ac.mdiq.podcini.storage.database.upsert
import ac.mdiq.podcini.ui.compose.AnyDialog
import ac.mdiq.podcini.ui.compose.CommonConfirmDialog
import ac.mdiq.podcini.ui.compose.CommonToast
import ac.mdiq.podcini.ui.compose.LargePoster
import ac.mdiq.podcini.ui.compose.commonConfirms
import ac.mdiq.podcini.ui.compose.commonMessage
import ac.mdiq.podcini.utils.Logd
import ac.mdiq.podcini.utils.Loge
import ac.mdiq.podcini.utils.Logt
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds

private const val TAG = "MainScreen"

var playerMinHeight by mutableIntStateOf(100)

@Composable
fun MainScreen() {
    val lifecycleOwner = LocalLifecycleOwner.current
    val context by rememberUpdatedState(LocalContext.current)
    val lcScope = rememberCoroutineScope()
    val appPrefs by appPrefsFlow!!.collectAsStateWithLifecycle()

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            Logd(TAG) { "DisposableEffect LifecycleEventObserver: $event" }
            when (event) {
                Lifecycle.Event.ON_CREATE -> {
                    if (appAttribsFlow!!.value.restoreLastScreen) {
                        val restored: List<NavKey> = Json.decodeFromString(appAttribsFlow!!.value.backstack)
                        if (restored.isNotEmpty()) backStack.addAll(restored.take(10))
                    }
                }
                Lifecycle.Event.ON_START -> {}
                Lifecycle.Event.ON_RESUME -> {}
                Lifecycle.Event.ON_STOP -> {}
                Lifecycle.Event.ON_DESTROY -> {}
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {}
    }

    val player0 by theatres[0].mPlayerFlow.collectAsStateWithLifecycle()
    val curMedia0 by player0?.curMediaFlow?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) }

    val hasMedia = (curMedia0?.id ?: -1L) > 0L
    LaunchedEffect(hasMedia) { sheetState.value = if (hasMedia) SheetPos.Partial else SheetPos.Hidden }

    val bottomInsets = WindowInsets.ime.union(WindowInsets.navigationBars)
    val bottomInsetPadding = max(bottomInsets.asPaddingValues().calculateBottomPadding(), 15.dp)
    var savedDrawerValue by rememberSaveable { mutableStateOf(DrawerValue.Closed) }

    val drawerState = rememberDrawerState(initialValue = savedDrawerValue)

    val configuration = LocalConfiguration.current
    LaunchedEffect(configuration.orientation) {
        Logd(TAG) { "LaunchedEffect(configuration.orientation)" }
        withFrameNanos { }
        drawerState.snapTo(savedDrawerValue)
    }

    LaunchedEffect(drawerState.currentValue) { savedDrawerValue = drawerState.currentValue }
    val drawerCtrl = remember {
        object : DrawerController {
            override fun isOpen() = drawerState.isOpen
            override fun open() {
                lcScope.launch { drawerState.open() }
            }
            override fun close() {
                lcScope.launch { drawerState.close() }
            }
            override fun toggle() {
                lcScope.launch {
                    if (drawerState.isOpen) drawerState.close()
                    else drawerState.open()
                }
            }
        }
    }

    var lastLogTime by remember { mutableLongStateOf(0L) }
    if (appPrefs.customFolderUnavailable) {
        val currentTime = nowInMillis()
        if (currentTime - lastLogTime > 60000L) {
            Loge(TAG, stringResource(R.string.custum_folder_warning))
            lastLogTime = currentTime
        }
    }

    LaunchedEffect(Unit) {
        snapshotFlow { backStack.toList() }.debounce(200.milliseconds).collect { stack ->
            val json = Json.encodeToString(stack)
            withContext(Dispatchers.IO) { upsert(appAttribsFlow!!.value) { it.backstack = json } }
        }
    }

    @Composable
    fun SimpleSheet(state: SheetState, modifier: Modifier = Modifier, peekHeight: Dp = 100.dp, maxHeightFraction: Float = 1f, sheetContent: @Composable ColumnScope.() -> Unit, content: @Composable () -> Unit) {
        BoxWithConstraints(modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val scope = rememberCoroutineScope()
            val sheetHeight = maxHeight * maxHeightFraction
            val sheetHeightPx = with(density) { sheetHeight.toPx() }
            val peekPx = with(density) { peekHeight.toPx() }.coerceAtMost(sheetHeightPx)
            fun anchor(p: SheetPos) = when (p) {
                SheetPos.Expanded -> 0f
                SheetPos.Partial -> sheetHeightPx - peekPx
                SheetPos.Hidden -> sheetHeightPx
            }
            LaunchedEffect(state.value, sheetHeightPx, peekPx) {
                val target = anchor(state.value)
                if (!state.initialized) {
                    state.offset.snapTo(target)
                    state.initialized = true
                } else state.offset.animateTo(target)
            }
            val travel = anchor(SheetPos.Partial)
            fun settle(velocity: Float) {
                val toPeek = if (abs(velocity) > 1500f) velocity > 0f
                else state.offset.value > travel * 0.5f
                val target = if (toPeek) SheetPos.Partial else SheetPos.Expanded
                state.value = target
                scope.launch { state.offset.animateTo(anchor(target), initialVelocity = velocity) }
            }
            val dragState = rememberDraggableState { delta -> scope.launch { state.offset.snapTo((state.offset.value + delta).coerceIn(0f, travel)) } }

            Box(Modifier.fillMaxSize()) { content() }
            val nestedScroll = remember(state, travel) {
                object : NestedScrollConnection {
                    private var listScrolled = false
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        if (state.value != SheetPos.Expanded || available.y >= 0f || state.offset.value <= 0f) return Offset.Zero
                        val new = (state.offset.value + available.y).coerceAtLeast(0f)
                        val consumed = new - state.offset.value
                        scope.launch { state.offset.snapTo(new) }
                        return Offset(0f, consumed)
                    }
                    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                        if (source != NestedScrollSource.UserInput) return Offset.Zero
                        if (consumed.y > 0f) listScrolled = true
                        if (state.value != SheetPos.Expanded || available.y <= 0f) return Offset.Zero
                        if (listScrolled) return Offset.Zero
                        val new = (state.offset.value + available.y).coerceAtMost(travel)
                        val used = new - state.offset.value
                        scope.launch { state.offset.snapTo(new) }
                        return Offset(0f, used)
                    }
                    override suspend fun onPreFling(available: Velocity): Velocity {
                        listScrolled = false
                        if (state.offset.value <= 0f) return Velocity.Zero
                        settle(available.y)
                        return available
                    }
                }
            }
            Surface(shape = RoundedCornerShape(topStart = 2.dp, topEnd = 5.dp), shadowElevation = 8.dp, tonalElevation = 2.dp,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(sheetHeight)
                    .then(if (state.value == SheetPos.Expanded) { Modifier.draggable(state = dragState, orientation = Orientation.Vertical, onDragStopped = { settle(it) }) } else Modifier)
                    .graphicsLayer { translationY = state.offset.value }.nestedScroll(nestedScroll)) {
                Column(Modifier.fillMaxSize()) { sheetContent() }
            }
        }
    }

    val windowInfo = LocalWindowInfo.current
    val screenWidth = windowInfo.containerSize.width.dp
//    Logd(TAG) { "before CompositionLocalProvider" }
    CompositionLocalProvider(LocalDrawerController provides drawerCtrl, LocalDrawerState provides drawerState) {
        ModalNavigationDrawer(drawerState = drawerState, modifier = Modifier.fillMaxHeight(), drawerContent = { NavDrawerScreen() }) {
            SimpleSheet(state = sheetState, peekHeight = bottomInsetPadding + playerMinHeight.dp, sheetContent = { AVPlayerScreen() }) {
                val navigationBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                val dynamicBottomPadding = when (sheetState.value) {
                    SheetPos.Expanded -> 300.dp + navigationBarBottom
                    SheetPos.Partial -> playerMinHeight.dp + 15.dp
                    else -> 0.dp
                }
                Box(modifier = Modifier.background(MaterialTheme.colorScheme.surface).fillMaxSize().padding(bottom = dynamicBottomPadding)) {
                    NavDisplay(backStack = backStack, onBack = { navBack() }, entryProvider = myEntryProvider, entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator(), rememberViewModelStoreNavEntryDecorator()))
                    if ((curMedia0?.id ?: -1L) > 0 && sheetState.value == SheetPos.Hidden) Text(stringResource(R.string.player_in_drawer), color = Color.Yellow, style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = navigationBarBottom).background(Color.DarkGray).clickable { sheetState.value = SheetPos.Partial })
                }
            }
        }
    }

    AnyDialog?.invoke()
    if (commonConfirms.isNotEmpty()) CommonConfirmDialog(commonConfirms[0])
    if (commonMessage != null) LargePoster(commonMessage!!)
    CommonToast(onDismiss = { })

    BackHandler(enabled = handleBackSubScreens.isEmpty()) {
        Logd(TAG) { "BackHandler isBSExpanded: ${sheetState.value}" }
        val openDrawer = appPrefs.backButtonOpensDrawer
        val defPage = defaultNavKey
        Logd(TAG) { "BackHandler curruntRoute0: defPage: $defPage" }
        when {
            drawerState.isOpen -> drawerCtrl.close()
            sheetState.value == SheetPos.Expanded -> sheetState.value = SheetPos.Partial
            backStack.size > 1 -> navBack()
            backStack.size == 1 && defPage != backStack[0] -> navTo(defPage)
            openDrawer -> drawerCtrl.open()
            else -> Logt(TAG, context.getString(R.string.no_more_screens_back))
        }
    }
}

