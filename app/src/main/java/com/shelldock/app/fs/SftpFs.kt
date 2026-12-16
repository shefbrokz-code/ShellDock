package com.shelldock.app.fs

import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.Session
import com.jcraft.jsch.SftpProgressMonitor
import com.shelldock.app.data.Host
import com.shelldock.app.ssh.SshConnector
import java.io.InputStream
import java.io.OutputStream

class SftpFs(host: Host) : RemoteFs {
    private val session: Session = SshConnector.connect(host)
    private val ch: ChannelSftp = try {
        (session.openChannel("sftp") as ChannelSftp).apply { connect(15_000) }
    } catch (e: Exception) {
        session.disconnect(); throw e
    }

    override val home: String = runCatching { ch.home }.getOrDefault("/")

    override fun isConnected() = session.isConnected && ch.isConnected && !ch.isClosed

    override fun list(path: String): List<RemoteFile> {
        @Suppress("UNCHECKED_CAST")
        val entries = ch.ls(path).filterIsInstance<ChannelSftp.LsEntry>()
        return entries
            .filter { it.filename != "." && it.filename != ".." }
            .map { e ->
                val a = e.attrs
                val full = RemotePath.join(path, e.filename)
                val isDir = when {
                    a.isDir -> true
                    a.isLink -> runCatching { ch.stat(full).isDir }.getOrDefault(false)
                    else -> false
                }
                RemoteFile(
                    name = e.filename,
                    path = full,
                    isDir = isDir,
                    size = a.size,
                    modified = a.mTime.toLong() * 1000L,
                    permissions = a.permissionsString ?: "",
                    isLink = a.isLink,
                )
            }
    }

    override fun download(path: String, out: OutputStream, onProgress: (Long) -> Unit) {
        ch.get(path, out, monitor(onProgress))
    }

    override fun upload(input: InputStream, path: String, onProgress: (Long) -> Unit) {
        ch.put(input, path, monitor(onProgress), ChannelSftp.OVERWRITE)
    }

    override fun mkdir(path: String) = ch.mkdir(path)

    override fun delete(file: RemoteFile) {
        if (file.isDir && !file.isLink) {
            list(file.path).forEach { delete(it) }
            ch.rmdir(file.path)
        } else {
            ch.rm(file.path)
        }
    }

    override fun rename(from: String, to: String) = ch.rename(from, to)

    override fun close() {
        runCatching { ch.disconnect() }
        runCatching { session.disconnect() }
    }

    private fun monitor(onProgress: (Long) -> Unit) = object : SftpProgressMonitor {
        private var total = 0L
        override fun init(op: Int, src: String?, dest: String?, max: Long) {}
        override fun count(count: Long): Boolean {
            total += count; onProgress(total); return true
        }
        override fun end() {}
    }
}
