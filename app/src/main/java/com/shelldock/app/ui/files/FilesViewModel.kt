package com.shelldock.app.ui.files

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.shelldock.app.data.Graph
import com.shelldock.app.data.Host
import com.shelldock.app.data.Protocol
import com.shelldock.app.fs.FtpFs
import com.shelldock.app.fs.RemoteFile
import com.shelldock.app.fs.RemoteFs
import com.shelldock.app.fs.RemotePath
import com.shelldock.app.fs.SftpFs
import com.shelldock.app.ssh.SshConnector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.concurrent.thread

data class Transfer(val name: String, val upload: Boolean, val done: Long, val total: Long)

data class Preview(val file: RemoteFile, val text: String)

data class FilesState(
    val path: String = "",
    val entries: List<RemoteFile> = emptyList(),
    val loading: Boolean = true,
    val error: String? = null,
    val showHidden: Boolean = false,
    val transfer: Transfer? = null,
    val message: String? = null,
    val preview: Preview? = null,
)

class FilesViewModel(app: Application, hostId: String) : AndroidViewModel(app) {
    val host: Host? = Graph.repo.get(hostId)

    private val _state = MutableStateFlow(FilesState())
    val state: StateFlow<FilesState> = _state.asStateFlow()

    private var fs: RemoteFs? = null
    private val mutex = Mutex()
    private val resolver get() = getApplication<Application>().contentResolver

    init {
        start()
    }

    fun start() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val home = io { it.home }
                load(host?.startDir?.takeIf { it.isNotBlank() } ?: home)
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = describe(e)) }
            }
        }
    }

    private fun openFs(): RemoteFs {
        val h = host ?: error("Хост не найден")
        return when (h.protocol) {
            Protocol.SSH -> SftpFs(h)
            Protocol.FTP -> FtpFs(h, secure = false)
            Protocol.FTPS -> FtpFs(h, secure = true)
        }.also { fs = it }
    }

    /** Выполнить операцию в фоне, переподключившись, если соединение потеряно. */
    private suspend fun <T> io(block: (RemoteFs) -> T): T = mutex.withLock {
        withContext(Dispatchers.IO) {
            val current = fs?.takeIf { it.isConnected() } ?: run {
                fs?.let { old -> runCatching { old.close() } }
                openFs()
            }
            block(current)
        }
    }

    private fun describe(e: Throwable): String = SshConnector.describe(e)

    fun load(path: String) {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val list = io { it.list(path) }
                    .sortedWith(compareBy<RemoteFile> { !it.isDir }.thenBy { it.name.lowercase() })
                _state.update { it.copy(path = path, entries = list, loading = false) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = describe(e), path = path) }
            }
        }
    }

    fun refresh() = load(_state.value.path)

    fun open(f: RemoteFile) {
        if (f.isDir) load(f.path)
    }

    fun canGoUp(): Boolean = _state.value.path.let { it.isNotEmpty() && it != "/" }

    fun up() {
        if (canGoUp()) load(RemotePath.parent(_state.value.path))
    }

    fun toggleHidden() = _state.update { it.copy(showHidden = !it.showHidden) }

    fun consumeMessage() = _state.update { it.copy(message = null) }

    private fun msg(text: String) = _state.update { it.copy(message = text) }

    private fun progressUpdater(name: String, upload: Boolean, total: Long): (Long) -> Unit {
        var last = 0L
        _state.update { it.copy(transfer = Transfer(name, upload, 0, total)) }
        return { done ->
            if (done - last >= 64 * 1024 || done == total) {
                last = done
                _state.update { it.copy(transfer = Transfer(name, upload, done, total)) }
            }
        }
    }

    fun download(f: RemoteFile, target: Uri) {
        viewModelScope.launch {
            try {
                val progress = progressUpdater(f.name, false, f.size)
                io { fs ->
                    resolver.openOutputStream(target)?.use { out -> fs.download(f.path, out, progress) }
                        ?: error("Не удалось открыть файл для записи")
                }
                msg("Скачано: ${f.name}")
            } catch (e: Exception) {
                msg("Ошибка скачивания: ${describe(e)}")
            } finally {
                _state.update { it.copy(transfer = null) }
            }
        }
    }

    fun upload(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val dir = _state.value.path
            var ok = 0
            for (uri in uris) {
                val (name, size) = queryMeta(uri)
                try {
                    val progress = progressUpdater(name, true, size)
                    io { fs ->
                        resolver.openInputStream(uri)?.use { input ->
                            fs.upload(input, RemotePath.join(dir, name), progress)
                        } ?: error("Не удалось прочитать файл")
                    }
                    ok++
                } catch (e: Exception) {
                    msg("Ошибка загрузки $name: ${describe(e)}")
                }
            }
            _state.update { it.copy(transfer = null) }
            if (ok > 0) msg(if (ok == 1) "Загружено: 1 файл" else "Загружено файлов: $ok")
            refresh()
        }
    }

    private fun queryMeta(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
        var size = -1L
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { c ->
                    if (c.moveToFirst()) {
                        c.getString(0)?.let { name = it }
                        if (!c.isNull(1)) size = c.getLong(1)
                    }
                }
        }
        return name to size
    }

    private fun action(success: String, block: (RemoteFs) -> Unit) {
        viewModelScope.launch {
            try {
                io(block)
                msg(success)
                refresh()
            } catch (e: Exception) {
                msg("Ошибка: ${describe(e)}")
            }
        }
    }

    fun mkdir(name: String) {
        val path = RemotePath.join(_state.value.path, name.trim())
        action("Папка создана") { it.mkdir(path) }
    }

    fun rename(f: RemoteFile, newName: String) {
        val to = RemotePath.join(RemotePath.parent(f.path), newName.trim())
        action("Переименовано") { it.rename(f.path, to) }
    }

    fun delete(f: RemoteFile) = action("Удалено: ${f.name}") { it.delete(f) }

    fun preview(f: RemoteFile) {
        if (f.size > MAX_PREVIEW) {
            msg("Файл слишком большой для просмотра (> 1 МБ). Скачайте его.")
            return
        }
        viewModelScope.launch {
            try {
                val bytes = io { fs ->
                    ByteArrayOutputStream().also { fs.download(f.path, it) {} }.toByteArray()
                }
                if (bytes.take(8000).any { it == 0.toByte() }) {
                    msg("Это двоичный файл — его можно только скачать")
                } else {
                    _state.update { it.copy(preview = Preview(f, bytes.decodeToString())) }
                }
            } catch (e: Exception) {
                msg("Ошибка: ${describe(e)}")
            }
        }
    }

    fun closePreview() = _state.update { it.copy(preview = null) }

    fun saveText(f: RemoteFile, text: String) {
        viewModelScope.launch {
            try {
                val bytes = text.toByteArray()
                io { it.upload(ByteArrayInputStream(bytes), f.path) {} }
                _state.update { it.copy(preview = Preview(f.copy(size = bytes.size.toLong()), text)) }
                msg("Сохранено: ${f.name}")
                refresh()
            } catch (e: Exception) {
                msg("Ошибка сохранения: ${describe(e)}")
            }
        }
    }

    override fun onCleared() {
        val f = fs
        fs = null
        thread { runCatching { f?.close() } }
    }

    companion object {
        const val MAX_PREVIEW = 1024 * 1024L
    }
}
