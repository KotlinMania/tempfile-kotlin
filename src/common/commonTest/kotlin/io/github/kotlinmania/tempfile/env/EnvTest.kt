// port-lint: tests tests/env.rs
package io.github.kotlinmania.tempfile.env

import io.github.kotlinmania.io.files.SystemTemporaryDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EnvTest {
    @AfterTest
    fun tearDown() {
        resetTempDirForTesting()
    }

    @Test
    fun testOverrideTempDir() {
        assertEquals(SystemTemporaryDirectory.toString(), tempDir())

        val newTmp = "/tmp/override"
        assertTrue(overrideTempDir(newTmp).isSuccess)
        assertEquals(newTmp, tempDir())

        val newTmp2 = "/tmp/override2"
        val errRes = overrideTempDir(newTmp2)
        assertTrue(errRes.isFailure, "override should only be possible once")
        val err = errRes.exceptionOrNull()
        assertTrue(err is OverrideTempDirAlreadySet)
        assertEquals(newTmp, err.previouslySet)
    }
}
