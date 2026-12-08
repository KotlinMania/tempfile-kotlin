// port-lint: tests src/util.rs
package io.github.kotlinmania.tempfile.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UtilTest {
    @Test
    fun tmpnameComposesPrefixRandomSuffix() {
        val rng = FastrandRng(12345uL)
        val name = tmpname(rng, prefix = ".tmp", suffix = ".log", randLen = 6)
        assertTrue(name.startsWith(".tmp"), "missing prefix in $name")
        assertTrue(name.endsWith(".log"), "missing suffix in $name")
        assertEquals(".tmp".length + 6 + ".log".length, name.length)
        val random = name.substring(".tmp".length, name.length - ".log".length)
        for (c in random) {
            assertTrue(c.isLetterOrDigit(), "non-alphanumeric '$c' in $random")
        }
    }

    @Test
    fun tmpnameWithZeroRandLenJustConcatenates() {
        val rng = FastrandRng(1uL)
        assertEquals("abcXYZ", tmpname(rng, "abc", "XYZ", 0))
    }

    @Test
    fun tmpnameSeededReproducible() {
        val a = tmpname(FastrandRng(42uL), "p_", "_s", 8)
        val b = tmpname(FastrandRng(42uL), "p_", "_s", 8)
        assertEquals(a, b)
    }

    @Test
    fun isAbsolutePathRecognisesUnixAndWindowsRoots() {
        assertTrue(isAbsolutePath("/tmp"))
        assertTrue(isAbsolutePath("/"))
        assertTrue(isAbsolutePath("C:/Users"))
        assertTrue(isAbsolutePath("C:\\Users"))
        assertEquals(false, isAbsolutePath("tmp"))
        assertEquals(false, isAbsolutePath("./tmp"))
        assertEquals(false, isAbsolutePath(""))
    }

    @Test
    fun joinPathInsertsSeparator() {
        assertEquals("/tmp/x", joinPath("/tmp", "x"))
        assertEquals("/tmp/x", joinPath("/tmp/", "x"))
        assertEquals("/abs", joinPath("/tmp", "/abs"))
        assertEquals("a", joinPath("", "a"))
    }
}
