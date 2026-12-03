package com.hexdominion.game.core.replay

/**
 * Big-endian writer producing exactly the bytes of java.io.DataOutputStream for the calls
 * the replay codec makes, so saves written before the multiplatform move still load.
 */
internal class ByteWriter {
    private var data = ByteArray(256)
    var size = 0
        private set

    private fun ensure(extra: Int) {
        if (size + extra > data.size) data = data.copyOf(maxOf(data.size * 2, size + extra))
    }

    fun writeByte(value: Int) {
        ensure(1)
        data[size++] = value.toByte()
    }

    fun writeBoolean(value: Boolean) = writeByte(if (value) 1 else 0)

    fun writeShort(value: Int) {
        writeByte(value ushr 8)
        writeByte(value)
    }

    fun writeInt(value: Int) {
        for (shift in intArrayOf(24, 16, 8, 0)) writeByte(value ushr shift)
    }

    fun writeLong(value: Long) {
        for (shift in 56 downTo 0 step 8) writeByte((value ushr shift).toInt())
    }

    /** Java's modified UTF-8: a two-byte length, then 1–3 bytes per UTF-16 unit. */
    fun writeUTF(value: String) {
        val encoded = ByteWriter()
        for (char in value) {
            val code = char.code
            when {
                code in 0x01..0x7F -> encoded.writeByte(code)
                code <= 0x7FF -> {
                    encoded.writeByte(0xC0 or (code shr 6))
                    encoded.writeByte(0x80 or (code and 0x3F))
                }
                else -> {
                    encoded.writeByte(0xE0 or (code shr 12))
                    encoded.writeByte(0x80 or ((code shr 6) and 0x3F))
                    encoded.writeByte(0x80 or (code and 0x3F))
                }
            }
        }
        require(encoded.size <= 0xFFFF)
        writeShort(encoded.size)
        writeBytes(encoded.toByteArray())
    }

    fun writeBytes(bytes: ByteArray) {
        ensure(bytes.size)
        bytes.copyInto(data, size)
        size += bytes.size
    }

    fun toByteArray(): ByteArray = data.copyOf(size)
}

/** Reads what [ByteWriter] wrote; running past the end throws IllegalArgumentException. */
internal class ByteReader(private val data: ByteArray, private var position: Int = 0, private val end: Int = data.size) {
    fun available(): Int = end - position

    fun readUnsignedByte(): Int {
        require(position < end) { "Unexpected end of data" }
        return data[position++].toInt() and 0xFF
    }

    fun readByte(): Int = readUnsignedByte().toByte().toInt()
    fun readBoolean(): Boolean = readUnsignedByte() != 0
    fun readUnsignedShort(): Int = (readUnsignedByte() shl 8) or readUnsignedByte()

    fun readInt(): Int {
        var value = 0
        repeat(4) { value = (value shl 8) or readUnsignedByte() }
        return value
    }

    fun readLong(): Long {
        var value = 0L
        repeat(8) { value = (value shl 8) or readUnsignedByte().toLong() }
        return value
    }

    fun readUTF(): String {
        val length = readUnsignedShort()
        require(length <= available())
        val stop = position + length
        val out = StringBuilder()
        while (position < stop) {
            val first = readUnsignedByte()
            val code = when (first shr 4) {
                in 0..7 -> first
                12, 13 -> ((first and 0x1F) shl 6) or continuation()
                14 -> ((first and 0x0F) shl 12) or (continuation() shl 6) or continuation()
                else -> throw IllegalArgumentException("Malformed text")
            }
            out.append(code.toChar())
        }
        require(position == stop) { "Malformed text" }
        return out.toString()
    }

    private fun continuation(): Int {
        val next = readUnsignedByte()
        require(next and 0xC0 == 0x80) { "Malformed text" }
        return next and 0x3F
    }
}

/** CRC-32 (IEEE 802.3), the same value java.util.zip.CRC32 reports. */
internal object Crc32 {
    private val table = IntArray(256) { index ->
        var value = index
        repeat(8) { value = if (value and 1 != 0) (value ushr 1) xor 0xEDB88320.toInt() else value ushr 1 }
        value
    }

    fun of(bytes: ByteArray, length: Int = bytes.size): Int {
        var crc = -1
        for (index in 0 until length) crc = table[(crc xor bytes[index].toInt()) and 0xFF] xor (crc ushr 8)
        return crc.inv()
    }
}
