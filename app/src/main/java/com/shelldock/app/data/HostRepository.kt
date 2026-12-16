package com.shelldock.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object Graph {
    lateinit var repo: HostRepository
        private set
    lateinit var filesDir: File
        private set

    fun init(context: Context) {
        filesDir = context.filesDir
        repo = HostRepository(context.applicationContext)
    }
}

/** Хранилище хостов, сниппетов и настроек (SharedPreferences + JSON, секреты зашифрованы). */
class HostRepository(context: Context) {
    private val prefs = context.getSharedPreferences("shelldock", Context.MODE_PRIVATE)

    private val _hosts = MutableStateFlow(loadHosts())
    val hosts: StateFlow<List<Host>> = _hosts.asStateFlow()

    private val _snippets = MutableStateFlow(loadSnippets())
    val snippets: StateFlow<List<String>> = _snippets.asStateFlow()

    private val _fontSize = MutableStateFlow(prefs.getFloat("font_size", 13f))
    val fontSize: StateFlow<Float> = _fontSize.asStateFlow()

    fun get(id: String): Host? = _hosts.value.firstOrNull { it.id == id }

    @Synchronized
    fun save(host: Host) {
        val list = _hosts.value.toMutableList()
        val i = list.indexOfFirst { it.id == host.id }
        if (i >= 0) list[i] = host else list.add(host)
        persistHosts(list)
    }

    @Synchronized
    fun delete(id: String) = persistHosts(_hosts.value.filterNot { it.id == id })

    fun touch(id: String) {
        get(id)?.let { save(it.copy(lastUsed = System.currentTimeMillis())) }
    }

    @Synchronized
    fun addSnippet(cmd: String) {
        val c = cmd.trim()
        if (c.isEmpty() || c in _snippets.value) return
        persistSnippets(_snippets.value + c)
    }

    @Synchronized
    fun removeSnippet(cmd: String) = persistSnippets(_snippets.value - cmd)

    fun setFontSize(size: Float) {
        val v = size.coerceIn(8f, 24f)
        _fontSize.value = v
        prefs.edit().putFloat("font_size", v).apply()
    }

    // ---- сериализация ----

    private fun persistHosts(list: List<Host>) {
        _hosts.value = list
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs.edit().putString("hosts", arr.toString()).apply()
    }

    private fun persistSnippets(list: List<String>) {
        _snippets.value = list
        prefs.edit().putString("snippets", JSONArray(list).toString()).apply()
    }

    private fun loadHosts(): List<Host> {
        val raw = prefs.getString("hosts", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getJSONObject(it).toHost() }
        }.getOrDefault(emptyList())
    }

    private fun loadSnippets(): List<String> {
        val raw = prefs.getString("snippets", null) ?: return DEFAULT_SNIPPETS
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getString(it) }
        }.getOrDefault(DEFAULT_SNIPPETS)
    }

    private fun Host.toJson() = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("address", address)
        put("port", port)
        put("username", username)
        put("password", SecretBox.encrypt(password))
        put("protocol", protocol.name)
        put("authType", authType.name)
        put("privateKey", SecretBox.encrypt(privateKey))
        put("passphrase", SecretBox.encrypt(passphrase))
        put("startDir", startDir)
        put("color", color)
        put("lastUsed", lastUsed)
    }

    private fun JSONObject.toHost() = Host(
        id = getString("id"),
        name = optString("name"),
        address = optString("address"),
        port = optInt("port", 22),
        username = optString("username"),
        password = SecretBox.decrypt(optString("password")),
        protocol = runCatching { Protocol.valueOf(optString("protocol")) }.getOrDefault(Protocol.SSH),
        authType = runCatching { AuthType.valueOf(optString("authType")) }.getOrDefault(AuthType.PASSWORD),
        privateKey = SecretBox.decrypt(optString("privateKey")),
        passphrase = SecretBox.decrypt(optString("passphrase")),
        startDir = optString("startDir"),
        color = optInt("color", 0),
        lastUsed = optLong("lastUsed", 0L),
    )

    companion object {
        val DEFAULT_SNIPPETS = listOf(
            "htop",
            "df -h",
            "free -h",
            "uptime",
            "docker ps",
            "sudo systemctl status ",
            "tail -f /var/log/syslog",
        )
    }
}
