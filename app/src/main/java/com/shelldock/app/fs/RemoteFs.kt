package com.shelldock.app.fs

import java.io.Closeable
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream

data class RemoteFile(
    val name: String,
    val path: String,
    val isDir: Boolean,
    val size: Long,
    val modified: Long,
    val permissions: String,
    val isLink: Boolean,
)

/** Общий интерфейс для SFTP и FTP. Все методы блокирующие. */
interface RemoteFs : Closeable {
    val home: String
    fun isConnected(): Boolean
    fun list(path: String): List<RemoteFile>
    fun download(path: String, out: OutputStream, onProgress: (Long) -> Unit)
    fun upload(input: InputStream, path: String, onProgress: (Long) -> Unit)
    fun mkdir(path: String)
    fun delete(file: RemoteFile)
    fun rename(from: String, to: String)
}

object RemotePath {
    fun join(dir: String, name: String) = if (dir.endsWith("/")) dir + name else "$dir/$name"

    fun parent(path: String): String {
        val p = path.trimEnd('/')
        val i = p.lastIndexOf('/')
        return if (i <= 0) "/" else p.substring(0, i)
    }
}

class CountingOutputStream(out: OutputStream, private val onProgress: (Long) -> Unit) : FilterOutputStream(out) {
    private var count = 0L
    override fun write(b: Int) {
        out.write(b); count++; onProgress(count)
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        out.write(b, off, len); count += len; onProgress(count)
    }
}

class CountingInputStream(input: InputStream, private val onProgress: (Long) -> Unit) : FilterInputStream(input) {
    private var count = 0L
    override fun read(): Int {
        val r = super.read()
        if (r >= 0) { count++; onProgress(count) }
        return r
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val r = super.read(b, off, len)
        if (r > 0) { count += r; onProgress(count) }
        return r
    }
}
