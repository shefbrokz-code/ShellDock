package com.shelldock.app.ssh

import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.jcraft.jsch.UIKeyboardInteractive
import com.jcraft.jsch.UserInfo
import com.shelldock.app.data.AuthType
import com.shelldock.app.data.Graph
import com.shelldock.app.data.Host
import java.io.File
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

object SshConnector {

    private val knownHosts: File
        get() = File(Graph.filesDir, "known_hosts").apply { if (!exists()) createNewFile() }

    /** Блокирующее подключение. Вызывать только из фонового потока. */
    fun connect(host: Host): Session {
        val jsch = JSch()
        jsch.setKnownHosts(knownHosts.absolutePath)
        if (host.authType == AuthType.KEY && host.privateKey.isNotBlank()) {
            jsch.addIdentity(
                "key-${host.id}",
                (host.privateKey.trim() + "\n").toByteArray(),
                null,
                host.passphrase.takeIf { it.isNotEmpty() }?.toByteArray(),
            )
        }
        val session = jsch.getSession(host.username, host.address, host.port)
        if (host.password.isNotEmpty()) session.setPassword(host.password)
        session.userInfo = Prompter(host.password, host.passphrase)
        // Trust-on-first-use: новый ключ запоминается, изменённый — отклоняется
        session.setConfig("StrictHostKeyChecking", "ask")
        session.setConfig("PreferredAuthentications", "publickey,keyboard-interactive,password")
        session.setServerAliveInterval(20_000)
        session.setServerAliveCountMax(3)
        session.connect(15_000)
        return session
    }

    /** Удалить сохранённый ключ хоста (например, после переустановки сервера). */
    fun forgetHostKey(host: Host) {
        runCatching {
            val jsch = JSch()
            jsch.setKnownHosts(knownHosts.absolutePath)
            val name = if (host.port == 22) host.address else "[${host.address}]:${host.port}"
            jsch.hostKeyRepository.remove(name, null)
        }
    }

    fun describe(e: Throwable): String {
        val msg = e.message ?: e.javaClass.simpleName
        return when {
            msg.contains("HostKey has been changed", true) ->
                "Ключ хоста изменился! Если сервер переустанавливали — сбросьте ключ, иначе возможна атака."
            msg.contains("Auth fail", true) || msg.contains("Auth cancel", true) ->
                "Ошибка аутентификации: проверьте логин, пароль или ключ"
            msg.contains("invalid privatekey", true) -> "Неверный формат приватного ключа"
            e is UnknownHostException || e.cause is UnknownHostException -> "Хост не найден"
            e is ConnectException || e.cause is ConnectException ||
                msg.contains("Connection refused", true) -> "Соединение отклонено"
            e is NoRouteToHostException || e.cause is NoRouteToHostException -> "Хост недоступен"
            e is SocketTimeoutException || msg.contains("timeout", true) -> "Превышено время ожидания"
            else -> msg
        }
    }

    fun isHostKeyChanged(message: String?) = message?.startsWith("Ключ хоста изменился") == true

    private class Prompter(
        private val password: String,
        private val passphrase: String,
    ) : UserInfo, UIKeyboardInteractive {
        override fun getPassphrase(): String? = passphrase.ifEmpty { null }
        override fun getPassword(): String? = password.ifEmpty { null }
        override fun promptPassword(message: String?): Boolean = password.isNotEmpty()
        override fun promptPassphrase(message: String?): Boolean = true
        override fun promptYesNo(message: String?): Boolean =
            message?.contains("HAS CHANGED", ignoreCase = true) != true
        override fun showMessage(message: String?) {}
        override fun promptKeyboardInteractive(
            destination: String?,
            name: String?,
            instruction: String?,
            prompt: Array<String>?,
            echo: BooleanArray?,
        ): Array<String>? {
            if (password.isEmpty()) return null
            return Array(prompt?.size ?: 0) { password }
        }
    }
}
