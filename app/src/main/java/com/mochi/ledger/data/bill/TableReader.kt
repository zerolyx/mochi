package com.mochi.ledger.data.bill

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipInputStream

data class RawTable(
    val rows: List<List<String>>,
    val fileName: String,
)

/**
 * 只读表格：CSV 与 XLSX 都转换成同样的字符串矩阵。
 * 不在这里判断收支方向，避免「读文件」和「解释账单」耦合。
 */
object TableReader {
    private const val MAX_ROWS = 60_000
    private const val MAX_COLUMNS = 512
    private const val MAX_ZIP_ENTRY_BYTES = 32 * 1024 * 1024
    private const val MAX_ZIP_TOTAL_BYTES = 64 * 1024 * 1024

    fun read(bytes: ByteArray, fileName: String): RawTable {
        require(bytes.isNotEmpty()) { "文件是空的" }
        val lower = fileName.lowercase()
        val rows = when {
            lower.endsWith(".xlsx") -> readXlsx(bytes)
            lower.endsWith(".csv") || lower.endsWith(".txt") || lower.endsWith(".tsv") -> parseCsv(decodeText(bytes))
            else -> {
                // 有些系统文件选择器不给扩展名；用 ZIP 头判断是不是 xlsx。
                if (bytes.size > 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()) readXlsx(bytes)
                else parseCsv(decodeText(bytes))
            }
        }.filter { row -> row.any { it.isNotBlank() } }
        require(rows.isNotEmpty()) { "文件里没有可读的数据行" }
        require(rows.size <= MAX_ROWS) { "文件行数超过 $MAX_ROWS，请先拆分后再导入" }
        return RawTable(rows, fileName)
    }

    fun decodeText(bytes: ByteArray): String {
        val start = if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) 3 else 0
        val slice = if (start == 0) bytes else bytes.copyOfRange(start, bytes.size)
        return decodeStrict(slice, Charsets.UTF_8)
            ?: decodeStrict(slice, Charset.forName("GB18030"))
            ?: String(slice, Charsets.UTF_8)
    }

    private fun decodeStrict(bytes: ByteArray, charset: Charset): String? = runCatching {
        val decoder = charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        decoder.decode(ByteBuffer.wrap(bytes)).toString()
    }.getOrElse { if (it is CharacterCodingException) null else throw it }

    fun parseCsv(text: String): List<List<String>> {
        val delimiter = detectDelimiter(text)
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var index = 0
        while (index < text.length) {
            val ch = text[index]
            if (quoted) {
                when {
                    ch == '"' && index + 1 < text.length && text[index + 1] == '"' -> {
                        field.append('"')
                        index += 2
                    }
                    ch == '"' -> {
                        quoted = false
                        index++
                    }
                    else -> {
                        field.append(ch)
                        index++
                    }
                }
            } else {
                when {
                    ch == '"' -> {
                        quoted = true
                        index++
                    }
                    ch == delimiter -> {
                        row.add(field.toString())
                        field.setLength(0)
                        index++
                    }
                    ch == '\n' -> {
                        row.add(field.toString())
                        field.setLength(0)
                        rows.add(row)
                        row = mutableListOf()
                        index++
                    }
                    ch == '\r' -> index++
                    else -> {
                        field.append(ch)
                        index++
                    }
                }
            }
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row.add(field.toString())
            rows.add(row)
        }
        return rows.map { line -> line.map { it.trim() } }
    }

    private fun detectDelimiter(text: String): Char {
        val sampleLines = text.lineSequence()
            .filter { it.isNotBlank() }
            .take(35)
            .toList()
        if (sampleLines.isEmpty()) return ','
        val candidates = listOf(',', '\t', ';')
        var bestDelimiter = ','
        var bestScore = 0
        for (candidate in candidates) {
            val score = sampleLines.maxOf { line -> line.count { ch -> ch == candidate } }
            if (score > bestScore) {
                bestScore = score
                bestDelimiter = candidate
            }
        }
        return bestDelimiter
    }

    // ------------------------------------------------------------ XLSX

    private fun readXlsx(bytes: ByteArray): List<List<String>> {
        var shared = emptyList<String>()
        var sheet: ByteArray? = null
        var fallbackSheet: ByteArray? = null
        var totalBytes = 0
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val data = readZipEntry(zip)
                totalBytes += data.size
                require(totalBytes <= MAX_ZIP_TOTAL_BYTES) {
                    "XLSX 解压后超过 ${MAX_ZIP_TOTAL_BYTES / 1024 / 1024} MiB，拒绝导入"
                }
                when {
                    entry.name == "xl/sharedStrings.xml" -> shared = parseSharedStrings(data)
                    entry.name == "xl/worksheets/sheet1.xml" -> sheet = data
                    entry.name.startsWith("xl/worksheets/") && entry.name.endsWith(".xml") && fallbackSheet == null ->
                        fallbackSheet = data
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        val xml = sheet ?: fallbackSheet ?: error("这个 XLSX 里没有找到工作表")
        return parseSheet(xml, shared)
    }

    /** 逐条解压；单条和总量都有上限，防止高压缩比 XLSX 造成 OOM。 */
    private fun readZipEntry(zip: ZipInputStream): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var size = 0
        while (true) {
            val read = zip.read(buffer)
            if (read <= 0) break
            size += read
            require(size <= MAX_ZIP_ENTRY_BYTES) {
                "XLSX 单个条目解压后超过 ${MAX_ZIP_ENTRY_BYTES / 1024 / 1024} MiB，拒绝导入"
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun parseSharedStrings(xml: ByteArray): List<String> {
        val parser = parser(xml)
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inItem = false
        var inText = false
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> {
                    if (parser.name == "si") {
                        inItem = true
                        current.setLength(0)
                    } else if (inItem && parser.name == "t") {
                        inText = true
                    }
                }
                XmlPullParser.TEXT -> if (inItem && inText) current.append(parser.text.orEmpty())
                XmlPullParser.END_TAG -> {
                    if (parser.name == "t") inText = false
                    if (parser.name == "si") {
                        result.add(current.toString())
                        inItem = false
                    }
                }
            }
            parser.next()
        }
        return result
    }

    private fun parseSheet(xml: ByteArray, shared: List<String>): List<List<String>> {
        val parser = parser(xml)
        val rows = mutableMapOf<Int, MutableList<String>>()
        var rowIndex = -1
        var cellColumn = -1
        var cellType = ""
        var cellValue: String? = null
        var inlineText: String? = null
        var inValue = false
        var inInline = false
        var inInlineText = false
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "row" -> {
                        val r = parser.getAttributeValue(null, "r")?.toIntOrNull()
                        rowIndex = (r ?: (rowIndex + 2)) - 1
                    }
                    "c" -> {
                        val ref = parser.getAttributeValue(null, "r").orEmpty()
                        cellColumn = columnIndex(ref)
                        cellType = parser.getAttributeValue(null, "t").orEmpty()
                        cellValue = null
                        inlineText = null
                    }
                    "v" -> inValue = true
                    "is" -> inInline = true
                    "t" -> if (inInline) inInlineText = true
                }
                XmlPullParser.TEXT -> {
                    if (inValue) cellValue = (cellValue ?: "") + parser.text.orEmpty()
                    if (inInlineText) inlineText = (inlineText ?: "") + parser.text.orEmpty()
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "v" -> inValue = false
                    "t" -> inInlineText = false
                    "is" -> inInline = false
                    "c" -> {
                        if (rowIndex >= 0 && cellColumn >= 0) {
                            val text = when (cellType) {
                                "s" -> cellValue?.toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty()
                                "inlineStr" -> inlineText.orEmpty()
                                "b" -> when (cellValue) {
                                    "1" -> "TRUE"
                                    "0" -> "FALSE"
                                    else -> cellValue.orEmpty()
                                }
                                else -> cellValue.orEmpty()
                            }
                            val line = rows.getOrPut(rowIndex) {
                                require(rows.size < MAX_ROWS) { "XLSX 行数超过 $MAX_ROWS，请先拆分后再导入" }
                                mutableListOf()
                            }
                            require(cellColumn <= MAX_COLUMNS) { "XLSX 列数超过 $MAX_COLUMNS，拒绝导入" }
                            while (line.size <= cellColumn) line.add("")
                            line[cellColumn] = text.trim()
                        }
                    }
                    "row" -> cellColumn = -1
                }
            }
            parser.next()
        }
        return rows.entries.sortedBy { it.key }.map { it.value }
    }

    private fun parser(bytes: ByteArray): XmlPullParser {
        val factory = XmlPullParserFactory.newInstance()
        factory.isNamespaceAware = false
        return factory.newPullParser().apply {
            setInput(ByteArrayInputStream(bytes), "UTF-8")
        }
    }

    private fun columnIndex(ref: String): Int {
        var value = 0
        var seen = false
        for (ch in ref) {
            if (ch.isLetter()) {
                seen = true
                value = value * 26 + (ch.uppercaseChar() - 'A' + 1)
            } else if (seen) {
                break
            }
        }
        return if (seen) value - 1 else -1
    }
}
