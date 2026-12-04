package com.mochi.ledger.data

import java.io.InputStream

/** 流式限额读取：超过上限立即失败，不把超大文件整体读进内存。 */
object FileLimits {
    const val MAX_IMPORT_BYTES = 32 * 1024 * 1024
    const val MAX_BACKUP_BYTES = 32 * 1024 * 1024

    fun readAtMost(input: InputStream, maxBytes: Int = MAX_IMPORT_BYTES): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            total += read
            require(total <= maxBytes) { "文件超过 ${maxBytes / 1024 / 1024} MiB，已停止读取" }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }
}
