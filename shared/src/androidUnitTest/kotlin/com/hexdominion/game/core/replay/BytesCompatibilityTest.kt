package com.hexdominion.game.core.replay

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.zip.CRC32
import kotlin.random.Random

/** Saves written by the Android-only build used java.io; the shared codec must match it byte for byte. */
class BytesCompatibilityTest {
    private val texts = listOf("", "Kırmızı imparatorluk sınırda yeniden konuşlandı.", "ğüşİıöç ÇÖÜ", "a\u0000b", "日本", "😀")

    @Test fun writerMatchesDataOutputStream() {
        val random = Random(7)
        val mine = ByteWriter()
        val java = ByteArrayOutputStream()
        DataOutputStream(java).use { out ->
            repeat(200) {
                val int = random.nextInt()
                val long = random.nextLong()
                val byte = random.nextInt(256)
                mine.writeInt(int); out.writeInt(int)
                mine.writeLong(long); out.writeLong(long)
                mine.writeByte(byte); out.writeByte(byte)
                mine.writeBoolean(it % 2 == 0); out.writeBoolean(it % 2 == 0)
            }
            for (text in texts) { mine.writeUTF(text); out.writeUTF(text) }
        }
        assertArrayEquals(java.toByteArray(), mine.toByteArray())
    }

    @Test fun readerReadsDataOutputStream() {
        val java = ByteArrayOutputStream()
        DataOutputStream(java).use { out ->
            out.writeInt(-123456); out.writeLong(Long.MIN_VALUE + 9); out.writeByte(200); out.writeBoolean(true)
            texts.forEach(out::writeUTF)
        }
        val reader = ByteReader(java.toByteArray())
        assertEquals(-123456, reader.readInt())
        assertEquals(Long.MIN_VALUE + 9, reader.readLong())
        assertEquals(200, reader.readUnsignedByte())
        assertEquals(true, reader.readBoolean())
        for (text in texts) assertEquals(text, reader.readUTF())
        assertEquals(0, reader.available())
        // And Java can read what the shared writer produced.
        val mine = ByteWriter().apply { texts.forEach(::writeUTF) }.toByteArray()
        DataInputStream(ByteArrayInputStream(mine)).use { input -> for (text in texts) assertEquals(text, input.readUTF()) }
    }

    @Test fun checksumMatchesJavaCrc32() {
        val random = Random(11)
        repeat(50) {
            val bytes = random.nextBytes(random.nextInt(0, 4000))
            val length = if (bytes.isEmpty()) 0 else random.nextInt(bytes.size + 1)
            val java = CRC32().apply { update(bytes, 0, length) }.value.toInt()
            assertEquals(java, Crc32.of(bytes, length))
        }
    }
}
