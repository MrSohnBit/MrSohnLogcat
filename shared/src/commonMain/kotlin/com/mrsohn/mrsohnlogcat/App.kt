package com.mrsohn.mrsohnlogcat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mrsohn.mrsohnlogcat.component.AdbSettingsDialog
import com.mrsohn.mrsohnlogcat.component.FormatCheckbox
import com.mrsohn.mrsohnlogcat.component.LabelTitle
import com.mrsohn.mrsohnlogcat.component.LogEntryRow
import com.mrsohn.mrsohnlogcat.component.buildLogEntryText
import com.mrsohn.mrsohnlogcat.component.LogDetailDialog
import com.mrsohn.mrsohnlogcat.component.LogHistoryDialog
import com.mrsohn.mrsohnlogcat.component.tagColor
import com.mrsohn.mrsohnlogcat.data.DeviceInfo
import com.mrsohn.mrsohnlogcat.data.LogEntry
import com.mrsohn.mrsohnlogcat.data.LogLevel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds

@Composable
@Preview
fun App() {
    val settings = remember { getSettingsRepository() }
    var adbPath by remember { mutableStateOf(settings.getString("adbPath", "adb")) }
    var isAdbValid by remember { mutableStateOf<Boolean?>(null) }
    
    var themeMode by remember { mutableStateOf(settings.getString("themeMode", "0").toIntOrNull() ?: 0) }
    
    val isDark = when (themeMode) {
        1 -> false
        2 -> true
        else -> androidx.compose.foundation.isSystemInDarkTheme()
    }

    val repositoryForCheck = remember(adbPath) { getLogRepository(adbPath) }
    LaunchedEffect(adbPath) {
        // 경로 미설정("adb" 기본값 포함)이거나 저장된 경로가 동작하지 않으면 SDK → 공통 경로 adb 로 자동 설정
        if (adbPath.isBlank() || adbPath == "adb" || !repositoryForCheck.checkAdb(adbPath)) {
            val autoPath = findDefaultAdbPath()
            if (autoPath != null && autoPath != adbPath) {
                adbPath = autoPath
                settings.setString("adbPath", autoPath)
                return@LaunchedEffect // adbPath 변경으로 이 effect 가 다시 실행되어 검사한다
            }
        }
        isAdbValid = repositoryForCheck.checkAdb(adbPath)
    }

    MaterialTheme(
        colorScheme = if (isDark) darkColorScheme() else lightColorScheme()
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            if (isAdbValid == false) {
                AdbSetupScreen(
                    initialPath = adbPath,
                    onPathSelected = { newPath ->
                        adbPath = newPath
                        settings.setString("adbPath", newPath)
                    }
                )
            } else if (isAdbValid == true) {
                LogcatScreen(
                    adbPath = adbPath,
                    themeMode = themeMode,
                    onThemeChange = { newMode ->
                        themeMode = newMode
                        settings.setString("themeMode", newMode.toString())
                    },
                    onAdbPathChange = { newPath ->
                        adbPath = newPath
                        settings.setString("adbPath", newPath)
                    }
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        }
    }
}

@Composable
fun AdbSetupScreen(initialPath: String, onPathSelected: (String) -> Unit) {
    var path by remember { mutableStateOf(initialPath) }
    var error by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    val repository = remember { getLogRepository(path) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("ADB Configuration", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(16.dp))
        Text("Please provide the path to your 'adb' executable")
        Spacer(Modifier.height(24.dp))
        
        TextField(
            value = path,
            onValueChange = { path = it },
            label = { Text("ADB Path") },
            modifier = Modifier.fillMaxWidth(),
            isError = error != null
        )
        
        if (error != null) {
            Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        
        Spacer(Modifier.height(24.dp))
        
        Button(
            onClick = {
                testing = true
                scope.launch {
                    val isValid = repository.checkAdb(path)
                    testing = false
                    if (isValid) {
                        onPathSelected(path)
                    } else {
                        error = "Could not find adb at the specified path."
                    }
                }
            },
            enabled = !testing
        ) {
            if (testing) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), color = Color.White)
            } else {
                Text("Test and Save")
            }
        }
    }
}

@Composable
fun LogcatScreen(
    adbPath: String,
    themeMode: Int,
    onThemeChange: (Int) -> Unit,
    onAdbPathChange: (String) -> Unit
) {
    val isDark = when (themeMode) {
        1 -> false
        2 -> true
        else -> androidx.compose.foundation.isSystemInDarkTheme()
    }
    val repository = remember(adbPath) { getLogRepository(adbPath) }
    val settings = remember { getSettingsRepository() }
    
    // Data Storage
    // Snapshot lists: size changes are observed by composition (log counter, LazyColumn),
    // and appending no longer copies the whole list. All mutations happen on the main thread.
    val allLogs = remember { mutableStateListOf<LogEntry>() }
    val displayLogs = remember { mutableStateListOf<LogEntry>() }
    // Entries that passed the filter but could not be pushed to displayLogs yet
    // (user is interacting with the list, or notepad mode is active). Never dropped silently.
    val pendingDisplayLogs = remember { mutableListOf<LogEntry>() }
    // Bumped on every buffer reset (device switch, adb path change, Clear). A filter pass that
    // started before the reset must not write its now-stale result back into displayLogs.
    var logGeneration by remember { mutableStateOf(0) }
    
    // UI Mode
    var isNotepadMode by remember { mutableStateOf(false) }
    var notepadTextValue by remember { mutableStateOf(TextFieldValue("")) }
    val listState = rememberLazyListState()
    val notepadScrollState = rememberScrollState()

    // Settings & State
    var isPaused by remember { mutableStateOf(false) }
    var devices by remember { mutableStateOf(listOf<DeviceInfo>()) }
    var selectedDeviceSerial by remember { mutableStateOf(settings.getString("selectedDevice", "")) }
    var filterText by remember { mutableStateOf(settings.getString("filterText", "")) }
    var tagFilter by remember { mutableStateOf(settings.getString("tagFilter", "")) }
    var packageFilter by remember { mutableStateOf(settings.getString("packageFilter", "")) }
    var includeMessageText by remember { mutableStateOf(settings.getString("includeText", "")) }
    var isRegex by remember { mutableStateOf(settings.getBoolean("isRegex", false)) }

    var savedPackages by remember { mutableStateOf(settings.getString("savedPackages", "").split("|").filter { it.isNotEmpty() }.toSet()) }
    var savedTags by remember { mutableStateOf(settings.getString("savedTags", "").split("|").filter { it.isNotEmpty() }.toSet()) }
    var savedFilters by remember { mutableStateOf(settings.getString("savedFilters", "").split("|").filter { it.isNotEmpty() }.toSet()) }
    var savedSearches by remember { mutableStateOf(settings.getString("savedSearches", "").split("|").filter { it.isNotEmpty() }.toSet()) }
    var excludedTags by remember { mutableStateOf(settings.getString("excludedTags", "View|MixpanelAPI|GestureDetector|VRI").split("|").filter { it.isNotEmpty() }.toSet()) }

    var selectedLevels by remember { mutableStateOf(LogLevel.entries.filter { settings.getBoolean("level_${it.name}", it != LogLevel.VERBOSE) }.toSet()) }

    var showTimestamp by remember { mutableStateOf(settings.getBoolean("showTimestamp", true)) }
    var showPid by remember { mutableStateOf(settings.getBoolean("showPid", true)) }
    var showTid by remember { mutableStateOf(settings.getBoolean("showTid", true)) }
    var showLevel by remember { mutableStateOf(settings.getBoolean("showLevel", true)) }
    var showTag by remember { mutableStateOf(settings.getBoolean("showTag", true)) }
    var showPackage by remember { mutableStateOf(settings.getBoolean("showPackage", true)) }
    var fontSize by remember { mutableStateOf(settings.getString("fontSize", "12").toIntOrNull() ?: 12) }

    var targetPids by remember { mutableStateOf(setOf<Int>()) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var selectedDetailLog by remember { mutableStateOf<List<LogEntry>?>(null) }
    
    val searchFocusRequester = remember { FocusRequester() }
    val listFocusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    
    var autoScroll by remember { mutableStateOf(true) }
    var isMousePressed by remember { mutableStateOf(false) } 
    var isShiftPressed by remember { mutableStateOf(false) }
    var lastInteractionTime by remember { mutableStateOf(0L) }
    // Target speed of the edge auto-scroll, px/second. Negative scrolls up, 0 is off.
    var edgeScrollVelocity by remember { mutableStateOf(0f) }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var currentSearchMatchIndex by remember { mutableStateOf(-1) }

    // --- Alt+drag block (column) selection ---
    // Ends are held by entry id, not list index: the display list drops its head when it grows
    // past its cap, which would shift every index under a selection.
    var blockAnchor by remember { mutableStateOf<BlockPoint?>(null) }
    var blockFocus by remember { mutableStateOf<BlockPoint?>(null) }
    // Pointer position while an Alt-drag is in progress, so edge auto-scroll can extend the block.
    var blockDragPosition by remember { mutableStateOf<Offset?>(null) }
    // Bumped to drop the SelectionContainer's ordinary selection when a block selection starts.
    var selectionEpoch by remember { mutableStateOf(0) }
    val textMeasurer = rememberTextMeasurer(cacheSize = 256)
    val clipboardManager = LocalClipboardManager.current

    fun clearBlockSelection() { blockAnchor = null; blockFocus = null; blockDragPosition = null }

    fun indexOfLogId(id: Long): Int {
        // Ids are ascending within a buffer generation, so displayLogs is sorted by id.
        val i = displayLogs.binarySearch { it.id.compareTo(id) }
        return if (i >= 0) i else -1
    }

    /** Maps a position in the log area to the row under it, clamped to the visible rows. */
    fun blockHitTest(position: Offset): BlockPoint? {
        val info = listState.layoutInfo
        val items = info.visibleItemsInfo
        if (items.isEmpty()) return null
        // Item offsets start after the top content padding; viewportStartOffset is minus that padding.
        val shift = -info.viewportStartOffset
        val item = items.firstOrNull { position.y < it.offset + shift + it.size } ?: items.last()
        val yInItem = (position.y - (item.offset + shift)).coerceIn(0f, item.size.toFloat())
        val id = displayLogs.getOrNull(item.index)?.id ?: return null
        return BlockPoint(id, yInItem, position.x)
    }

    val blockRect by remember {
        derivedStateOf {
            val a = blockAnchor ?: return@derivedStateOf null
            val f = blockFocus ?: return@derivedStateOf null
            val ai = indexOfLogId(a.id); val fi = indexOfLogId(f.id)
            if (ai < 0 || fi < 0) return@derivedStateOf null
            val (top, bottom) = if (ai < fi || (ai == fi && a.y <= f.y)) (ai to a) to (fi to f) else (fi to f) to (ai to a)
            BlockRect(top.first, top.second.y, bottom.first, bottom.second.y, minOf(a.x, f.x), maxOf(a.x, f.x))
        }
    }

    // Same style the row's Text resolves to, so the measured layout matches what is on screen.
    val rowTextStyle = LocalTextStyle.current.merge(
        TextStyle(fontSize = fontSize.sp, fontFamily = FontFamily.Monospace, lineHeight = fontSize.sp)
    )

    /** Character ranges of [entry] (at [index]) inside [rect], one per visual line it covers. */
    fun blockRangesOf(index: Int, entry: LogEntry, rect: BlockRect): List<IntRange> {
        if (index < rect.topIndex || index > rect.bottomIndex) return emptyList()
        val width = listState.layoutInfo.viewportSize.width
        if (width <= 0) return emptyList()
        val layout = textMeasurer.measure(
            buildLogEntryText(entry, showTimestamp, showPid, showTid, showLevel, showTag, showPackage, isDark),
            style = rowTextStyle,
            constraints = Constraints(maxWidth = width)
        )
        val spanTop = if (index == rect.topIndex) rect.topY else Float.NEGATIVE_INFINITY
        val spanBottom = if (index == rect.bottomIndex) rect.bottomY else Float.POSITIVE_INFINITY
        val ranges = ArrayList<IntRange>(1)
        for (line in 0 until layout.lineCount) {
            val lineTop = layout.getLineTop(line); val lineBottom = layout.getLineBottom(line)
            if (lineTop > spanBottom || lineBottom <= spanTop) continue
            val mid = (lineTop + lineBottom) / 2f
            val start = layout.getOffsetForPosition(Offset(rect.left, mid))
            val end = layout.getOffsetForPosition(Offset(rect.right, mid))
            if (end > start) ranges += start until end
        }
        return ranges
    }

    /** Text of the block selection: one line per covered visual line, top to bottom. */
    fun blockSelectionText(rect: BlockRect): String = buildString {
        for (index in rect.topIndex..rect.bottomIndex) {
            val entry = displayLogs.getOrNull(index) ?: continue
            val text = buildLogEntryText(entry, showTimestamp, showPid, showTid, showLevel, showTag, showPackage, isDark).text
            for (range in blockRangesOf(index, entry, rect)) {
                if (isNotEmpty()) append('\n')
                append(text, range.first, range.last + 1)
            }
        }
    }

    // Helper for generating text content (reusable for Notepad and Saving)
    fun buildLogsRawText(entries: List<LogEntry>): String = buildString {
        entries.forEach { entry ->
            if (showTimestamp) append("${entry.timestamp} ")
            if (showPid || showTid) {
                if (showPid) append(entry.processId.toString().padStart(5))
                if (showPid && showTid) append("-")
                if (showTid) append(entry.threadId.toString().padStart(5))
                append(" ")
            }
            if (showPackage) append("${(entry.packageName ?: "?").padEnd(25)} ")
            if (showTag) append("${entry.tag.padEnd(35)} ")
            if (showLevel) append("${entry.level.name.first()} ")
            append(entry.message)
            append("\n")
        }
    }

    fun generateAnnotatedText(entries: List<LogEntry>): AnnotatedString = buildAnnotatedString {
        entries.forEachIndexed { index, entry ->
            val levelColor = when (entry.level) {
                LogLevel.VERBOSE -> Color.Gray
                LogLevel.DEBUG -> Color(0xFF64B5F6)
                LogLevel.INFO -> Color(0xFF81C784)
                LogLevel.WARN -> Color(0xFFFFB74D)
                LogLevel.ERROR, LogLevel.FATAL -> Color(0xFFE57373)
            }
            if (showTimestamp) {
                val s = length; append("${entry.timestamp} ")
                addStyle(SpanStyle(color = Color(0xFF4FC3F7)), s, length)
            }
            if (showPid || showTid) {
                val s = length
                if (showPid) append(entry.processId.toString().padStart(5))
                if (showPid && showTid) append("-")
                if (showTid) append(entry.threadId.toString().padStart(5))
                append(" ")
                addStyle(SpanStyle(color = Color(0xFFFFA726)), s, length)
            }
            if (showPackage) {
                val s = length; append("${(entry.packageName ?: "?").padEnd(25)} ")
                addStyle(SpanStyle(color = Color(0xFFAED581)), s, length)
            }
            if (showTag) {
                val s = length; append("${entry.tag.padEnd(35)} ")
                addStyle(SpanStyle(color = tagColor(entry.tag, isDark)), s, length)
            }
            if (showLevel) {
                val s = length; append("${entry.level.name.first()} ")
                addStyle(SpanStyle(color = levelColor, fontWeight = FontWeight.Bold), s, length)
            }
            val msgS = length; append(entry.message)
            addStyle(SpanStyle(color = levelColor), msgS, length)
            if (index < entries.size - 1) append("\n")
        }
    }

    fun shouldShowEntry(entry: LogEntry): Boolean {
        if (!selectedLevels.contains(entry.level)) return false
        if (excludedTags.any { entry.tag.equals(it, ignoreCase = true) || entry.tag.startsWith(it, ignoreCase = true) }) return false
        val matchesPackage = packageFilter.isEmpty() || (entry.processId != 0 && targetPids.contains(entry.processId)) || (entry.packageName?.startsWith(packageFilter, ignoreCase = true) == true)
        if (!matchesPackage) return false
        val tagParts = tagFilter.split(Regex("\\s+")).filter { it.isNotBlank() }
        val tagExclusions = tagParts.filter { it.startsWith("-tag:") }.map { it.removePrefix("-tag:") }
        val tagInclusions = tagParts.filter { !it.startsWith("-tag:") }
        val tagMatches = (tagExclusions.isEmpty() || !tagExclusions.any { entry.tag.contains(it, ignoreCase = true) }) &&
                         (tagInclusions.isEmpty() || tagInclusions.any { entry.tag.contains(it, ignoreCase = true) || (entry.tag == "SYSTEM" && entry.message.contains(it, ignoreCase = true)) })
        if (!tagMatches) return false
        val includeWords = includeMessageText.split(";").map { it.trim() }.filter { it.isNotEmpty() }
        if (includeWords.isNotEmpty()) {
            val matchesInclude = includeWords.any { word -> entry.message.contains(word, ignoreCase = true) || (showTag && entry.tag.contains(word, ignoreCase = true)) || (showPackage && entry.packageName?.contains(word, ignoreCase = true) == true) }
            if (!matchesInclude) return false
        }
        return true
    }

    // --- Persistence Effects ---
    LaunchedEffect(filterText, tagFilter, packageFilter, includeMessageText, isRegex, selectedDeviceSerial, excludedTags) {
        delay(400.milliseconds) // these change on every keystroke
        settings.setString("filterText", filterText); settings.setString("tagFilter", tagFilter); settings.setString("packageFilter", packageFilter); settings.setString("includeText", includeMessageText); settings.setBoolean("isRegex", isRegex); settings.setString("selectedDevice", selectedDeviceSerial); settings.setString("excludedTags", excludedTags.joinToString("|"))
    }
    LaunchedEffect(savedPackages, savedTags, savedFilters, savedSearches) {
        settings.setString("savedPackages", savedPackages.joinToString("|")); settings.setString("savedTags", savedTags.joinToString("|")); settings.setString("savedFilters", savedFilters.joinToString("|")); settings.setString("savedSearches", savedSearches.joinToString("|"))
    }
    LaunchedEffect(showTimestamp, showPid, showTid, showLevel, showTag, showPackage, fontSize) {
        settings.setBoolean("showTimestamp", showTimestamp); settings.setBoolean("showPid", showPid); settings.setBoolean("showTid", showTid); settings.setBoolean("showLevel", showLevel); settings.setBoolean("showTag", showTag); settings.setBoolean("showPackage", showPackage); settings.setString("fontSize", fontSize.toString())
    }
    LaunchedEffect(selectedLevels) { LogLevel.entries.forEach { settings.setBoolean("level_${it.name}", selectedLevels.contains(it)) } }

    // --- Filter logic ---
    LaunchedEffect(tagFilter, packageFilter, includeMessageText, selectedLevels, excludedTags, targetPids, logGeneration) {
        val generation = logGeneration
        val snapshot = allLogs.toList()
        withContext(Dispatchers.Default) {
            val filtered = snapshot.filter { shouldShowEntry(it) }
            withContext(Dispatchers.Main) {
                // The buffers were reset while we filtered off-thread, so `filtered` holds entries
                // from a stream that is gone. Writing it back would resurrect them - and their ids
                // can collide with the new stream's, which LazyColumn rejects as duplicate keys.
                // The generation is an effect key, so a fresh pass is already on its way.
                if (generation != logGeneration) return@withContext
                // Entries that arrived while the (off-thread) filtering ran are not in `snapshot`;
                // re-check just that tail against the new filter so nothing is dropped. Ids are
                // monotonic within a generation, so this tail is disjoint from `filtered`.
                val lastFilteredId = snapshot.lastOrNull()?.id ?: Long.MIN_VALUE
                val arrivedWhileFiltering = allLogs.asReversed().takeWhile { it.id > lastFilteredId }.reversed()
                pendingDisplayLogs.clear()
                displayLogs.clear()
                displayLogs.addAll(filtered)
                displayLogs.addAll(arrivedWhileFiltering.filter { shouldShowEntry(it) })
            }
        }
    }

    LaunchedEffect(repository) { while (true) { devices = repository.getDevices(); if (selectedDeviceSerial.isEmpty() && devices.isNotEmpty()) selectedDeviceSerial = devices.first().serial; delay(3000) } }

    fun canFlushDisplay(): Boolean {
        if (isNotepadMode || isPaused) return false
        val now = java.lang.System.currentTimeMillis()
        return !isMousePressed && !isShiftPressed && (now - lastInteractionTime >= 3000)
    }

    // Must be called on the main thread.
    fun resetLogBuffers() {
        allLogs.clear()
        pendingDisplayLogs.clear()
        displayLogs.clear()
        logGeneration++
    }

    // Must be called on the main thread.
    fun flushPendingDisplayLogs() {
        if (pendingDisplayLogs.isEmpty()) return
        displayLogs.addAll(pendingDisplayLogs)
        pendingDisplayLogs.clear()
        if (displayLogs.size > 30000) displayLogs.subList(0, 2000).clear()
    }

    // --- Log Collection Loop ---
    LaunchedEffect(repository, selectedDeviceSerial) {
        withContext(Dispatchers.Default) {
            withContext(Dispatchers.Main) { resetLogBuffers() }
            var isFirstCollection = true
            var lastStreamError: String? = null
            while (true) {
                val incomingBuffer = mutableListOf<LogEntry>(); val displayBuffer = mutableListOf<LogEntry>()
                var lastBatchTime = java.lang.System.currentTimeMillis()
                try {
                    repository.getLogs(selectedDeviceSerial.ifEmpty { null }, onlyNew = !isFirstCollection).collect { entry ->
                        lastStreamError = null
                        incomingBuffer.add(entry)
                        if (shouldShowEntry(entry)) displayBuffer.add(entry)
                        val now = java.lang.System.currentTimeMillis()
                        if (now - lastBatchTime > 300 || incomingBuffer.size > 500) {
                            val inBatch = incomingBuffer.toList(); val dispBatch = displayBuffer.toList()
                            incomingBuffer.clear(); displayBuffer.clear()
                            withContext(Dispatchers.Main) {
                                allLogs.addAll(inBatch)
                                if (allLogs.size > 55000) allLogs.subList(0, 5000).clear()
                                pendingDisplayLogs.addAll(dispBatch)
                                if (pendingDisplayLogs.size > 30000) pendingDisplayLogs.subList(0, 2000).clear()
                                if (canFlushDisplay()) flushPendingDisplayLogs()
                            }
                            lastBatchTime = now
                        }
                        isFirstCollection = false
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Report once per distinct failure instead of every 2s retry.
                    val message = e.message ?: e.toString()
                    if (message != lastStreamError) {
                        lastStreamError = message
                        scope.launch { snackbarHostState.showSnackbar("Log stream error: $message") }
                    }
                }
                delay(2000.milliseconds)
            }
        }
    }

    LaunchedEffect(packageFilter, selectedDeviceSerial) {
        if (packageFilter.isNotBlank()) {
            while (true) {
                targetPids = repository.getPidsForPackage(packageFilter, selectedDeviceSerial.ifEmpty { null }).toSet()
                delay(2000.milliseconds)
            }
        } else targetPids = emptySet()
    }

    // Runs the edge auto-scroll off the frame clock, so the configured px/second is what you get
    // no matter how often the mouse reports a position. Idles while no drag is at an edge.
    LaunchedEffect(listState) {
        while (true) {
            snapshotFlow { edgeScrollVelocity }.first { it != 0f }
            var lastFrameNanos = withFrameNanos { it }
            while (true) {
                val velocity = edgeScrollVelocity
                if (velocity == 0f) break
                val seconds = withFrameNanos { frameNanos ->
                    val elapsed = (frameNanos - lastFrameNanos) / 1_000_000_000f
                    lastFrameNanos = frameNanos
                    elapsed.coerceIn(0f, 0.05f) // a stalled frame must not teleport the list
                }
                listState.scrollBy(velocity * seconds)
                // The rows slide under a still pointer, so the block's moving end must follow.
                blockDragPosition?.let { pos -> blockHitTest(pos)?.let { blockFocus = it } }
            }
        }
    }

    // Key events are only routed while something has focus, so nothing in the window responded to
    // Cmd+F, Escape or the search arrows until a text field had been clicked. Parking focus on the
    // log area at startup fixes that. It is deliberately not re-requested on click: SelectionContainer
    // takes focus when a text selection starts and needs to keep it for its own copy shortcut.
    LaunchedEffect(Unit) { runCatching { listFocusRequester.requestFocus() } }

    // Catches up once the user goes idle / leaves notepad mode, even if no new log arrives.
    LaunchedEffect(Unit) {
        while (true) {
            delay(500.milliseconds)
            if (canFlushDisplay()) flushPendingDisplayLogs()
        }
    }

    // --- Search Navigation ---
    val searchMatches = remember(displayLogs.size, filterText, isRegex) {
        if (filterText.isEmpty()) return@remember emptyList<Int>()
        displayLogs.indices.filter { idx ->
            val entry = displayLogs[idx]
            if (isRegex) { try { filterText.toRegex(RegexOption.IGNORE_CASE).containsMatchIn(entry.message) } catch (e: Exception) { false } }
            else entry.message.contains(filterText, ignoreCase = true)
        }
    }

    // A new search invalidates the previous cursor.
    LaunchedEffect(filterText, isRegex) { currentSearchMatchIndex = -1 }

    fun moveToSearchMatch(delta: Int) {
        if (searchMatches.isEmpty()) return
        val target = if (currentSearchMatchIndex !in searchMatches.indices) {
            if (delta > 0) 0 else searchMatches.size - 1
        } else {
            (currentSearchMatchIndex + delta).mod(searchMatches.size)
        }
        currentSearchMatchIndex = target
        autoScroll = false
        scope.launch { listState.scrollToItem(searchMatches[target]) }
    }

    val isAtBottom by remember { derivedStateOf { val layoutInfo = listState.layoutInfo; val visibleItemsInfo = layoutInfo.visibleItemsInfo; if (visibleItemsInfo.isEmpty()) true else { val lastVisibleItem = visibleItemsInfo.last(); lastVisibleItem.index == layoutInfo.totalItemsCount - 1 && lastVisibleItem.offset + lastVisibleItem.size <= layoutInfo.viewportEndOffset } } }

    LaunchedEffect(displayLogs.size, tagFilter, packageFilter, includeMessageText, filterText, selectedLevels) { 
        if (!isNotepadMode && autoScroll && displayLogs.isNotEmpty()) listState.scrollToItem(displayLogs.size - 1) 
    }
    LaunchedEffect(listState.isScrollInProgress) { 
        if (listState.isScrollInProgress) { snapshotFlow { isAtBottom }.collect { autoScroll = it } } 
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).onPreviewKeyEvent { 
                if (it.key == Key.ShiftLeft || it.key == Key.ShiftRight) {
                    isShiftPressed = it.type == KeyEventType.KeyDown
                    lastInteractionTime = java.lang.System.currentTimeMillis()
                }
                if (it.type == KeyEventType.KeyDown) {
                    if ((it.isCtrlPressed || it.isMetaPressed) && it.key == Key.F) { scope.launch { delay(50); searchFocusRequester.requestFocus() }; return@onPreviewKeyEvent true }
                    if ((it.isCtrlPressed || it.isMetaPressed) && it.key == Key.C) {
                        val rect = blockRect
                        if (rect != null && !isNotepadMode) {
                            clipboardManager.setText(AnnotatedString(blockSelectionText(rect)))
                            return@onPreviewKeyEvent true
                        }
                    }
                    if (it.key == Key.Escape && blockAnchor != null) { clearBlockSelection(); return@onPreviewKeyEvent true }
                    if (it.key == Key.Escape) { filterText = ""; focusManager.clearFocus(); return@onPreviewKeyEvent true }
                    if (!isNotepadMode) {
                        if (it.key == Key.DirectionDown && searchMatches.isNotEmpty()) { moveToSearchMatch(1); return@onPreviewKeyEvent true }
                        if (it.key == Key.DirectionUp && searchMatches.isNotEmpty()) { moveToSearchMatch(-1); return@onPreviewKeyEvent true }
                    }
                }
                false
            }
        ) {
            // --- Toolbar ---
            Row(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Device ", fontSize = 11.sp)
                    var showDeviceMenu by remember { mutableStateOf(false) }
                    Box {
                        OutlinedButton(onClick = { showDeviceMenu = true }, modifier = Modifier.height(32.dp), contentPadding = PaddingValues(horizontal = 8.dp)) {
                            val currentDevice = devices.find { it.serial == selectedDeviceSerial }
                            Text(currentDevice?.let { "${it.model} (${it.serial})" } ?: "No Device", fontSize = 12.sp)
                        }
                        DropdownMenu(expanded = showDeviceMenu, onDismissRequest = { showDeviceMenu = false }) {
                            devices.forEach { device -> DropdownMenuItem(text = { Text("${device.model} (${device.serial})") }, onClick = { selectedDeviceSerial = device.serial; showDeviceMenu = false }) }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Theme:", style = MaterialTheme.typography.bodySmall)
                    var showThemeMenu by remember { mutableStateOf(false) }
                    Box {
                        TextButton(onClick = { showThemeMenu = true }, modifier = Modifier.height(32.dp)) { Text(when(themeMode) { 1 -> "Light"; 2 -> "Dark"; else -> "System" }, fontSize = 12.sp) }
                        DropdownMenu(expanded = showThemeMenu, onDismissRequest = { showThemeMenu = false }) {
                            DropdownMenuItem(text = { Text("System") }, onClick = { onThemeChange(0); showThemeMenu = false })
                            DropdownMenuItem(text = { Text("Light") }, onClick = { onThemeChange(1); showThemeMenu = false })
                            DropdownMenuItem(text = { Text("Dark") }, onClick = { onThemeChange(2); showThemeMenu = false })
                        }
                    }
                    Text("Font:", style = MaterialTheme.typography.bodySmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { if (fontSize > 8) fontSize-- }, modifier = Modifier.size(24.dp)) { Text("-", color = if (isDark) Color.White else Color.Black) }
                        Text("$fontSize", fontSize = 12.sp, color = if (isDark) Color.White else Color.Black)
                        IconButton(onClick = { if (fontSize < 30) fontSize++ }, modifier = Modifier.size(24.dp)) { Text("+", color = if (isDark) Color.White else Color.Black) }
                    }
                    IconButton(onClick = { showSettingsDialog = true }, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.Settings, "Settings", modifier = Modifier.size(20.dp)) }
                }
            }

            // --- Filters Rows ---
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                LabelTitle("Levels")
                LogLevel.entries.forEach { level ->
                    FilterChip(selected = selectedLevels.contains(level), onClick = { selectedLevels = if (selectedLevels.contains(level)) selectedLevels - level else selectedLevels + level }, label = { Text(level.name.take(1), fontSize = 10.sp) }, modifier = Modifier.height(24.dp).padding(horizontal = 2.dp))
                }
            }
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                LabelTitle("Display")
                FormatCheckbox("Time", showTimestamp, Color(0xFF4FC3F7)) { showTimestamp = it }
                FormatCheckbox("PID", showPid, Color(0xFFFFA726)) { showPid = it }
                FormatCheckbox("TID", showTid, Color(0xFFBA68C8)) { showTid = it }
                FormatCheckbox("Level", showLevel, Color(0xFF66BB6A)) { showLevel = it }
                FormatCheckbox("Package", showPackage, Color(0xFFAED581)) { showPackage = it }
                FormatCheckbox("Tag", showTag, Color(0xFFF06292)) { showTag = it }
            }

            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LabelTitle("Package")
                BoxWithConstraints(modifier = Modifier.weight(1f)) {
                    var showDropdown by remember { mutableStateOf(false) }
                    BasicTextField(
                        value = packageFilter,
                        onValueChange = { packageFilter = it },
                        modifier = Modifier.fillMaxWidth().height(28.dp).background(if (isDark) Color.DarkGray else Color.LightGray, MaterialTheme.shapes.small).padding(horizontal = 8.dp),
                        textStyle = TextStyle(fontSize = 12.sp, color = if (isDark) Color.White else Color.Black),
                        cursorBrush = SolidColor(if (isDark) Color.White else Color.Black),
                        singleLine = true,
                        decorationBox = { inner -> Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { inner() }; if (packageFilter.isNotEmpty() && !savedPackages.contains(packageFilter)) IconButton(onClick = { savedPackages = savedPackages + packageFilter }, Modifier.size(20.dp)) { Icon(Icons.Default.Add, null, Modifier.size(16.dp)) }; IconButton(onClick = { showDropdown = true }, Modifier.size(20.dp)) { Icon(Icons.Default.ArrowDropDown, null, Modifier.size(16.dp)) } } }
                    )
                    DropdownMenu(expanded = showDropdown, onDismissRequest = { showDropdown = false }, modifier = Modifier.width(maxWidth)) {
                        savedPackages.forEach { pkg -> DropdownMenuItem(text = { Row(verticalAlignment = Alignment.CenterVertically) { Text(pkg, Modifier.weight(1f), fontSize = 12.sp); IconButton(onClick = { savedPackages = savedPackages - pkg }, Modifier.size(24.dp)) { Icon(Icons.Default.Delete, null, tint = Color.Red, modifier = Modifier.size(14.dp)) } } }, onClick = { packageFilter = pkg; showDropdown = false }) }
                    }
                }
                Button(onClick = { scope.launch { repository.launchApp(packageFilter, selectedDeviceSerial) } }, modifier = Modifier.height(32.dp), contentPadding = PaddingValues(horizontal = 8.dp)) { Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(16.dp)) }
            }

            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LabelTitle("Tag")
                    BoxWithConstraints(modifier = Modifier.weight(1f)) {
                        var showDropdown by remember { mutableStateOf(false) }
                        BasicTextField(
                            value = tagFilter,
                            onValueChange = { tagFilter = it },
                            modifier = Modifier.fillMaxWidth().height(28.dp).background(if (isDark) Color.DarkGray else Color.LightGray, MaterialTheme.shapes.small).padding(horizontal = 8.dp),
                            textStyle = TextStyle(fontSize = 12.sp, color = if (isDark) Color.White else Color.Black),
                            cursorBrush = SolidColor(if (isDark) Color.White else Color.Black),
                            singleLine = true,
                            decorationBox = { inner -> Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { inner() }; if (tagFilter.isNotEmpty() && !savedTags.contains(tagFilter)) IconButton(onClick = { savedTags = savedTags + tagFilter }, Modifier.size(20.dp)) { Icon(Icons.Default.Add, null, Modifier.size(16.dp)) }; IconButton(onClick = { showDropdown = true }, Modifier.size(20.dp)) { Icon(Icons.Default.ArrowDropDown, null, Modifier.size(16.dp)) } } }
                        )
                        DropdownMenu(expanded = showDropdown, onDismissRequest = { showDropdown = false }, modifier = Modifier.width(maxWidth)) {
                            savedTags.forEach { t -> DropdownMenuItem(text = { Row(verticalAlignment = Alignment.CenterVertically) { Text(t, Modifier.weight(1f), fontSize = 12.sp); IconButton(onClick = { savedTags = savedTags - t }, Modifier.size(24.dp)) { Icon(Icons.Default.Delete, null, tint = Color.Red, modifier = Modifier.size(14.dp)) } } }, onClick = { tagFilter = t; showDropdown = false }) }
                        }
                    }
                }
                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LabelTitle("Filter")
                    BoxWithConstraints(modifier = Modifier.weight(1f)) {
                        var showDropdown by remember { mutableStateOf(false) }
                        BasicTextField(
                            value = includeMessageText,
                            onValueChange = { includeMessageText = it },
                            modifier = Modifier.fillMaxWidth().height(28.dp).background(if (isDark) Color.DarkGray else Color.LightGray, MaterialTheme.shapes.small).padding(horizontal = 8.dp),
                            textStyle = TextStyle(fontSize = 12.sp, color = if (isDark) Color.White else Color.Black),
                            cursorBrush = SolidColor(if (isDark) Color.White else Color.Black),
                            singleLine = true,
                            decorationBox = { inner -> Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { inner() }; if (includeMessageText.isNotEmpty() && !savedFilters.contains(includeMessageText)) IconButton(onClick = { savedFilters = savedFilters + includeMessageText }, Modifier.size(20.dp)) { Icon(Icons.Default.Add, null, Modifier.size(16.dp)) }; IconButton(onClick = { showDropdown = true }, Modifier.size(20.dp)) { Icon(Icons.Default.ArrowDropDown, null, Modifier.size(16.dp)) }; if (includeMessageText.isNotEmpty()) IconButton(onClick = { includeMessageText = "" }, Modifier.size(20.dp)) { Icon(Icons.Default.Clear, null, modifier = Modifier.size(16.dp)) } } }
                        )
                        DropdownMenu(expanded = showDropdown, onDismissRequest = { showDropdown = false }, modifier = Modifier.width(maxWidth)) {
                            savedFilters.forEach { f -> DropdownMenuItem(text = { Row(verticalAlignment = Alignment.CenterVertically) { Text(f, Modifier.weight(1f), fontSize = 12.sp); IconButton(onClick = { savedFilters = savedFilters - f }, Modifier.size(24.dp)) { Icon(Icons.Default.Delete, null, tint = Color.Red, modifier = Modifier.size(14.dp)) } } }, onClick = { includeMessageText = f; showDropdown = false }) }
                        }
                    }
                }
            }

            // --- Search Row ---
            Row(modifier = Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                    LabelTitle("Search")
                    BoxWithConstraints(modifier = Modifier.weight(1f)) {
                        var showDropdown by remember { mutableStateOf(false) }
                        BasicTextField(value = filterText, onValueChange = { filterText = it }, modifier = Modifier.fillMaxWidth().height(28.dp).background(if (isDark) Color.DarkGray else Color.LightGray, MaterialTheme.shapes.small).padding(horizontal = 8.dp).focusRequester(searchFocusRequester), textStyle = TextStyle(fontSize = 12.sp, color = if (isDark) Color.White else Color.Black), singleLine = true, decorationBox = { inner -> Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) { inner() }; if (filterText.isNotEmpty() && !savedSearches.contains(filterText)) IconButton(onClick = { savedSearches = savedSearches + filterText }, Modifier.size(20.dp)) { Icon(Icons.Default.Add, null, Modifier.size(16.dp)) }; IconButton(onClick = { showDropdown = true }, Modifier.size(20.dp)) { Icon(Icons.Default.ArrowDropDown, null, Modifier.size(16.dp)) }; if (searchMatches.isNotEmpty()) { Text("${(currentSearchMatchIndex + 1).coerceAtMost(searchMatches.size)}/${searchMatches.size}", fontSize = 10.sp, color = if (isDark) Color.White else Color.Black, modifier = Modifier.padding(end = 4.dp)); IconButton(onClick = { moveToSearchMatch(-1) }, Modifier.size(20.dp)) { Icon(Icons.Default.KeyboardArrowUp, null, modifier = Modifier.size(16.dp)) }; IconButton(onClick = { moveToSearchMatch(1) }, Modifier.size(20.dp)) { Icon(Icons.Default.KeyboardArrowDown, null, modifier = Modifier.size(16.dp)) } }; if (filterText.isNotEmpty()) IconButton(onClick = { filterText = "" }, Modifier.size(20.dp)) { Icon(Icons.Default.Clear, null, modifier = Modifier.size(16.dp)) } } })
                        DropdownMenu(expanded = showDropdown, onDismissRequest = { showDropdown = false }, modifier = Modifier.width(maxWidth)) {
                            savedSearches.forEach { s -> DropdownMenuItem(text = { Row(verticalAlignment = Alignment.CenterVertically) { Text(s, Modifier.weight(1f), fontSize = 12.sp); IconButton(onClick = { savedSearches = savedSearches - s }, Modifier.size(24.dp)) { Icon(Icons.Default.Delete, null, tint = Color.Gray, modifier = Modifier.size(14.dp)) } } }, onClick = { filterText = s; showDropdown = false }) }
                        }
                    }
                    Checkbox(checked = isRegex, onCheckedChange = { isRegex = it }, Modifier.size(24.dp)); Text("Regex", fontSize = 11.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Logs: ${displayLogs.size}/${allLogs.size}", fontSize = 11.sp, color = Color.Gray, modifier = Modifier.padding(horizontal = 8.dp))
                }
            }

            // --- Main Area ---
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth()
                    .focusRequester(listFocusRequester)
                    .focusable()
                    // Alt(Option)+drag selects a rectangle of text instead of running lines. Runs in
                    // the Initial pass and consumes the press, which keeps SelectionContainer from
                    // starting its own selection underneath.
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull() ?: continue
                                when (event.type) {
                                    PointerEventType.Press -> if (event.buttons.isPrimaryPressed) {
                                        if (event.keyboardModifiers.isAltPressed && !isNotepadMode) {
                                            val point = blockHitTest(change.position)
                                            blockAnchor = point; blockFocus = point
                                            blockDragPosition = change.position
                                            selectionEpoch++
                                            change.consume()
                                            runCatching { listFocusRequester.requestFocus() }
                                        } else if (blockAnchor != null) {
                                            clearBlockSelection()
                                        }
                                    }
                                    PointerEventType.Move -> if (blockDragPosition != null) {
                                        blockDragPosition = change.position
                                        blockHitTest(change.position)?.let { blockFocus = it }
                                        change.consume()
                                    }
                                    PointerEventType.Release -> if (blockDragPosition != null && !event.buttons.isPrimaryPressed) {
                                        blockDragPosition = null
                                        change.consume()
                                    }
                                }
                            }
                        }
                    }
                    .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val primaryPressed = event.buttons.isPrimaryPressed
                            // Plain hover fires a Move event every few ms. Counting those as
                            // "user is busy" would hold the log view frozen forever, so only
                            // real interaction (press, drag, release, wheel) arms the pause.
                            if (primaryPressed ||
                                event.type == PointerEventType.Press ||
                                event.type == PointerEventType.Release ||
                                event.type == PointerEventType.Scroll
                            ) {
                                lastInteractionTime = java.lang.System.currentTimeMillis()
                            }
                            isMousePressed = primaryPressed
                            // Drag a selection to the top or bottom edge and the list keeps
                            // scrolling. Only the target speed is set here - the frame loop does
                            // the scrolling, so the speed no longer depends on how often the
                            // mouse happens to report a position.
                            val dragPosition = event.changes.firstOrNull()?.position
                            edgeScrollVelocity = if (primaryPressed && !isNotepadMode && dragPosition != null) {
                                val zone = EDGE_SCROLL_ZONE.toPx()
                                val viewHeight = size.height.toFloat()
                                val belowBottom = dragPosition.y - (viewHeight - zone)
                                val aboveTop = zone - dragPosition.y
                                when {
                                    // Past the edge entirely (y outside the box) pins to full speed.
                                    belowBottom > 0f -> edgeScrollSpeed(belowBottom / zone)
                                    aboveTop > 0f -> -edgeScrollSpeed(aboveTop / zone)
                                    else -> 0f
                                }
                            } else 0f
                        }
                    }
                }
            ) {
                if (isNotepadMode) {
                    Surface(
                        modifier = Modifier.fillMaxSize().background(if (isDark) Color(0xFF0F0F0F) else Color(0xFFFFFFFF)),
                        color = if (isDark) Color(0xFF1E1E1E) else Color(0xFFFFFFF0)
                    ) {
                        BasicTextField(
                            value = notepadTextValue,
                            onValueChange = { notepadTextValue = it },
                            modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(notepadScrollState),
                            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = fontSize.sp, color = if (isDark) Color.White else Color.Black),
                            cursorBrush = SolidColor(if (isDark) Color.White else Color.Black),
                            readOnly = true
                        )
                    }
                } else {
                    key(selectionEpoch) { SelectionContainer {
                        LazyColumn(
                            state = listState, 
                            modifier = Modifier.fillMaxSize().background(if (isDark) Color(0xFF0F0F0F) else Color(0xFFFFFFFF)),
                            contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp)
                        ) {
                            itemsIndexed(displayLogs, key = { _, it -> it.id }) { index, entry ->
                                val rect = blockRect
                                val blockRanges = if (rect == null) emptyList() else blockRangesOf(index, entry, rect)
                                LogEntryRow(entry, showTimestamp, showPid, showTid, showLevel, showTag, showPackage, fontSize, filterText, false, includeMessageText, blockRanges)
                            }
                        }
                    } }
                    if (!autoScroll && displayLogs.isNotEmpty()) { 
                        Button(
                            onClick = { autoScroll = true; scope.launch { listState.scrollToItem(displayLogs.size - 1) } }, 
                            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).padding(bottom = 8.dp)
                        ) { 
                            Text("↓ Scroll to Bottom", fontSize = 12.sp) 
                        } 
                    }
                }
            }

            // --- Bottom Action Bar ---
            Surface(
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(0.5.dp, Color.LightGray.copy(alpha = 0.3f))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Left: Display Mode Switcher
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SingleChoiceSegmentedButtonRow {
                            SegmentedButton(
                                selected = !isNotepadMode,
                                onClick = { isNotepadMode = false },
                                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                                modifier = Modifier.height(30.dp),
                                icon = { Icon(Icons.Default.List, null, modifier = Modifier.size(16.dp)) }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text("List", fontSize = 11.sp, lineHeight = 11.sp)
                                }
                            }
                            SegmentedButton(
                                selected = isNotepadMode,
                                onClick = { 
                                    val content = generateAnnotatedText(displayLogs)
                                    notepadTextValue = TextFieldValue(
                                        annotatedString = content,
                                        selection = TextRange(content.length)
                                    )
                                    isNotepadMode = true 
                                    scope.launch {
                                        delay(100.milliseconds)
                                        notepadScrollState.scrollTo(notepadScrollState.maxValue)
                                    }
                                },
                                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                                modifier = Modifier.height(30.dp),
                                icon = { Icon(Icons.Default.EditNote, null, modifier = Modifier.size(18.dp)) }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text("Notepad", fontSize = 11.sp, lineHeight = 11.sp)
                                }
                            }
                        }
                    }

                    // Right: Actions
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Pause / Resume
                        OutlinedButton(
                            onClick = { isPaused = !isPaused },
                            modifier = Modifier.height(32.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            shape = MaterialTheme.shapes.small
                        ) {
                            Icon(if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause, null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isPaused) "Resume" else "Pause", fontSize = 11.sp)
                        }

                        // Quick Save
                        Button(
                            onClick = { 
                                try {
                                    val dir = File(System.getProperty("user.home"), "Documents/Logcat")
                                    if (!dir.exists()) dir.mkdirs()
                                    val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                                    val file = File(dir, "logcat_$timestamp.txt")
                                    file.writeText(buildLogsRawText(displayLogs))
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Saved to: ${file.name}")
                                    }
                                } catch (e: Exception) {
                                    scope.launch { snackbarHostState.showSnackbar("Save failed: ${e.message}") }
                                }
                            },
                            modifier = Modifier.height(32.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            shape = MaterialTheme.shapes.small,
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                        ) {
                            Icon(Icons.Default.Save, null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save", fontSize = 11.sp)
                        }

                        // History
                        OutlinedButton(
                            onClick = { showHistoryDialog = true },
                            modifier = Modifier.height(32.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            shape = MaterialTheme.shapes.small
                        ) {
                            Icon(Icons.Default.History, null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("History", fontSize = 11.sp)
                        }

                        // View Dialog
                        OutlinedButton(
                            onClick = { selectedDetailLog = displayLogs.toList() },
                            modifier = Modifier.height(32.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            shape = MaterialTheme.shapes.small
                        ) {
                            Icon(Icons.Default.OpenInNew, null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open Full View", fontSize = 11.sp)
                        }

                        // Clear
                        Button(
                            onClick = { 
                                resetLogBuffers()
                                notepadTextValue = TextFieldValue("")
                            },
                            modifier = Modifier.height(32.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.8f)),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            shape = MaterialTheme.shapes.small
                        ) {
                            Icon(Icons.Default.DeleteSweep, null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Clear Logs", fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
    
    if (showSettingsDialog) AdbSettingsDialog(currentPath = adbPath, excludedTags = excludedTags, onDismiss = { showSettingsDialog = false }, onSave = { newPath, newTags -> onAdbPathChange(newPath); excludedTags = newTags; showSettingsDialog = false })
    
    if (showHistoryDialog) {
        LogHistoryDialog(
            onDismiss = { showHistoryDialog = false },
            onFileSelected = { fileContent: String ->
                // LogDetailDialog renders a List<LogEntry>, so the whole file is shown as one synthetic entry.
                showHistoryDialog = false
                selectedDetailLog = listOf(LogEntry(0, "", 0, 0, LogLevel.INFO, "History File", fileContent, null))
            }
        )
    }

    selectedDetailLog?.let { logs ->
        LogDetailDialog(
            entries = logs,
            showTimestamp = showTimestamp,
            showPid = showPid,
            showTid = showTid,
            showLevel = showLevel,
            showTag = showTag,
            showPackage = showPackage,
            onDismiss = { selectedDetailLog = null }
        )
    }
}

/** How far from the top/bottom edge a drag starts pulling the log list along. */
private val EDGE_SCROLL_ZONE = 48.dp
private const val EDGE_SCROLL_MIN_SPEED = 200f  // px/s at the inner boundary of the zone
private const val EDGE_SCROLL_MAX_SPEED = 2500f // px/s at the edge and beyond

/**
 * Ramps auto-scroll speed by how deep into the edge zone the drag is. Squared so the slow end is
 * wide enough to place a selection boundary precisely, while the very edge still travels fast.
 */
private fun edgeScrollSpeed(depth: Float): Float {
    val t = depth.coerceIn(0f, 1f)
    return EDGE_SCROLL_MIN_SPEED + (EDGE_SCROLL_MAX_SPEED - EDGE_SCROLL_MIN_SPEED) * t * t
}

/** One end of a block selection: a row (by entry id), a y inside that row, and an x in the log area. */
private data class BlockPoint(val id: Long, val y: Float, val x: Float)

/** A block selection resolved against the current list: rows top..bottom, x range left..right. */
private data class BlockRect(
    val topIndex: Int,
    val topY: Float,
    val bottomIndex: Int,
    val bottomY: Float,
    val left: Float,
    val right: Float
)
