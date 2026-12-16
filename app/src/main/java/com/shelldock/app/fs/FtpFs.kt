package com.shelldock.app.fs

import com.shelldock.app.data.Host
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPFile
import org.apache.commons.net.ftp.FTPReply
import org.apache.commons.net.ftp.FTPSClient
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

class FtpFs(host: Host, secure: Boolean) : RemoteFs {
    private val client: FTPClient = if (secure) FTPSClient(false) else FTPClient()

    override val home: String

    init {
        client.controlEncoding = "UTF-8"
        client.connectTimeout = 15_000
        client.setDataTimeout(java.time.Duration.ofSeconds(60))
        try {
            client.connect(host.address, host.port)
            if (!FTPReply.isPositiveCompletion(client.replyCode)) {
                throw IOException("Сервер отклонил подключение: ${client.replyString?.trim()}")
            }
            val user = host.username.ifBlank { "anonymous" }
            if (!client.login(user, host.password)) {
                throw IOException("Ошибка входа: ${client.replyString?.trim()}")
            }
            if (client is FTPSClient) {
                client.execPBSZ(0)
                client.execPROT("P")
            }
            runCatching { client.sendCommand("OPTS UTF8 ON") }
            client.enterLocalPassiveMode()
            client.setFileType(FTP.BINARY_FILE_TYPE)
            client.setControlKeepAliveTimeout(java.time.Duration.ofSeconds(30))
            home = client.printWorkingDirectory() ?: "/"
        } catch (e: Exception) {
            runCatching { client.disconnect() }
            throw e
        }
    }

    override fun isConnected(): Boolean =
        client.isConnected && runCatching { client.sendNoOp() }.getOrDefault(false)

    override fun list(path: String): List<RemoteFile> {
        val files = client.listFiles(path) ?: throw IOException(client.replyString)
        return files
            .filter { it.name != "." && it.name != ".." }
            .map { f ->
                RemoteFile(
                    name = f.name,
                    path = RemotePath.join(path, f.name),
                    isDir = f.isDirectory,
                    size = f.size,
                    modified = f.timestamp?.timeInMillis ?: 0L,
                    permissions = perms(f),
                    isLink = f.isSymbolicLink,
                )
            }
    }

    override fun download(path: String, out: OutputStream, onProgress: (Long) -> Unit) {
        if (!client.retrieveFile(path, CountingOutputStream(out, onProgress))) {
            throw IOException("Не удалось скачать: ${client.replyString?.trim()}")
        }
    }

    override fun upload(input: InputStream, path: String, onProgress: (Long) -> Unit) {
        if (!client.storeFile(path, CountingInputStream(input, onProgress))) {
            throw IOException("Не удалось загрузить: ${client.replyString?.trim()}")
        }
    }

    override fun mkdir(path: String) {
        if (!client.makeDirectory(path)) throw IOException(client.replyString?.trim())
    }

    override fun delete(file: RemoteFile) {
        if (file.isDir) {
            list(file.path).forEach { delete(it) }
            if (!client.removeDirectory(file.path)) throw IOException(client.replyString?.trim())
        } else {
            if (!client.deleteFile(file.path)) throw IOException(client.replyString?.trim())
        }
    }

    override fun rename(from: String, to: String) {
        if (!client.rename(from, to)) throw IOException(client.replyString?.trim())
    }

    override fun close() {
        runCatching { client.logout() }
        runCatching { client.disconnect() }
    }

    private fun perms(f: FTPFile): String {
        val sb = StringBuilder(if (f.isDirectory) "d" else if (f.isSymbolicLink) "l" else "-")
        for (access in intArrayOf(FTPFile.USER_ACCESS, FTPFile.GROUP_ACCESS, FTPFile.WORLD_ACCESS)) {
            sb.append(if (f.hasPermission(access, FTPFile.READ_PERMISSION)) 'r' else '-')
            sb.append(if (f.hasPermission(access, FTPFile.WRITE_PERMISSION)) 'w' else '-')
            sb.append(if (f.hasPermission(access, FTPFile.EXECUTE_PERMISSION)) 'x' else '-')
        }
        return sb.toString()
    }
}
