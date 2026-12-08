// port-lint: tests tests/spooled.rs
package io.github.kotlinmania.tempfile.spooled

import io.github.kotlinmania.tempfile.file.SeekFrom
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

internal fun assertSpooledSeek(t: SpooledTempFile) {
    assertEquals(26, t.write("abcdefghijklmnopqrstuvwxyz".encodeToByteArray()).getOrThrow())
    assertEquals(26L, t.streamPosition().getOrThrow())
    assertEquals(25L, t.seek(SeekFrom.Current(-1)).getOrThrow())
    assertEquals(26L, t.seek(SeekFrom.Current(1)).getOrThrow())
    assertEquals(27L, t.seek(SeekFrom.Current(1)).getOrThrow())
    assertEquals(0L, t.seek(SeekFrom.Current(-27)).getOrThrow())
    assertTrue(t.seek(SeekFrom.Current(-1)).isFailure)
    assertTrue(t.seek(SeekFrom.Current(-1245)).isFailure)

    assertEquals(0L, t.seek(SeekFrom.Start(0)).getOrThrow())
    assertEquals(1L, t.seek(SeekFrom.Start(1)).getOrThrow())
    assertEquals(26L, t.seek(SeekFrom.Start(26)).getOrThrow())
    assertEquals(27L, t.seek(SeekFrom.Start(27)).getOrThrow())

    assertEquals(26L, t.seek(SeekFrom.End(0)).getOrThrow())
    assertEquals(25L, t.seek(SeekFrom.End(-1)).getOrThrow())
    assertEquals(0L, t.seek(SeekFrom.End(-26)).getOrThrow())
    assertTrue(t.seek(SeekFrom.End(-27)).isFailure)
    assertTrue(t.seek(SeekFrom.End(-99)).isFailure)
    assertEquals(27L, t.seek(SeekFrom.End(1)).getOrThrow())
    assertEquals(27L, t.seek(SeekFrom.End(1)).getOrThrow())
}

internal fun assertSpooledSeekRead(t: SpooledTempFile) {
    assertEquals(26, t.write("abcdefghijklmnopqrstuvwxyz".encodeToByteArray()).getOrThrow())
    val buf = mutableListOf<Byte>()

    assertEquals(0, t.readToEnd(buf).getOrThrow())
    assertEquals(0, buf.size)
    buf.clear()

    assertEquals(0L, t.seek(SeekFrom.Start(0)).getOrThrow())
    assertEquals(26, t.readToEnd(buf).getOrThrow())
    assertContentEquals("abcdefghijklmnopqrstuvwxyz".encodeToByteArray(), buf.toByteArray())
    buf.clear()

    assertEquals(26L, t.streamPosition().getOrThrow())
    assertEquals(0, t.readToEnd(buf).getOrThrow())
    assertEquals(0, buf.size)
    buf.clear()

    assertEquals(5L, t.seek(SeekFrom.Start(5)).getOrThrow())
    val exactBuf = ByteArray(5)
    assertTrue(t.readExact(exactBuf).isSuccess)
    assertContentEquals("fghij".encodeToByteArray(), exactBuf)

    assertEquals(10L, t.streamPosition().getOrThrow())
    assertTrue(t.readExact(exactBuf).isSuccess)
    assertContentEquals("klmno".encodeToByteArray(), exactBuf)

    val partialBuf = ByteArray(15)
    assertEquals(11, t.read(partialBuf).getOrThrow())
    assertContentEquals("pqrstuvwxyz".encodeToByteArray(), partialBuf.copyOfRange(0, 11))

    assertTrue(t.readExact(partialBuf).isFailure)
}

internal fun assertSpooledOverwriteMiddle(t: SpooledTempFile) {
    assertEquals(26, t.write("abcdefghijklmnopqrstuvwxyz".encodeToByteArray()).getOrThrow())
    assertEquals(10L, t.seek(SeekFrom.Start(10)).getOrThrow())
    assertEquals(10, t.write("0123456789".encodeToByteArray()).getOrThrow())
    assertEquals(0L, t.seek(SeekFrom.Start(0)).getOrThrow())

    val buf = mutableListOf<Byte>()
    assertEquals(26, t.readToEnd(buf).getOrThrow())
    assertContentEquals("abcdefghij0123456789uvwxyz".encodeToByteArray(), buf.toByteArray())
}

internal fun assertSpooledSparse(t: SpooledTempFile) {
    assertEquals(5, t.write("abcde".encodeToByteArray()).getOrThrow())
    assertEquals(10L, t.seek(SeekFrom.Current(5)).getOrThrow())
    assertEquals(5, t.write("klmno".encodeToByteArray()).getOrThrow())
    assertEquals(0L, t.seek(SeekFrom.Start(0)).getOrThrow())
    val buf = mutableListOf<Byte>()
    assertEquals(15, t.readToEnd(buf).getOrThrow())
    val expected = ByteArray(15)
    "abcde".encodeToByteArray().copyInto(expected, 0)
    "klmno".encodeToByteArray().copyInto(expected, 10)
    assertContentEquals(expected, buf.toByteArray())
}

internal fun assertSpooledSetLen(t: SpooledTempFile) {
    val buf = mutableListOf<Byte>()
    assertEquals(26, t.write("abcdefghijklmnopqrstuvwxyz".encodeToByteArray()).getOrThrow())
    assertTrue(t.setLen(10).isSuccess)
    assertEquals(26L, t.streamPosition().getOrThrow())

    assertEquals(0, t.readToEnd(buf).getOrThrow())
    assertEquals(0, buf.size)
    assertEquals(26L, t.streamPosition().getOrThrow())
    buf.clear()

    assertEquals(0L, t.seek(SeekFrom.Start(0)).getOrThrow())
    assertEquals(10, t.readToEnd(buf).getOrThrow())
    assertContentEquals("abcdefghij".encodeToByteArray(), buf.toByteArray())
    buf.clear()

    assertTrue(t.setLen(40).isSuccess)
    assertEquals(10L, t.streamPosition().getOrThrow())
    assertEquals(0L, t.seek(SeekFrom.Start(0)).getOrThrow())
    assertEquals(40, t.readToEnd(buf).getOrThrow())
    val expected = ByteArray(40)
    "abcdefghij".encodeToByteArray().copyInto(expected, 0)
    assertContentEquals(expected, buf.toByteArray())
}

class SpooledBufferTest {
    @Test
    fun testSeekBuffer() {
        val t = spooledTempfile(100)
        assertSpooledSeek(t)
    }

    @Test
    fun testSeekReadBuffer() {
        val t = spooledTempfile(100)
        assertSpooledSeekRead(t)
    }

    @Test
    fun testOverwriteMiddleOfBuffer() {
        val t = spooledTempfile(100)
        assertSpooledOverwriteMiddle(t)
    }

    @Test
    fun testOverwriteAndExtendBuffer() {
        val t = spooledTempfile(100)
        assertEquals(26, t.write("abcdefghijklmnopqrstuvwxyz".encodeToByteArray()).getOrThrow())
        assertEquals(21L, t.seek(SeekFrom.End(-5)).getOrThrow())
        assertEquals(10, t.write("0123456789".encodeToByteArray()).getOrThrow())
        assertEquals(0L, t.seek(SeekFrom.Start(0)).getOrThrow())
        val buf = mutableListOf<Byte>()
        assertEquals(31, t.readToEnd(buf).getOrThrow())
        assertContentEquals("abcdefghijklmnopqrstu0123456789".encodeToByteArray(), buf.toByteArray())
        assertFalse(t.isRolled())
    }

    @Test
    fun testSparseBuffer() {
        val t = spooledTempfile(100)
        assertSpooledSparse(t)
    }

    @Test
    fun testSetLenBuffer() {
        val t = spooledTempfile(100)
        assertSpooledSetLen(t)
    }

    @Test
    fun testWriteOverflow() {
        val t = spooledTempfile(10)
        t.seek(SeekFrom.Start(Long.MAX_VALUE)).getOrThrow()
        assertTrue(t.write("abcde".encodeToByteArray()).isFailure)
    }

    // Upstream test_set_len_truncation is #[cfg(target_pointer_width = "32")]; all 32-bit targets are retired.
}
