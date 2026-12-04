package ac.mdiq.podcini.ui.compose

import ac.mdiq.podcini.PodciniApp.Companion.appIOScope
import ac.mdiq.podcini.PodciniApp.Companion.appMainScope
import ac.mdiq.podcini.R
import ac.mdiq.podcini.shared.nowInMillis
import ac.mdiq.podcini.storage.database.appAttribsFlow
import ac.mdiq.podcini.storage.database.upsert
import ac.mdiq.podcini.utils.Logd
import ac.mdiq.podcini.utils.toastMessagesFlow
import androidx.compose.animation.core.animate
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Velocity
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@Composable
fun CommonDialogWide(onDismiss: () -> Unit, content: @Composable (() -> Unit)) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, borderColor), modifier = Modifier.fillMaxWidth(0.9f)) {
            content()
        }
    }
}

@Composable
fun CommonDialog(onDismiss: () -> Unit, content: @Composable (() -> Unit)) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, borderColor)) {
            content()
        }
    }
}

@Composable
fun CommonPopupCard(onDismiss: () -> Unit, alignment: Alignment = Alignment.TopCenter, content: @Composable (() -> Unit)) {
    Popup(onDismissRequest = { onDismiss() }, alignment = alignment, properties = PopupProperties(focusable = true, dismissOnBackPress = true, dismissOnClickOutside = true, clippingEnabled = true, usePlatformDefaultWidth = false)) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface),
            modifier = Modifier.wrapContentSize(align = Alignment.Center).padding(16.dp), shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, borderColor)) {
            content()
        }
    }
}

@Composable
fun filterChipBorder(selected: Boolean): BorderStroke {
    val buttonAltColor = lerp(MaterialTheme.colorScheme.tertiary, Color.Green, 0.5f)
    return FilterChipDefaults.filterChipBorder(
        enabled = true,
        selected = selected,
        borderColor = buttonColor,
        selectedBorderColor = buttonAltColor,
        borderWidth = 1.dp,
        selectedBorderWidth = 2.dp
    )
}

@Composable
fun Spinner(items: List<String>, selectedItem: String, modifier: Modifier = Modifier, onItemSelected: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.tertiary, MaterialTheme.shapes.large), onExpandedChange = { expanded = it }) {
        val currentSelectedItem = rememberTextFieldState(initialText = selectedItem)
        BasicTextField(readOnly = true, state = currentSelectedItem, lineLimits = TextFieldLineLimits.SingleLine, // Recommended for dropdown anchors
            textStyle = LocalTextStyle.current.copy(
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = MaterialTheme.typography.bodyLarge.fontSize,
                fontWeight = FontWeight.Bold
            ),
            modifier = modifier.trackAsTextField().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, true),
            decorator = { innerTextField -> // Changed from 'decorationBox' to 'decorator'
                Row(modifier, verticalAlignment = Alignment.CenterVertically) {
                    innerTextField()
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                }
            }
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            for (i in items.indices) {
                DropdownMenuItem(text = { Text(items[i]) },
                    onClick = {
                        currentSelectedItem.edit { replace(0, length, items[i]) }
                        onItemSelected(i)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
fun CommentEditingDialog(textState: TextFieldState, autoSave: Boolean = true, onDismiss: () -> Unit, onSave: suspend () -> Unit) {
    Dialog(onDismissRequest = { onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var textChanged by remember { mutableStateOf(false) }
        LaunchedEffect(textState) {
            snapshotFlow { textState.text.toString() }.drop(1).debounce(300.milliseconds).collect { textChanged = true }
        }
        Surface(modifier = Modifier.fillMaxWidth().padding(16.dp), shape = MaterialTheme.shapes.medium, border = BorderStroke(1.dp, borderColor)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(stringResource(R.string.add_comment), color = textColor, style = CustomTextStyles.titleCustom)
                Spacer(modifier = Modifier.height(16.dp))
                BasicTextField(state = textState, textStyle = TextStyle(fontSize = 16.sp, color = textColor), modifier = Modifier.fillMaxWidth().trackAsTextField().height(300.dp).padding(10.dp).border(1.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small))
                Spacer(modifier = Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = { onDismiss() }) { Text(stringResource(R.string.cancel_label)) }
                    TextButton(onClick = {
                        appIOScope.launch { onSave() }
                        textChanged = false
                        onDismiss()
                    }) { Text("Save") }
                }
            }
        }
        LaunchedEffect(Unit) {
            while (autoSave) {
                delay(10000.milliseconds)
                if (textChanged) withContext(Dispatchers.IO) { onSave() }
                textChanged = false
            }
        }
    }
}

@Composable
fun NonlazyGrid(columns: Int, itemCount: Int, modifier: Modifier = Modifier, content: @Composable (Int) -> Unit) {
    val rows = remember {
        var r = itemCount / columns
        if (itemCount.mod(columns) > 0) r += 1
        r
    }
    Column(modifier = modifier) {
        for (rowId in 0 until rows) {
            val firstIndex = rowId * columns
            Row {
                for (columnId in 0 until columns) {
                    val index = firstIndex + columnId
                    Box(modifier = Modifier.fillMaxWidth().weight(1f)) { if (index < itemCount) content(index) }
                }
            }
        }
    }
}

@Composable
fun IconTitleSummaryActionRow(vecRes: Int, titleRes: Int, summaryRes: Int, callback: ()-> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(start = 10.dp, top = 10.dp)) {
        Icon(imageVector = ImageVector.vectorResource(vecRes), contentDescription = "", tint = textColor, modifier = Modifier.padding(end = 15.dp).size(40.dp))
        Column(modifier = Modifier.weight(1f).clickable { callback() }) {
            Text(stringResource(titleRes), color = textColor, style = CustomTextStyles.titleCustom, fontWeight = FontWeight.Bold)
            Text(stringResource(summaryRes), color = textColor, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
fun TitleSummaryActionColumn(titleRes: Int, summaryRes: Int, callback: ()-> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 10.dp).clickable { callback() }) {
        if (titleRes != 0) Text(stringResource(titleRes), color = textColor, style = CustomTextStyles.titleCustom, fontWeight = FontWeight.Bold)
        if (summaryRes != 0) Text(stringResource(summaryRes), color = textColor, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
fun TitleSummarySwitchRow(titleRes: Int, summaryRes: Int, initVal: Boolean, cb: (Boolean)->Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 10.dp)) {
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(titleRes), color = textColor, style = CustomTextStyles.titleCustom, fontWeight = FontWeight.Bold)
            Text(stringResource(summaryRes), color = textColor, style = MaterialTheme.typography.labelSmall)
        }
        var isChecked by remember { mutableStateOf(initVal) }
        Switch(checked = isChecked, onCheckedChange = {
            isChecked = it
            cb.invoke(it)
        })
    }
}

@Composable
fun CommonToast(onDismiss: () -> Unit) {
    val toasts by toastMessagesFlow.collectAsStateWithLifecycle()
    if (toasts.isEmpty()) return
    var isForeground by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            isForeground = when (event) {
                Lifecycle.Event.ON_RESUME -> true
                Lifecycle.Event.ON_PAUSE -> false
                else -> isForeground
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    if (isForeground && commonConfirms.isEmpty()) {
//        Popup(alignment = Alignment.Center, onDismissRequest = { onDismiss() }, properties = PopupProperties(focusable = false, clippingEnabled = false)) {
        Dialog(onDismissRequest = { onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = true, dismissOnBackPress = true)) {
            Column(modifier = Modifier.background(MaterialTheme.colorScheme.secondary, RoundedCornerShape(8.dp)).padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                var onHold by remember { mutableStateOf(false) }
                Row(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "close", modifier = Modifier.padding(start = 8.dp).clickable {
//                        toastMessagesFlow.update { it.filterNot { t-> t in toasts.take(3) } }
                        toastMessagesFlow.update { emptyList() }
                    })
                    Spacer(Modifier.weight(1f))
                    Icon(Icons.Filled.Lock, tint = if (onHold) Color.Red else Color.Green, contentDescription = "lock", modifier = Modifier.padding(end = 8.dp).clickable { onHold = !onHold })
                }
                for (toast in toasts.take(3)) {
                    LaunchedEffect(toast, isForeground, onHold) {
                        if (toast.m.isNotBlank() && isForeground) {
                            val durationMillis = if (onHold) 60 else 3
                            delay(durationMillis.seconds)
                            toastMessagesFlow.update { it - toast }
                        }
                    }
                    val color = if (toast.m.contains("Error:")) Color.Red else MaterialTheme.colorScheme.onSecondary
                    Text(text = toast.m, color = color, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

var AnyDialog by mutableStateOf<(@Composable () -> Unit)?>(null)

var commonConfirms = mutableStateListOf<CommonConfirmAttrib>()
data class CommonConfirmAttrib(
    val id: Long = nowInMillis(),
    val title: String,
    val message: String,
    val confirmRes: Int,
    val onConfirm: ()->Unit,
    val cancelRes: Int = 0,
    val onCancel: ()->Unit = {  },
    val neutralRes: Int = 0,
    val onNeutral: (()->Unit)? = null,
    val OptionRow:  @Composable ((CommonConfirmAttrib)->Unit) = {  }
)

fun confirm(title: String, message: String, confirmRes: Int, onConfirm: ()->Unit, cancelRes: Int = 0, onCancel: ()->Unit = {  }, neutralRes: Int = 0, onNeutral: (()->Unit)? = null, OptionRow:  @Composable ((CommonConfirmAttrib)->Unit) = {  }) {
    appMainScope.launch { commonConfirms.add(CommonConfirmAttrib(title = title, message = message, confirmRes = confirmRes, onConfirm = onConfirm, cancelRes = cancelRes, onCancel = onCancel, neutralRes = neutralRes, onNeutral = onNeutral, OptionRow = OptionRow)) }
}

@Composable
fun CommonConfirmDialog(c: CommonConfirmAttrib) {
    CommonDialog(onDismiss = { commonConfirms.remove(c) }) {
        Column {
            Text(c.title, style = MaterialTheme.typography.titleMedium)
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) { Text(c.message) }
            c.OptionRow(c)
            Row {
                Spacer(Modifier.weight(0.2f))
                if (c.cancelRes > 0) TextButton(onClick = {
                    commonConfirms.remove(c)
                    c.onCancel()
                }) { Text(stringResource(c.cancelRes)) }
                Spacer(Modifier.weight(0.2f))
                if (c.neutralRes > 0) TextButton(onClick = {
                    commonConfirms.remove(c)
                    c.onNeutral?.invoke()
                }) { Text(stringResource(c.neutralRes)) }
                Spacer(Modifier.weight(0.2f))
                TextButton(onClick = {
                    commonConfirms.remove(c)
                    c.onConfirm()
                }) { Text(stringResource(c.confirmRes)) }
                Spacer(Modifier.weight(0.2f))
            }
        }
    }
}

var commonMessage by mutableStateOf<CommonMessageAttrib?>(null)
data class CommonMessageAttrib(
    val title: String,
    val message: String,
    val okRes: Int,
    val onOK: ()->Unit
)

@Composable
fun LargePoster(c: CommonMessageAttrib) {
    AlertDialog(modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.tertiary, MaterialTheme.shapes.extraLarge), onDismissRequest = { },
        title = { Text(c.title) },
        text = { Box(modifier = Modifier.verticalScroll(rememberScrollState())) { Text(c.message) } },
        confirmButton = { TextButton(onClick = { c.onOK() }) { Text(stringResource(c.okRes)) } },
        dismissButton = { }
    )
}

@Composable
fun ConfirmDialog(titleRes: Int, message: String, showDialog: MutableState<Boolean>, cancellable: Boolean = true, onConfirm: () -> Unit) {
    if (showDialog.value) {
        AlertDialog(modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.tertiary, MaterialTheme.shapes.extraLarge), onDismissRequest = { showDialog.value = false },
            title = { if (titleRes != 0) Text(stringResource(titleRes)) },
            text = { Column(modifier = Modifier.verticalScroll(rememberScrollState())) { Text(message) } },
            confirmButton = {
                TextButton(onClick = {
                    onConfirm()
                    showDialog.value = false
                }) { Text(stringResource(R.string.confirm_label)) }
            },
            dismissButton = { if (cancellable) TextButton(onClick = { showDialog.value = false }) { Text(stringResource(R.string.cancel_label)) } }
        )
    }
}

@Composable
fun SearchBarRow(hintTextRes: Int, defaultText: String, modifier: Modifier = Modifier, history: List<String> = listOf(), performSearch: (String) -> Unit) {
    var showHistory by remember { mutableStateOf(false) }
    val queryText = rememberTextFieldState(initialText = defaultText)
    DropdownMenu(expanded = showHistory, onDismissRequest = { showHistory = false }) {
        for (i in history.indices) {
            DropdownMenuItem(text = { Text(history[i]) },
                onClick = {
                    queryText.edit { replace(0, length, history[i])}
                    performSearch(queryText.text.toString())
                    showHistory = false
                }
            )
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        val focusManager = LocalFocusManager.current
        TextField(state = queryText, lineLimits = TextFieldLineLimits.SingleLine, textStyle = TextStyle(fontSize = 14.sp), label = { Text(stringResource(hintTextRes), style = MaterialTheme.typography.labelSmall) }, modifier = Modifier.trackAsTextField().weight(1f),
            keyboardOptions = KeyboardOptions.Default.copy(imeAction = ImeAction.Done),
            onKeyboardAction = { performSearch(queryText.text.toString()); focusManager.clearFocus() },
            leadingIcon = if (history.isNotEmpty()) { { Icon(imageVector = ImageVector.vectorResource(R.drawable.ic_history), tint = buttonColor, contentDescription = "history",
                modifier = Modifier.padding(start = 5.dp).width(40.dp).height(40.dp).clickable { showHistory = true }) } } else null,
            trailingIcon = { Icon(imageVector = Icons.Filled.Search, tint = buttonColor, contentDescription = "search",
                modifier = Modifier.padding(start = 5.dp).width(40.dp).height(40.dp).clickable {
                    performSearch(queryText.text.toString()); focusManager.clearFocus()
                }) }
        )
    }
}

@Composable
fun NumberEditor(initVal: Int, label: String = "seconds", nz: Boolean = true, instant: Boolean = false, modifier: Modifier, cb: (Int)->Unit) {
    val inputVal = remember(initVal) { TextFieldState(initVal.toString()) }
    var showSet by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    fun set(value: Int?) {
        if (nz) {
            if (value != null) {
                cb(value)
                showSet = false
            }
        } else {
            val v = value ?: 0
            cb(v)
            showSet = false
        }
    }
    if (instant) {
        LaunchedEffect(inputVal) { snapshotFlow { inputVal.text }.drop(1).collect {
            val value = it.toString().toIntOrNull()
            showSet = value != null
            if (showSet) set(value)
        } }
        TextField(state = inputVal, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), label = { Text(label, style = MaterialTheme.typography.labelSmall) }, lineLimits = TextFieldLineLimits.SingleLine, modifier = modifier.trackAsTextField())
    } else {
        LaunchedEffect(inputVal) { snapshotFlow { inputVal.text }.drop(1).collect {
            Logd("NumberEditor") { "snapshotFlow { inputVal.text } it: $it"}
            showSet = it.toString().toIntOrNull() != null
        } }
        TextField(state = inputVal, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), label = { Text(label, style = MaterialTheme.typography.labelSmall) }, lineLimits = TextFieldLineLimits.SingleLine, modifier = modifier.trackAsTextField(),
            trailingIcon = { if (showSet) Icon(imageVector = Icons.Filled.Settings, contentDescription = "Settings icon", modifier = Modifier.size(30.dp).clickable { set(inputVal.text.toString().toIntOrNull()); focusManager.clearFocus() }) })
    }
}

@Composable
fun SelectLowerAllUpper(selectedList: MutableList<MutableState<Boolean>>, lowerCB: (()->Unit)?, allCB: ()->Unit, upperCB: (()->Unit)?) {
    val buttonAltColor = lerp(MaterialTheme.colorScheme.tertiary, Color.Green, 0.5f)
    var lowerSelected by remember { mutableStateOf(false) }
    var higherSelected by remember { mutableStateOf(false) }
    Spacer(Modifier.width(10.dp))
    if (lowerCB != null) {
        OutlinedButton(contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp), border = BorderStroke(2.dp, if (lowerSelected) buttonAltColor else borderColor),
            onClick = {
                val hIndex = selectedList.indexOfLast { it.value }
                if (hIndex < 0) return@OutlinedButton
                if (!lowerSelected) {
                    for (i in 0..hIndex) selectedList[i].value = true
                } else {
                    for (i in 0..hIndex) selectedList[i].value = false
                    selectedList[hIndex].value = true
                }
                lowerSelected = !lowerSelected
                lowerCB()
            },
        ) { Text(text = "<<<", maxLines = 1, color = textColor) }
        Spacer(Modifier.width(10.dp))
    }
    OutlinedButton(contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp), border = BorderStroke(2.dp, if (lowerSelected && higherSelected) buttonAltColor else borderColor),
        onClick = {
            val selectAll = !(lowerSelected && higherSelected)
            lowerSelected = selectAll
            higherSelected = selectAll
            for (i in selectedList.indices) selectedList[i].value = selectAll
            allCB()
        },
    ) { Text(text = "A", maxLines = 1, color = textColor) }
    if (upperCB != null) {
        Spacer(Modifier.width(10.dp))
        OutlinedButton(contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp), border = BorderStroke(2.dp, if (higherSelected) buttonAltColor else borderColor),
            onClick = {
                val lIndex = selectedList.indexOfFirst { it.value }
                if (lIndex < 0) return@OutlinedButton
                if (!higherSelected) {
                    for (i in lIndex..<selectedList.size) selectedList[i].value = true
                } else {
                    for (i in lIndex..<selectedList.size) selectedList[i].value = false
                    selectedList[lIndex].value = true
                }
                higherSelected = !higherSelected
                upperCB()
            },
        ) { Text(text = ">>>", maxLines = 1, color = textColor) }
    }
}

enum class TagType { Feed, Episode }

@Composable
fun TagSettingDialog(tagType: TagType, existingTags: Set<String>, multiples: Boolean = false, onDismiss: () -> Unit, cb: (List<String>)->Unit) {
    val appAttribs by appAttribsFlow!!.collectAsStateWithLifecycle()
    CommonPopupCard(onDismiss = onDismiss) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.tags_label), fontSize = MaterialTheme.typography.headlineSmall.fontSize, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 4.dp))
            val text = rememberTextFieldState(initialText = "")
            val allTags = remember { if (tagType == TagType.Feed) appAttribs.feedTagSet else appAttribs.episodeTagSet }
            var suggestedTags by remember { mutableStateOf(listOf<String>()) }
            var showSuggestions by remember { mutableStateOf(false) }
            val tags = remember { existingTags.toMutableStateList() }
            if (multiples) Text(stringResource(R.string.tagging_multiple_sum))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                tags.forEach { FilterChip(onClick = {  }, label = { Text(it) }, selected = false, trailingIcon = { Icon(imageVector = Icons.Filled.Close, contentDescription = "Close icon",
                    modifier = Modifier.padding(start = 3.dp).size(FilterChipDefaults.IconSize).clickable { tags.remove(it) }) }) }
            }
            val focusManager = LocalFocusManager.current
            LaunchedEffect(Unit) {
                snapshotFlow { text.text }.drop(1).collect {
                    suggestedTags = tags.filter { item -> item.contains(it, ignoreCase = true) && item !in tags }
                    showSuggestions = it.isNotEmpty() && suggestedTags.isNotEmpty()
                }
            }
            ExposedDropdownMenuBox(expanded = showSuggestions, onExpandedChange = { }) {
                TextField(state = text, placeholder = { Text("Type something...") }, keyboardOptions = KeyboardOptions.Default.copy(imeAction = ImeAction.Done),
                    textStyle = LocalTextStyle.current.copy(color = MaterialTheme.colorScheme.onSurface, fontSize = MaterialTheme.typography.bodyLarge.fontSize, fontWeight = FontWeight.Bold),
                    modifier = Modifier.fillMaxWidth().trackAsTextField().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, true), // Material3 requirement
                    onKeyboardAction =  {
                            if (text.text.isNotBlank()) {
                                if (text.text !in tags) tags.add(text.text.toString())
                                text.edit { replace(0, length, "")}
                            }
                        },
                    trailingIcon = { Icon(imageVector = Icons.Filled.Add, contentDescription = "Add icon",
                        modifier = Modifier.size(30.dp).clickable {
                            if (text.text.isNotBlank()) {
                                if (text.text !in tags) tags.add(text.text.toString())
                                text.edit { replace(0, length, "")}
                            }
                            focusManager.clearFocus()
                        }) }
                )
                ExposedDropdownMenu(expanded = showSuggestions, onDismissRequest = { showSuggestions = false }) {
                    for (i in suggestedTags.indices) {
                        DropdownMenuItem(text = { Text(suggestedTags[i]) },
                            onClick = {
                                text.edit { replace(0, length, suggestedTags[i])}
                                showSuggestions = false
                            }
                        )
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                allTags.forEach { FilterChip(onClick = { tags.add(it) }, label = { Text(it) }, selected = false ) }
            }
            Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp)) {
                Button(onClick = { onDismiss() }) { Text(stringResource(R.string.cancel_label)) }
                Spacer(Modifier.weight(1f))
                Button(onClick = {
                    Logd("TagsSettingDialog") { "tags: [${tags.joinToString()}] commonTags: [${existingTags.joinToString()}]" }
                    cb(tags)
                    appIOScope.launch {
                        if (tagType == TagType.Feed) {
                            val tagsSet = appAttribs.feedTagSet.toMutableSet() + tags
                            upsert(appAttribs) {
                                it.feedTagSet.clear()
                                it.feedTagSet.addAll(tagsSet)
                            }
                        } else {
                            val tagsSet = appAttribs.episodeTagSet.toMutableSet() + tags
                            upsert(appAttribs) {
                                it.episodeTagSet.clear()
                                it.episodeTagSet.addAll(tagsSet)
                            }
                        }
                    }
                    onDismiss()
                }) { Text(stringResource(R.string.confirm_label)) }
            }
        }
    }
}

@Composable
fun DismissOnPullDown(onDismiss: () -> Unit, modifier: Modifier = Modifier, dismissFraction: Float = 0.25f, content: @Composable () -> Unit) {
    val TAG = "DismissOnPullDown"
    var offsetPx by remember { mutableFloatStateOf(0f) }
    var heightPx by remember { mutableFloatStateOf(0f) }
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val connection = remember {
        object : NestedScrollConnection {
            private var contentScrolled = false
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y >= 0f || offsetPx <= 0f) return Offset.Zero
                val new = (offsetPx + available.y).coerceAtLeast(0f)
                val consumed = new - offsetPx
                offsetPx = new
                return Offset(0f, consumed)
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                if (consumed.y > 0f) contentScrolled = true
                if (available.y <= 0f || contentScrolled) return Offset.Zero
                offsetPx += available.y
                return Offset(0f, available.y)
            }
            override suspend fun onPreFling(available: Velocity): Velocity {
                contentScrolled = false
                Logd(TAG) {"onPreFling $offsetPx"}
                if (offsetPx <= 0f) return Velocity.Zero
                val dismiss = offsetPx > heightPx * dismissFraction || available.y > 2000f
                animate(offsetPx, if (dismiss) heightPx else 0f, available.y) { v, _ -> offsetPx = v }
                if (dismiss) currentOnDismiss()
                return available
            }
        }
    }
    Box(modifier.onSizeChanged { heightPx = it.height.toFloat() }.nestedScroll(connection).graphicsLayer {
        translationY = offsetPx
        alpha = if (heightPx > 0f) 1f - (offsetPx / heightPx) * 0.5f else 1f
    }) {
        content()
    }
}