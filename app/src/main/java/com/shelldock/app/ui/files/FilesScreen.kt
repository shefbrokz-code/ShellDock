@file:OptIn(ExperimentalMaterial3Api::class)

package com.shelldock.app.ui.files

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shelldock.app.fs.RemoteFile
import com.shelldock.app.term.SessionManager
import com.shelldock.app.term.TermColors
import com.shelldock.app.ui.theme.Palette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun FilesScreen(hostId: String, onBack: () -> Unit, onTerminal: (String) -> Unit) {
    val app = LocalContext.current.applicationContext as Application
    val vm: FilesViewModel = viewModel(key = "files-$hostId") { FilesViewModel(app, hostId) }
    val st by vm.state.collectAsState()
    val host = vm.host
    val clipboard = LocalClipboardManager.current

    var sheetFor by remember { mutableStateOf<RemoteFile?>(null) }
    var renameFor by remember { mutableStateOf<RemoteFile?>(null) }
    var deleteFor by remember { mutableStateOf<RemoteFile?>(null) }
    var showMkdir by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var pendingDownload by remember { mutableStateOf<RemoteFile?>(null) }
    val snackbar = remember { SnackbarHostState() }

    val downloadLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val f = pendingDownload
        pendingDownload = null
        if (uri != null && f != null) vm.download(f, uri)
    }
    val uploadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        vm.upload(uris)
    }

    LaunchedEffect(st.message) {
        st.message?.let {
            vm.consumeMessage()
            snackbar.showSnackbar(it)
        }
    }

    BackHandler(enabled = vm.canGoUp()) { vm.up() }

    val visible = remember(st.entries, st.showHidden) {
        if (st.showHidden) st.entries else st.entries.filterNot { it.name.startsWith(".") }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(host?.title ?: "Файлы", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${host?.protocol?.label ?: ""} · ${host?.address ?: ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
                actions = {
                    if (host?.isSsh == true) {
                        IconButton(onClick = {
                            SessionManager.open(host)
                            onTerminal(host.id)
                        }) { Icon(Icons.Filled.Terminal, "Терминал") }
                    }
                    IconButton(onClick = { vm.refresh() }) { Icon(Icons.Filled.Refresh, "Обновить") }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Меню") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text(if (st.showHidden) "Скрыть скрытые файлы" else "Показать скрытые файлы") },
                                leadingIcon = {
                                    Icon(if (st.showHidden) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, null)
                                },
                                onClick = { menu = false; vm.toggleHidden() },
                            )
                            DropdownMenuItem(
                                text = { Text("Новая папка") },
                                leadingIcon = { Icon(Icons.Filled.CreateNewFolder, null) },
                                onClick = { menu = false; showMkdir = true },
                            )
                            DropdownMenuItem(
                                text = { Text("Копировать путь") },
                                leadingIcon = { Icon(Icons.Filled.ContentCopy, null) },
                                onClick = { menu = false; clipboard.setText(AnnotatedString(st.path)) },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SmallFloatingActionButton(
                    onClick = { showMkdir = true },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                ) { Icon(Icons.Filled.CreateNewFolder, "Новая папка") }
                ExtendedFloatingActionButton(
                    onClick = { uploadLauncher.launch(arrayOf("*/*")) },
                    icon = { Icon(Icons.Filled.Upload, null) },
                    text = { Text("Загрузить") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                )
            }
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            Breadcrumbs(st.path) { vm.load(it) }
            if (st.loading) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
            st.transfer?.let { TransferCard(it) }

            when {
                st.error != null && st.entries.isEmpty() -> ErrorState(st.error!!) {
                    if (st.path.isEmpty()) vm.start() else vm.refresh()
                }
                else -> LazyColumn(
                    state = rememberLazyListState(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 160.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (st.error != null) item {
                        Text(
                            st.error!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(8.dp),
                        )
                    }
                    if (vm.canGoUp()) item {
                        FileRow(
                            icon = Icons.Filled.ArrowUpward,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            title = "..",
                            subtitle = "Наверх",
                            onClick = { vm.up() },
                        )
                    }
                    if (!st.loading && visible.isEmpty()) item {
                        Text(
                            "Папка пуста",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(32.dp),
                        )
                    }
                    items(visible, key = { it.path }) { f ->
                        val (icon, tint) = iconFor(f)
                        FileRow(
                            icon = icon,
                            tint = tint,
                            title = f.name,
                            subtitle = buildString {
                                if (!f.isDir) append(formatSize(f.size)).append(" · ")
                                if (f.modified > 0) append(formatDate(f.modified))
                                if (f.permissions.isNotEmpty()) append(" · ").append(f.permissions)
                            },
                            onClick = { if (f.isDir) vm.open(f) else sheetFor = f },
                            onMore = { sheetFor = f },
                        )
                    }
                }
            }
        }
    }

    sheetFor?.let { f ->
        ModalBottomSheet(onDismissRequest = { sheetFor = null }) {
            Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
                Text(
                    f.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 24.dp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    f.path,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                )
                Spacer(Modifier.height(8.dp))
                if (f.isDir) {
                    SheetItem("Открыть", Icons.Filled.Folder) { sheetFor = null; vm.open(f) }
                } else {
                    SheetItem("Просмотр / редактирование", Icons.Filled.Edit) { sheetFor = null; vm.preview(f) }
                    SheetItem("Скачать на устройство", Icons.Filled.Download) {
                        sheetFor = null
                        pendingDownload = f
                        downloadLauncher.launch(f.name)
                    }
                }
                SheetItem("Переименовать", Icons.Filled.Edit) { sheetFor = null; renameFor = f }
                SheetItem("Копировать путь", Icons.Filled.ContentCopy) {
                    sheetFor = null
                    clipboard.setText(AnnotatedString(f.path))
                }
                SheetItem("Удалить", Icons.Filled.Delete, danger = true) { sheetFor = null; deleteFor = f }
            }
        }
    }

    if (showMkdir) {
        NameDialog(
            title = "Новая папка",
            initial = "",
            confirm = "Создать",
            onDismiss = { showMkdir = false },
            onConfirm = { showMkdir = false; vm.mkdir(it) },
        )
    }

    renameFor?.let { f ->
        NameDialog(
            title = "Переименовать",
            initial = f.name,
            confirm = "Готово",
            onDismiss = { renameFor = null },
            onConfirm = { renameFor = null; if (it != f.name) vm.rename(f, it) },
        )
    }

    deleteFor?.let { f ->
        AlertDialog(
            onDismissRequest = { deleteFor = null },
            title = { Text("Удалить?") },
            text = {
                Text(
                    if (f.isDir) "Папка «${f.name}» будет удалена со всем содержимым."
                    else "Файл «${f.name}» будет удалён без возможности восстановления."
                )
            },
            confirmButton = {
                TextButton(onClick = { deleteFor = null; vm.delete(f) }) {
                    Text("Удалить", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleteFor = null }) { Text("Отмена") } },
        )
    }

    st.preview?.let { p ->
        PreviewDialog(
            preview = p,
            onDismiss = { vm.closePreview() },
            onSave = { vm.saveText(p.file, it) },
        )
    }
}

@Composable
private fun Breadcrumbs(path: String, onNavigate: (String) -> Unit) {
    if (path.isEmpty()) return
    val parts = path.split('/').filter { it.isNotEmpty() }
    val crumbs = buildList {
        add("/" to "/")
        var acc = ""
        for (p in parts) {
            acc += "/$p"
            add(p to acc)
        }
    }
    val state = rememberLazyListState()
    LaunchedEffect(path) { state.scrollToItem(crumbs.lastIndex) }
    LazyRow(
        state = state,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        itemsIndexed(crumbs) { i, (label, full) ->
            val last = i == crumbs.lastIndex
            Text(
                label,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                color = if (last) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (last) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                    .clickable { onNavigate(full) }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
            if (!last) Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp))
        }
    }
}

@Composable
private fun TransferCard(t: Transfer) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (t.upload) Icons.Filled.Upload else Icons.Filled.Download,
                    null,
                    tint = Palette.Accent,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(t.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(
                    if (t.total > 0) "${(t.done * 100 / t.total).coerceIn(0, 100)}%" else formatSize(t.done),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            Spacer(Modifier.height(8.dp))
            if (t.total > 0) {
                LinearProgressIndicator(
                    progress = { (t.done.toFloat() / t.total).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = Palette.Accent,
                )
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = Palette.Accent)
            }
        }
    }
}

@Composable
private fun FileRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    onMore: (() -> Unit)? = null,
) {
    ListItem(
        modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp)) }
        },
        headlineContent = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = if (onMore != null) {
            { IconButton(onClick = onMore) { Icon(Icons.Filled.MoreVert, "Действия") } }
        } else null,
    )
}

@Composable
private fun SheetItem(text: String, icon: ImageVector, danger: Boolean = false, onClick: () -> Unit) {
    val color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    ListItem(
        modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 8.dp),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = { Icon(icon, null, tint = color) },
        headlineContent = { Text(text, color = color) },
    )
}

@Composable
private fun ErrorState(error: String, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Не удалось подключиться", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        Text(error, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onRetry) { Text("Повторить") }
    }
}

@Composable
private fun NameDialog(
    title: String,
    initial: String,
    confirm: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember { mutableStateOf(initial) }
    val valid = name.isNotBlank() && !name.contains('/')
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(name.trim()) }, enabled = valid) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
private fun PreviewDialog(preview: Preview, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var editing by remember(preview.file.path) { mutableStateOf(false) }
    var text by remember(preview) { mutableStateOf(preview.text) }
    val changed = text != preview.text
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.imePadding()) {
                TopAppBar(
                    title = {
                        Column {
                            Text(preview.file.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (editing) "Редактирование" else "Просмотр · долгое нажатие — выделить",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    navigationIcon = { IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "Закрыть") } },
                    actions = {
                        if (editing) {
                            TextButton(onClick = { onSave(text) }, enabled = changed) {
                                Icon(Icons.Filled.Save, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Сохранить")
                            }
                        } else {
                            IconButton(onClick = { editing = true }) { Icon(Icons.Filled.Edit, "Редактировать") }
                        }
                    },
                )
                val style = TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = TermColors.Fg,
                )
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(TermColors.Bg)
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState())
                        .padding(12.dp),
                ) {
                    if (editing) {
                        BasicTextField(
                            value = text,
                            onValueChange = { text = it },
                            textStyle = style,
                            cursorBrush = SolidColor(Palette.Accent),
                            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                        )
                    } else {
                        SelectionContainer { Text(text, style = style, softWrap = false) }
                    }
                }
            }
        }
    }
}

private fun iconFor(f: RemoteFile): Pair<ImageVector, Color> {
    if (f.isDir) return Icons.Filled.Folder to Palette.Primary
    if (f.isLink) return Icons.Filled.Link to Palette.TextDim
    return when (f.name.substringAfterLast('.', "").lowercase()) {
        "png", "jpg", "jpeg", "gif", "webp", "svg", "bmp", "ico" -> Icons.Filled.Image to Color(0xFFBB9AF7)
        "zip", "tar", "gz", "tgz", "bz2", "xz", "7z", "rar", "deb", "rpm" -> Icons.Filled.Archive to Palette.Warning
        "sh", "py", "js", "ts", "kt", "java", "c", "cpp", "h", "go", "rs", "php", "rb", "json", "yml", "yaml",
        "xml", "html", "css", "sql", "conf", "ini", "toml", "env" -> Icons.Filled.Code to Palette.Accent
        else -> Icons.Filled.Description to Palette.TextDim
    }
}

fun formatSize(bytes: Long): String {
    if (bytes < 0) return "—"
    if (bytes < 1024) return "$bytes Б"
    val units = arrayOf("КБ", "МБ", "ГБ", "ТБ")
    var v = bytes / 1024.0
    var i = 0
    while (v >= 1024 && i < units.lastIndex) {
        v /= 1024; i++
    }
    return String.format(Locale.US, if (v < 10) "%.1f %s" else "%.0f %s", v, units[i])
}

private val dateFormat = SimpleDateFormat("dd.MM.yy HH:mm", Locale.getDefault())

private fun formatDate(ms: Long): String = dateFormat.format(Date(ms))
