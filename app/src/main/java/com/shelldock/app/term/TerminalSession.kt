package com.shelldock.app.term

import com.jcraft.jsch.ChannelShell
import com.jcraft.jsch.Session
import com.shelldock.app.data.Host
import com.shelldock.app.ssh.SshConnector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.InputStreamReader
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

sealed interface SessionStatus {
    data object Connecting : SessionStatus
    data object Connected : SessionStatus
    data class Closed(val message: String?) : SessionStatus
}

/** Одна SSH-сессия с интерактивной оболочкой. Живёт дольше экрана (в [SessionManager]). */
class TerminalSession(val host: Host) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val emulator = TerminalEmulator(80, 24)

    private val _snapshot = MutableStateFlow(TerminalSnapshot.EMPTY)
    val snapshot: StateFlow<TerminalSnapshot> = _snapshot.asStateFlow()

    private val _status = MutableStateFlow<SessionStatus>(SessionStatus.Connecting)
    val status: StateFlow<SessionStatus> = _status.asStateFlow()

    private val dirty = AtomicBoolean(true)

    @Volatile private var session: Session? = null
    @Volatile private var channel: ChannelShell? = null
    @Volatile private var outQueue = Channel<ByteArray>(Channel.UNLIMITED)
    private var job: Job? = null
    @Volatile private var userClosed = false

    @Volatile private var cols = 80
    @Volatile private var rows = 24

    init {
        emulator.onResponse = { send(it) }
        // Обновляем UI не чаще ~30 раз в секунду, даже при потоке вывода
        scope.launch {
            while (isActive) {
                delay(33)
                if (dirty.getAndSet(false)) _snapshot.value = emulator.snapshot()
            }
        }
        connect()
    }

    fun connect() {
        if (job?.isActive == true) return
        _status.value = SessionStatus.Connecting
        userClosed = false
        val queue = Channel<ByteArray>(Channel.UNLIMITED)
        outQueue = queue
        job = scope.launch {
            var s: Session? = null
            var ch: ChannelShell? = null
            try {
                info("Подключение к ${host.subtitle}…\r\n")
                s = SshConnector.connect(host)
                ch = (s.openChannel("shell") as ChannelShell).apply {
                    setPtyType("xterm-256color", cols, rows, 0, 0)
                    setEnv("LANG", "en_US.UTF-8")
                    setEnv("COLORTERM", "truecolor")
                }
                val input = ch.inputStream
                val output = ch.outputStream
                ch.connect(15_000)
                session = s
                channel = ch
                _status.value = SessionStatus.Connected

                val writer = launch {
                    try {
                        for (bytes in queue) {
                            output.write(bytes)
                            output.flush()
                        }
                    } catch (_: Exception) {
                    }
                }
                val reader = InputStreamReader(input, Charsets.UTF_8)
                val buf = CharArray(8192)
                while (isActive) {
                    val n = reader.read(buf)
                    if (n < 0) break
                    emulator.feed(buf, 0, n)
                    dirty.set(true)
                }
                writer.cancel()
                _status.value = SessionStatus.Closed("Сеанс завершён")
            } catch (e: CancellationException) {
                _status.value = SessionStatus.Closed("Отключено")
                throw e
            } catch (e: Exception) {
                _status.value = SessionStatus.Closed(
                    if (userClosed) "Отключено" else SshConnector.describe(e)
                )
            } finally {
                queue.close()
                runCatching { ch?.disconnect() }
                runCatching { s?.disconnect() }
                channel = null
                session = null
                info("\r\n[Отключено]\r\n")
            }
        }
    }

    private fun info(text: String) {
        emulator.feed("\u001b[0m\u001b[90m$text\u001b[0m")
        dirty.set(true)
    }

    fun send(text: String) {
        if (text.isEmpty()) return
        outQueue.trySend(text.toByteArray(Charsets.UTF_8))
    }

    fun paste(text: String) {
        val t = text.replace("\r\n", "\r").replace('\n', '\r')
        send(if (emulator.bracketedPaste) "\u001b[200~$t\u001b[201~" else t)
    }

    fun resize(c: Int, r: Int) {
        if (c == cols && r == rows) return
        cols = c
        rows = r
        emulator.resize(c, r)
        dirty.set(true)
        val ch = channel ?: return
        scope.launch { runCatching { ch.setPtySize(c, r, 0, 0) } }
    }

    fun clearScrollback() {
        emulator.clearScrollback()
        dirty.set(true)
    }

    fun disconnect() {
        val s = session
        val ch = channel
        userClosed = true
        job?.cancel()
        thread { runCatching { ch?.disconnect() }; runCatching { s?.disconnect() } }
    }

    fun close() {
        disconnect()
        scope.cancel()
    }
}

object SessionManager {
    private val _terminals = MutableStateFlow<Map<String, TerminalSession>>(emptyMap())
    val terminals: StateFlow<Map<String, TerminalSession>> = _terminals.asStateFlow()

    fun get(hostId: String): TerminalSession? = _terminals.value[hostId]

    /** Вернуть существующую сессию (переподключив при необходимости) или создать новую. */
    @Synchronized
    fun open(host: Host): TerminalSession {
        _terminals.value[host.id]?.let {
            if (it.status.value is SessionStatus.Closed) it.connect()
            return it
        }
        val s = TerminalSession(host)
        _terminals.value = _terminals.value + (host.id to s)
        return s
    }

    @Synchronized
    fun close(hostId: String) {
        _terminals.value[hostId]?.close()
        _terminals.value = _terminals.value - hostId
    }
}
