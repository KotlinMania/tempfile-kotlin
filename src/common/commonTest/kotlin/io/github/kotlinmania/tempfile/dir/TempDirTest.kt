// port-lint: tests tests/tempdir.rs
package io.github.kotlinmania.tempfile.dir

import io.github.kotlinmania.io.files.Path
import io.github.kotlinmania.io.files.SystemFileSystem
import io.github.kotlinmania.tempfile.Builder
import io.github.kotlinmania.tempfile.file.TempFile
import io.github.kotlinmania.tempfile.file.fsExistsPath
import io.github.kotlinmania.tempfile.file.removeDirAll
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TempDirTest {
    private val tracked = mutableListOf<TempDir>()

    private fun track(res: Result<TempDir>): TempDir {
        val dir = res.getOrThrow()
        tracked.add(dir)
        return dir
    }

    @AfterTest
    fun cleanup() {
        for (dir in tracked) {
            dir.close()
        }
    }

    @Test
    fun testTempdir() {
        val path =
            run {
                val p = Builder.new().prefix("foobar").tempdir().getOrThrow()
                val pStr = p.path()
                assertTrue(pStr.contains("foobar"))
                assertTrue(fsExistsPath(pStr))
                p.drop()
                pStr
            }
        assertFalse(fsExistsPath(path))
    }

    @Test
    fun testPrefix() {
        val tmpdir = track(TempDir.withPrefix("prefix"))
        val name = tmpdir.path().substringAfterLast('/').substringAfterLast('\\')
        assertTrue(name.startsWith("prefix"))
    }

    @Test
    fun testSuffix() {
        val tmpdir = track(TempDir.withSuffix("suffix"))
        val name = tmpdir.path().substringAfterLast('/').substringAfterLast('\\')
        assertTrue(name.endsWith("suffix"))
    }

    @Test
    fun testCustomnamed() {
        val tmpdir =
            track(
                Builder
                    .new()
                    .prefix("prefix")
                    .suffix("suffix")
                    .randBytes(12)
                    .tempdir(),
            )
        val name = tmpdir.path().substringAfterLast('/').substringAfterLast('\\')
        assertTrue(name.startsWith("prefix"))
        assertTrue(name.endsWith("suffix"))
        assertEquals(24, name.length)
    }

    // Upstream test_rm_tempdir_threading tests Rust std::thread::spawn panic unwinding past TempDir::drop;
    // Kotlin Multiplatform does not run stack-unwinding destructors across cross-platform threads.

    @Test
    fun testTempdirKeep() {
        val path =
            run {
                val tmp = TempDir.new().getOrThrow()
                tmp.keep()
            }
        assertTrue(fsExistsPath(path))
        removeDirAll(path).getOrThrow()
        assertFalse(fsExistsPath(path))
    }

    @Test
    fun testTmpdirClose() {
        val tmp = TempDir.new().getOrThrow()
        val path = tmp.path()
        assertTrue(fsExistsPath(path))
        tmp.close().getOrThrow()
        assertFalse(fsExistsPath(path))
    }

    @Test
    fun testRecursiveCloseWithNestedFilesAndSubdirs() {
        val tmp = TempDir.new().getOrThrow()
        val rootPath = tmp.path()
        val nestedDir = "$rootPath/subA/subB"
        SystemFileSystem.createDirectories(Path(nestedDir), mustCreate = false)
        TempFile.create("$rootPath/top.txt").getOrThrow().writeString("top").getOrThrow()
        TempFile.create("$nestedDir/deep.txt").getOrThrow().writeString("deep").getOrThrow()
        assertTrue(fsExistsPath("$nestedDir/deep.txt"))

        tmp.close().getOrThrow()
        assertFalse(fsExistsPath(rootPath))
    }

    // Upstream dont_double_panic tests Rust double-panic abort avoidance during stack unwinding inside Drop::drop.

    @Test
    fun passAsAsrefPath() {
        val tempdir = track(TempDir.new())
        assertTrue(fsExistsPath(tempdir.asRef()))
        assertEquals(tempdir.path(), tempdir.asPath())
    }

    @Test
    fun testDisableCleanup() {
        for (case in 0 until 4) {
            val inBuilder = (case and 1) > 0
            val toggle = (case and 2) > 0
            val tmpdir =
                Builder
                    .new()
                    .disableCleanup(inBuilder)
                    .tempdir()
                    .getOrThrow()
            if (toggle) {
                tmpdir.disableCleanup(!inBuilder)
            }
            val path = tmpdir.path()
            tmpdir.drop()

            if (inBuilder xor toggle) {
                assertTrue(fsExistsPath(path))
                removeDirAll(path).getOrThrow()
            } else {
                assertFalse(fsExistsPath(path), "tempdir wasn't deleted")
            }
        }
    }
}
