package com.shelldock.app.data

import java.util.UUID

enum class Protocol(val label: String, val defaultPort: Int) {
    SSH("SSH / SFTP", 22),
    FTP("FTP", 21),
    FTPS("FTPS", 21),
}

enum class AuthType { PASSWORD, KEY }

data class Host(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val address: String = "",
    val port: Int = 22,
    val username: String = "",
    val password: String = "",
    val protocol: Protocol = Protocol.SSH,
    val authType: AuthType = AuthType.PASSWORD,
    val privateKey: String = "",
    val passphrase: String = "",
    val startDir: String = "",
    val color: Int = 0,
    val lastUsed: Long = 0L,
) {
    val title: String get() = name.ifBlank { address }
    val subtitle: String get() = "$username@$address:$port"
    val isSsh: Boolean get() = protocol == Protocol.SSH
}
