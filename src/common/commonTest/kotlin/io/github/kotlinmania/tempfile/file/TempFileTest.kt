// port-lint: tests tests/tempfile.rs
package io.github.kotlinmania.tempfile.file

import io.github.kotlinmania.io.files.Path
import io.github.kotlinmania.io.files.SystemFileSystem
import io.github.kotlinmania.tempfile.dir.tempdir
import kotlin.test.Test
import kotlin.test.assertEquals

class TempFileTest {
    @Test
    fun testBasic() {
        val tmpfile = tempfile().getOrThrow()
        tmpfile.writeString("abcde").getOrThrow()
        tmpfile.seek(SeekFrom.Start(0)).getOrThrow()
        val buf = StringBuilder()
        tmpfile.readToString(buf).getOrThrow()
        assertEquals("abcde", buf.toString())
    }

    @Test
    fun testCleanup() {
        val tmpdir = tempdir().getOrThrow()
        try {
            run {
                val tmpfile = tempfileIn(tmpdir.path()).getOrThrow()
                tmpfile.writeString("abcde").getOrThrow()
            }
            val numFiles = SystemFileSystem.list(Path(tmpdir.path())).size
            assertEquals(0, numFiles)
        } finally {
            tmpdir.close()
        }
    }

    // Upstream test_pathological_cleaner is #[cfg(target_os = "linux")] using std::sync::mpsc::sync_channel(0)
    // and background OS thread racing 10,000 O_TMPFILE creations.
}
