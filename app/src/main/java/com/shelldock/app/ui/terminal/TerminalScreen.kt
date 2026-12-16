@file:OptIn(ExperimentalMaterial3Api::class)

package com.shelldock.app.ui.terminal

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.shelldock.app.data.Graph
import com.shelldock.app.ssh.SshConnector
import com.shelldock.app.term.SessionManager
import com.shelldock.app.term.SessionStatus
import com.shelldock.app.term.TermColors
import com.shelldock.app.term.TerminalSession
import com.shelldock.app.term.TerminalSnapshot
import com.shelldock.app.ui.home.StatusDot
import com.shelldock.app.ui.theme.Palette
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.concurrent.thread

private const val SENTINEL = " "

@Composable
fun TerminalScreen(hostId: String, onBack: () -> Unit, onFiles: (String) -> Unit) {
    val host = remember(hostId) { Graph.repo.get(hostId) }
    if (host == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val session = remember(hostId) { SessionManager.get(hostId) ?: SessionManager.open(host) }

    val live by session.snapshot.collectAsState()
    val status by session.status.collectAsState()
    val fontSize by Graph.repo.fontSize.collectAsState()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }

    var ctrl by remember { mutableStateOf(false) }
    var alt by remember { mutableStateOf(false) }
    var lineMode by rememberSaveable { mutableStateOf(false) }
    var selection by remember { mutableStateOf<Set<Int>?>(null) }
    var anchor by remember { mutableStateOf(-1) }
    var frozen by remember { mutableStateOf<TerminalSnapshot?>(null) }
    var textDialog by remember { mutableStateOf<String?>(null) }
    var showSnippets by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }

    val shown = frozen ?: live

    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    fun exitSelection() {
        selection = null; frozen = null; anchor = -1
    }

    fun startSelection(index: Int?) {
        frozen = live
        selection = if (index != null) setOf(index) else emptySet()
        anchor = index ?: -1
    }

    fun copyText(text: String, what: String) {
        clipboard.setText(AnnotatedString(text))
        toast("Скопировано: $what")
    }

    fun copyLines(indices: Collection<Int>) {
        val text = indices.sorted()
            .mapNotNull { shown.lines.getOrNull(it)?.text?.trimEnd() }
            .joinToString("\n")
        copyText(text, "${indices.size} стр.")
    }

    /** Ввод обычного текста с учётом модификаторов CTRL / ALT. */
    fun typeText(raw: String) {
        if (raw.isEmpty()) return
        var t = raw.replace("\r\n", "\r").replace('\n', '\r')
        if (ctrl) {
            val code = ctrlCode(t[0])
            t = (code?.toString() ?: t[0].toString()) + t.substring(1)
            ctrl = false
        }
        if (alt) {
            t = "\u001b" + t
            alt = false
        }
        session.send(t)
    }

    fun sendKey(seq: String) {
        session.send(if (alt) "\u001b$seq" else seq)
        alt = false; ctrl = false
    }

    fun arrow(c: Char) = sendKey(if (session.emulator.applicationCursorKeys) "\u001bO$c" else "\u001b[$c")

    fun focusInput() {
        focusRequester.requestFocus()
        keyboard?.show()
    }

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            val text = live.plainText()
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
            }.onSuccess { toast("Вывод сохранён") }.onFailure { toast("Ошибка: ${it.message}") }
        }
    }

    Scaffold(
        topBar = {
            val sel = selection
            if (sel != null) {
                TopAppBar(
                    title = { Text(if (sel.isEmpty()) "Нажмите на строки" else "Выбрано: ${sel.size}") },
                    navigationIcon = { IconButton(onClick = { exitSelection() }) { Icon(Icons.Filled.Close, "Отмена") } },
                    actions = {
                        IconButton(onClick = { selection = shown.lines.indices.toSet() }) {
                            Icon(Icons.Filled.SelectAll, "Выбрать всё")
                        }
                        IconButton(
                            onClick = { copyLines(sel); exitSelection() },
                            enabled = sel.isNotEmpty(),
                        ) { Icon(Icons.Filled.ContentCopy, "Копировать") }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                    ),
                )
            } else {
                TopAppBar(
                    title = {
                        Column {
                            Text(host.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StatusDot(status)
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    when (val s = status) {
                                        SessionStatus.Connected -> host.subtitle
                                        SessionStatus.Connecting -> "Подключение…"
                                        is SessionStatus.Closed -> s.message ?: "Отключено"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    },
                    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
                    actions = {
                        IconButton(onClick = { startSelection(null) }) { Icon(Icons.Filled.ContentCopy, "Выбрать строки") }
                        IconButton(onClick = { showSnippets = true }) { Icon(Icons.Filled.Bookmark, "Команды") }
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Меню") }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                MenuItem("Выделить текст", Icons.Filled.TextFields) {
                                    menu = false
                                    val lines = live.lines
                                    textDialog = TerminalSnapshot(lines.takeLast(1500), -1, 0).plainText()
                                }
                                MenuItem("Копировать экран", Icons.Filled.ContentCopy) {
                                    menu = false
                                    val n = live.lines.size
                                    copyText(live.plainText(maxOf(0, n - session.emulator.rows)), "экран")
                                }
                                MenuItem("Вставить", Icons.Filled.ContentPaste) {
                                    menu = false
                                    clipboard.getText()?.text?.let { session.paste(it) }
                                }
                                MenuItem("Сохранить вывод в файл", Icons.Filled.Save) {
                                    menu = false
                                    saveLauncher.launch("${host.title}-terminal.txt")
                                }
                                HorizontalDivider()
                                MenuItem(if (lineMode) "Ввод: посимвольно" else "Ввод: построчно", Icons.Filled.Keyboard) {
                                    menu = false; lineMode = !lineMode
                                }
                                MenuItem("Крупнее", Icons.Filled.ZoomIn) { Graph.repo.setFontSize(fontSize + 1f) }
                                MenuItem("Мельче", Icons.Filled.ZoomOut) { Graph.repo.setFontSize(fontSize - 1f) }
                                MenuItem("Очистить историю", Icons.Filled.DeleteSweep) {
                                    menu = false
                                    session.clearScrollback()
                                    session.send("\u000c")
                                }
                                MenuItem("Файлы (SFTP)", Icons.Filled.Folder) {
                                    menu = false; onFiles(host.id)
                                }
                                HorizontalDivider()
                                MenuItem("Переподключить", Icons.Filled.Sync) {
                                    menu = false
                                    if (status is SessionStatus.Closed) session.connect()
                                    else {
                                        session.disconnect()
                                        toast("Отключено, нажмите ещё раз для подключения")
                                    }
                                }
                                MenuItem("Закрыть сессию", Icons.Filled.PowerSettingsNew, danger = true) {
                                    menu = false
                                    SessionManager.close(host.id)
                                    onBack()
                                }
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                )
            }
        },
        containerColor = TermColors.Bg,
    ) { pad ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad)
                .consumeWindowInsets(pad)
                .imePadding(),
        ) {
            if (status == SessionStatus.Connecting) {
                LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                TerminalView(
                    snapshot = shown,
                    fontSize = fontSize,
                    selection = selection,
                    onTap = { i ->
                        val sel = selection
                        if (sel != null) {
                            selection = if (i in sel) sel - i else sel + i
                            anchor = i
                        } else {
                            focusInput()
                        }
                    },
                    onLongPress = { i ->
                        val sel = selection
                        if (sel == null) {
                            startSelection(i)
                        } else if (anchor >= 0) {
                            // Долгое нажатие в режиме выделения — выделить диапазон
                            val range = if (anchor <= i) anchor..i else i..anchor
                            selection = sel + range
                            anchor = i
                        } else {
                            selection = sel + i; anchor = i
                        }
                    },
                    onResize = { c, r -> session.resize(c, r) },
                )
                val st = status
                if (st is SessionStatus.Closed && selection == null) {
                    DisconnectedCard(
                        message = st.message,
                        onReconnect = { session.connect() },
                        onForgetKey = if (SshConnector.isHostKeyChanged(st.message)) {
                            {
                                thread { SshConnector.forgetHostKey(host) }
                                toast("Ключ хоста сброшен")
                            }
                        } else null,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp),
                    )
                }
            }
            if (selection == null) {
                ExtraKeys(
                    ctrl = ctrl,
                    alt = alt,
                    onCtrl = { ctrl = !ctrl },
                    onAlt = { alt = !alt },
                    onSeq = { sendKey(it) },
                    onChar = { typeText(it) },
                    onArrow = { arrow(it) },
                    onPaste = { clipboard.getText()?.text?.let { session.paste(it) } },
                )
                InputBar(
                    lineMode = lineMode,
                    focusRequester = focusRequester,
                    onType = { typeText(it) },
                    onBackspace = { n -> session.send("\u007f".repeat(n)) },
                    onEnter = { sendKey("\r") },
                    onLine = { line -> session.send(line + "\r") },
                    onArrow = { arrow(it) },
                    onSeq = { sendKey(it) },
                )
            } else {
                SelectionHint()
            }
        }
    }

    if (showSnippets) {
        SnippetsDialog(
            onDismiss = { showSnippets = false },
            onRun = { cmd, enter ->
                showSnippets = false
                session.send(if (enter) cmd + "\r" else cmd)
            },
        )
    }

    textDialog?.let { text ->
        TextSelectDialog(
            text = text,
            fontSize = fontSize,
            onDismiss = { textDialog = null },
            onCopyAll = { copyText(text, "весь текст") },
        )
    }
}

private fun ctrlCode(c: Char): Char? = when (c) {
    in 'a'..'z' -> (c - 'a' + 1).toChar()
    in 'A'..'Z' -> (c - 'A' + 1).toChar()
    '@', ' ', '2' -> 0.toChar()
    '[', '3' -> 27.toChar()
    '\\', '4' -> 28.toChar()
    ']', '5' -> 29.toChar()
    '^', '6' -> 30.toChar()
    '_', '7', '-' -> 31.toChar()
    '?', '8' -> 127.toChar()
    else -> null
}

@Composable
private fun MenuItem(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    DropdownMenuItem(
        text = { Text(text, color = color) },
        leadingIcon = { Icon(icon, null, tint = color) },
        onClick = onClick,
    )
}

// ===================== Вывод терминала =====================

@Composable
private fun TerminalView(
    snapshot: TerminalSnapshot,
    fontSize: Float,
    selection: Set<Int>?,
    onTap: (Int) -> Unit,
    onLongPress: (Int) -> Unit,
    onResize: (Int, Int) -> Unit,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val style = remember(fontSize) {
        TextStyle(
            fontFamily = FontFamily.Monospace,
            fontSize = fontSize.sp,
            lineHeight = (fontSize * 1.25f).sp,
            color = TermColors.Fg,
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        )
    }
    val cell = remember(style, density) {
        val r = measurer.measure("MMMMMMMMMM", style)
        Size(r.size.width / 10f, r.size.height.toFloat())
    }
    val tap by rememberUpdatedState(onTap)
    val longPress by rememberUpdatedState(onLongPress)
    val selectionColor = Palette.Primary.copy(alpha = 0.28f)

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(TermColors.Bg)
            .padding(horizontal = 4.dp),
    ) {
        val cols = maxOf(10, (constraints.maxWidth / cell.width).toInt())
        val rows = maxOf(4, (constraints.maxHeight / cell.height).toInt())
        LaunchedEffect(cols, rows) { onResize(cols, rows) }

        val listState = rememberLazyListState()
        var follow by remember { mutableStateOf(true) }
        LaunchedEffect(listState) {
            snapshotFlow { listState.canScrollForward }.collect { if (!it) follow = true }
        }
        LaunchedEffect(listState) {
            listState.interactionSource.interactions.collect {
                when (it) {
                    is DragInteraction.Start -> follow = false
                    is DragInteraction.Stop, is DragInteraction.Cancel -> follow = !listState.canScrollForward
                }
            }
        }
        val total = snapshot.lines.size
        LaunchedEffect(snapshot, follow) {
            if (follow && total > 0) listState.scrollToItem(total - 1)
        }

        val rowHeight = with(density) { cell.height.toDp() }
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            items(count = total) { i ->
                val line = snapshot.lines[i]
                val text = if (i == snapshot.cursorLine && selection == null) withCursor(line, snapshot.cursorCol) else line
                val selected = selection?.contains(i) == true
                Text(
                    text = text,
                    style = style,
                    softWrap = false,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(rowHeight)
                        .background(if (selected) selectionColor else Color.Transparent)
                        .pointerInput(i) {
                            detectTapGestures(
                                onTap = { tap(i) },
                                onLongPress = { longPress(i) },
                            )
                        },
                )
            }
        }

        if (!follow && selection == null) {
            SmallFloatingActionButton(
                onClick = { follow = true },
                modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            ) { Icon(Icons.Filled.KeyboardArrowDown, "Вниз") }
        }
    }
}

private fun withCursor(line: AnnotatedString, col: Int): AnnotatedString {
    if (col < 0 || col >= line.length) return line
    return AnnotatedString.Builder(line).apply {
        addStyle(SpanStyle(background = TermColors.Cursor, color = TermColors.Bg), col, col + 1)
    }.toAnnotatedString()
}

@Composable
private fun DisconnectedCard(
    message: String?,
    onReconnect: () -> Unit,
    onForgetKey: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 4.dp,
        shadowElevation = 8.dp,
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("Нет соединения", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            if (!message.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onReconnect) {
                    Icon(Icons.Filled.Sync, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Переподключить")
                }
                if (onForgetKey != null) {
                    OutlinedButton(onClick = onForgetKey) { Text("Сбросить ключ") }
                }
            }
        }
    }
}

@Composable
private fun SelectionHint() {
    Text(
        "Нажатие — выбрать строку · долгое нажатие — выбрать диапазон",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(14.dp),
    )
}

// ===================== Ввод =====================

@Composable
private fun ExtraKeys(
    ctrl: Boolean,
    alt: Boolean,
    onCtrl: () -> Unit,
    onAlt: () -> Unit,
    onSeq: (String) -> Unit,
    onChar: (String) -> Unit,
    onArrow: (Char) -> Unit,
    onPaste: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        TermKey("ESC") { onSeq("\u001b") }
        TermKey("TAB") { onSeq("\t") }
        TermKey("CTRL", active = ctrl, repeat = false) { onCtrl() }
        TermKey("ALT", active = alt, repeat = false) { onAlt() }
        TermKey("←", repeat = true) { onArrow('D') }
        TermKey("↑", repeat = true) { onArrow('A') }
        TermKey("↓", repeat = true) { onArrow('B') }
        TermKey("→", repeat = true) { onArrow('C') }
        TermKey("^C") { onSeq("\u0003") }
        TermKey("^D") { onSeq("\u0004") }
        TermKey("^Z") { onSeq("\u001a") }
        TermKey("^L") { onSeq("\u000c") }
        TermKey("HOME") { onSeq("\u001b[H") }
        TermKey("END") { onSeq("\u001b[F") }
        TermKey("PGUP", repeat = true) { onSeq("\u001b[5~") }
        TermKey("PGDN", repeat = true) { onSeq("\u001b[6~") }
        for (ch in listOf("|", "/", "-", "~", "&", ">", "*", "$", "\"", "'")) {
            TermKey(ch) { onChar(ch) }
        }
        TermKey("⌫", repeat = true) { onSeq("\u007f") }
        TermKey("DEL", repeat = true) { onSeq("\u001b[3~") }
        for (n in 1..12) {
            TermKey("F$n") { onSeq(functionKey(n)) }
        }
        TermKey("📋") { onPaste() }
    }
}

private fun functionKey(n: Int): String = when (n) {
    1 -> "\u001bOP"
    2 -> "\u001bOQ"
    3 -> "\u001bOR"
    4 -> "\u001bOS"
    5 -> "\u001b[15~"
    6 -> "\u001b[17~"
    7 -> "\u001b[18~"
    8 -> "\u001b[19~"
    9 -> "\u001b[20~"
    10 -> "\u001b[21~"
    11 -> "\u001b[23~"
    else -> "\u001b[24~"
}

@Composable
private fun TermKey(
    label: String,
    active: Boolean = false,
    repeat: Boolean = false,
    onPress: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val press by rememberUpdatedState(onPress)
    var pressed by remember { mutableStateOf(false) }
    val bg = when {
        active -> MaterialTheme.colorScheme.primary
        pressed -> MaterialTheme.colorScheme.surfaceContainerHighest
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val fg = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Box(
        Modifier
            .heightIn(min = 38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .pointerInput(repeat) {
                awaitEachGesture {
                    awaitFirstDown()
                    pressed = true
                    var fired = false
                    // Удержание клавиши с автоповтором (стрелки, PgUp/PgDn, ⌫)
                    val job: Job? = if (repeat) scope.launch {
                        delay(420)
                        fired = true
                        while (true) {
                            press(); delay(55)
                        }
                    } else null
                    // Срабатываем по отпусканию, чтобы прокрутка ряда не нажимала клавиши
                    val up = waitForUpOrCancellation()
                    job?.cancel()
                    pressed = false
                    if (up != null && !fired) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        press()
                    }
                }
            }
            .padding(horizontal = 13.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = fg, fontFamily = FontFamily.Monospace, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun InputBar(
    lineMode: Boolean,
    focusRequester: FocusRequester,
    onType: (String) -> Unit,
    onBackspace: (Int) -> Unit,
    onEnter: () -> Unit,
    onLine: (String) -> Unit,
    onArrow: (Char) -> Unit,
    onSeq: (String) -> Unit,
) {
    var direct by remember { mutableStateOf(TextFieldValue(SENTINEL, TextRange(SENTINEL.length))) }
    var line by rememberSaveable { mutableStateOf("") }
    val history = remember { mutableListOf<String>() }
    var historyPos by remember { mutableStateOf(-1) }

    val hardwareKeys = Modifier.onPreviewKeyEvent { ev ->
        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when {
            ev.key == Key.Enter || ev.key == Key.NumPadEnter -> {
                if (lineMode) {
                    onLine(line); if (line.isNotBlank()) history.add(line); line = ""; historyPos = -1
                } else onEnter()
                true
            }
            lineMode -> false
            ev.key == Key.DirectionUp -> { onArrow('A'); true }
            ev.key == Key.DirectionDown -> { onArrow('B'); true }
            ev.key == Key.DirectionLeft -> { onArrow('D'); true }
            ev.key == Key.DirectionRight -> { onArrow('C'); true }
            ev.key == Key.Escape -> { onSeq("\u001b"); true }
            ev.key == Key.Tab -> { onSeq("\t"); true }
            ev.key == Key.MoveHome -> { onSeq("\u001b[H"); true }
            ev.key == Key.MoveEnd -> { onSeq("\u001b[F"); true }
            ev.key == Key.PageUp -> { onSeq("\u001b[5~"); true }
            ev.key == Key.PageDown -> { onSeq("\u001b[6~"); true }
            ev.key == Key.ForwardDel -> { onSeq("\u001b[3~"); true }
            ev.isCtrlPressed -> {
                val ch = ev.utf16CodePoint.toChar()
                val code = ctrlCode(ch)
                if (code != null) {
                    onSeq(code.toString()); true
                } else false
            }
            else -> false
        }
    }

    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(start = 8.dp, end = 6.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fieldModifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 14.dp, vertical = 12.dp)
        val inputModifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .then(hardwareKeys)
        val textStyle = TextStyle(
            fontFamily = FontFamily.Monospace,
            fontSize = 15.sp,
            color = MaterialTheme.colorScheme.onSurface,
        )

        if (lineMode) {
            Box(fieldModifier) {
                if (line.isEmpty()) {
                    Text("Команда… (Enter — отправить)", style = textStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                }
                BasicTextField(
                    value = line,
                    onValueChange = { line = it },
                    singleLine = true,
                    textStyle = textStyle,
                    cursorBrush = SolidColor(Palette.Accent),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Send,
                    ),
                    keyboardActions = KeyboardActions(onSend = {
                        onLine(line); if (line.isNotBlank()) history.add(line); line = ""; historyPos = -1
                    }),
                    modifier = inputModifier,
                )
            }
            IconButton(onClick = {
                if (history.isNotEmpty()) {
                    historyPos = if (historyPos <= 0) history.lastIndex else historyPos - 1
                    line = history[historyPos]
                }
            }) { Text("↑", fontSize = 18.sp) }
            FilledIconButton(
                onClick = { onLine(line); if (line.isNotBlank()) history.add(line); line = ""; historyPos = -1 },
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Palette.Accent),
            ) { Icon(Icons.AutoMirrored.Filled.Send, "Отправить", tint = Palette.Bg) }
        } else {
            Box(fieldModifier) {
                BasicTextField(
                    value = direct,
                    onValueChange = { nv ->
                        val prev = direct.text
                        val now = nv.text
                        var p = 0
                        while (p < prev.length && p < now.length && prev[p] == now[p]) p++
                        val removed = prev.length - p
                        val added = now.substring(p)
                        if (removed > 0) onBackspace(removed)
                        if (added.isNotEmpty()) onType(added)
                        direct = if (now.length < SENTINEL.length || !now.startsWith(SENTINEL) ||
                            now.length > 40 || added.contains('\n')
                        ) {
                            TextFieldValue(SENTINEL, TextRange(SENTINEL.length))
                        } else nv
                    },
                    singleLine = true,
                    textStyle = textStyle,
                    cursorBrush = SolidColor(Palette.Accent),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Send,
                    ),
                    keyboardActions = KeyboardActions(onSend = {
                        onEnter()
                        direct = TextFieldValue(SENTINEL, TextRange(SENTINEL.length))
                    }),
                    modifier = inputModifier,
                )
                if (direct.text == SENTINEL) {
                    Text(
                        "  ввод сразу в терминал",
                        style = textStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            FilledIconButton(
                onClick = {
                    onEnter()
                    direct = TextFieldValue(SENTINEL, TextRange(SENTINEL.length))
                },
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Palette.Accent),
            ) { Icon(Icons.AutoMirrored.Filled.KeyboardReturn, "Enter", tint = Palette.Bg) }
        }
    }
}

// ===================== Диалоги =====================

@Composable
private fun TextSelectDialog(text: String, fontSize: Float, onDismiss: () -> Unit, onCopyAll: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text("Выделение текста")
                            Text(
                                "Долгое нажатие — выделить, затем «Копировать»",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "Закрыть") } },
                    actions = { TextButton(onClick = { onCopyAll(); onDismiss() }) { Text("Копировать всё") } },
                )
                val vScroll = rememberScrollState()
                LaunchedEffect(Unit) { vScroll.scrollTo(vScroll.maxValue) }
                SelectionContainer(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(TermColors.Bg)
                        .verticalScroll(vScroll)
                        .horizontalScroll(rememberScrollState())
                        .padding(10.dp),
                ) {
                    Text(
                        text,
                        fontFamily = FontFamily.Monospace,
                        fontSize = fontSize.sp,
                        lineHeight = (fontSize * 1.3f).sp,
                        color = TermColors.Fg,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun SnippetsDialog(onDismiss: () -> Unit, onRun: (String, Boolean) -> Unit) {
    val snippets by Graph.repo.snippets.collectAsState()
    var newCmd by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Сохранённые команды") },
        text = {
            Column {
                LazyColumn(Modifier.heightIn(max = 340.dp)) {
                    items(snippets, key = { it }) { cmd ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onRun(cmd, true) }
                                .padding(start = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                cmd,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { onRun(cmd, false) }) {
                                Icon(Icons.Filled.Edit, "Вставить без Enter", Modifier.size(18.dp))
                            }
                            IconButton(onClick = { Graph.repo.removeSnippet(cmd) }) {
                                Icon(Icons.Filled.Delete, "Удалить", Modifier.size(18.dp))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = newCmd,
                    onValueChange = { newCmd = it },
                    placeholder = { Text("Новая команда") },
                    singleLine = true,
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace),
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii),
                    trailingIcon = {
                        IconButton(
                            onClick = { Graph.repo.addSnippet(newCmd); newCmd = "" },
                            enabled = newCmd.isNotBlank(),
                        ) { Icon(Icons.Filled.Add, "Добавить") }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } },
    )
}
