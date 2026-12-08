// port-lint: tests tests/spooled.rs
package io.github.kotlinmania.tempfile.spooled

import io.github.kotlinmania.tempfile.env.tempDir
import io.github.kotlinmania.tempfile.file.SeekFrom
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SpooledDiskTest {
    @Test
    fun testAutomaticRollover() {
        val t = spooledTempfile(10)
        val buf = mutableListOf<Byte>()

        assertFalse(t.isRolled())
        assertEquals(0L, t.streamPosition().getOrThrow())
        assertEquals(0, t.readToEnd(buf).getOrThrow())
        assertEquals(0, buf.size)
        buf.clear()

        assertEquals(5, t.write("abcde".encodeToByteArray()).getOrThrow())
        assertFalse(t.isRolled())
        assertEquals(0L, t.seek(SeekFrom.Start(0)).getOrThrow())
        assertEquals(5, t.readToEnd(buf).getOrThrow())
        assertContentEquals("abcde".encodeToByteArray(), buf.toByteArray())

        assertEquals(10, t.write("fghijklmno".encodeToByteArray()).getOrThrow())
        assertEquals(15L, t.streamPosition().getOrThrow())
        assertTrue(t.isRolled())
    }

    @Test
    fun testCustomDir() {
        run {
            val t = spooledTempfileIn(10, tempDir())
            assertTrue(t.roll().isSuccess, "failed to roll temp file in a specified directory")
        }
        run {
            val t = spooledTempfileIn(10, "/does-not-exist/")
            assertTrue(t.roll().isFailure, "should fail to roll the temporary file into a nonexistent tempdir")
        }
    }

    @Test
    fun testExplicitRollover() {
        val t = SpooledTempFile.new(100)
        assertEquals(26, t.write("abcdefghijklmnopqrstuvwxyz".encodeToByteArray()).getOrThrow())
        assertEquals(26L, t.streamPosition().getOrThrow())
        assertFalse(t.isRolled())

        assertTrue(t.roll().isSuccess)
        assertTrue(t.isRolled())
        assertEquals(26L, t.streamPosition().getOrThrow())

        val buf = mutableListOf<Byte>()
        assertEquals(0, t.readToEnd(buf).getOrThrow())
        assertEquals(0, buf.size)
        buf.clear()

        assertEquals(0L, t.seek(SeekFrom.Start(0)).getOrThrow())
        assertEquals(26, t.readToEnd(buf).getOrThrow())
        assertContentEquals("abcdefghijklmnopqrstuvwxyz".encodeToByteArray(), buf.toByteArray())
        assertEquals(26L, t.streamPosition().getOrThrow())
    }

    @Test
    fun testSeekFile() {
        val t = SpooledTempFile.new(10)
        assertSpooledSeek(t)
    }

    @Test
    fun testSeekReadFile() {
        val t = SpooledTempFile.new(10)
        assertSpooledSeekRead(t)
    }

    @Test
    fun testOverwriteMiddleOfFile() {
        val t = SpooledTempFile.new(10)
        assertSpooledOverwriteMiddle(t)
    }

    @Test
    fun testOverwriteAndExtendRollover() {
        val t = SpooledTempFile.new(20)
        assertEquals(15, t.write("abcdefghijklmno".encodeToByteArray()).getOrThrow())
        assertFalse(t.isRolled())
        assertEquals(10L, t.seek(SeekFrom.End(-5)).getOrThrow())
        assertEquals(10L, t.streamPosition().getOrThrow())
        assertFalse(t.isRolled())
        assertEquals(20, t.write("0123456789)!@#$%^&*(".encodeToByteArray()).getOrThrow())
        assertTrue(t.isRolled())
        assertEquals(30L, t.streamPosition().getOrThrow())
        val buf = mutableListOf<Byte>()
        assertEquals(0L, t.seek(SeekFrom.Start(0)).getOrThrow())
        assertEquals(30, t.readToEnd(buf).getOrThrow())
        assertContentEquals("abcdefghij0123456789)!@#$%^&*(".encodeToByteArray(), buf.toByteArray())
    }

    @Test
    fun testSparseFile() {
        val t = SpooledTempFile.new(1)
        assertSpooledSparse(t)
    }

    @Test
    fun testSparseWriteRollover() {
        val t = spooledTempfile(10)
        assertEquals(5, t.write("abcde".encodeToByteArray()).getOrThrow())
        assertFalse(t.isRolled())
        assertEquals(10L, t.seek(SeekFrom.Current(5)).getOrThrow())
        assertFalse(t.isRolled())
        assertEquals(5, t.write("klmno".encodeToByteArray()).getOrThrow())
        assertTrue(t.isRolled())
        assertEquals(0L, t.seek(SeekFrom.Start(0)).getOrThrow())
        val buf = mutableListOf<Byte>()
        assertEquals(15, t.readToEnd(buf).getOrThrow())
        val expected = ByteArray(15)
        "abcde".encodeToByteArray().copyInto(expected, 0)
        "klmno".encodeToByteArray().copyInto(expected, 10)
        assertContentEquals(expected, buf.toByteArray())
    }

    @Test
    fun testSetLenFile() {
        val t = SpooledTempFile.new(10)
        assertSpooledSetLen(t)
    }

    @Test
    fun testSetLenRollover() {
        val buf = mutableListOf<Byte>()
        val t = spooledTempfile(10)
        assertEquals(5, t.write("abcde".encodeToByteArray()).getOrThrow())
        assertFalse(t.isRolled())
        assertEquals(5L, t.streamPosition().getOrThrow())

        assertEquals(0L, t.seek(SeekFrom.Start(0)).getOrThrow())
        assertEquals(5, t.readToEnd(buf).getOrThrow())
        assertContentEquals("abcde".encodeToByteArray(), buf.toByteArray())
        assertEquals(5L, t.streamPosition().getOrThrow())
        buf.clear()

        assertTrue(t.setLen(20).isSuccess)
        assertTrue(t.isRolled())
        assertEquals(5L, t.streamPosition().getOrThrow())
        assertEquals(0L, t.seek(SeekFrom.Start(0)).getOrThrow())
        assertEquals(20, t.readToEnd(buf).getOrThrow())
        val expected = ByteArray(20)
        "abcde".encodeToByteArray().copyInto(expected, 0)
        assertContentEquals(expected, buf.toByteArray())
    }
}
