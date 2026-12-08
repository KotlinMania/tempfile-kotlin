// port-lint: tests tests/namedtempfile.rs
package io.github.kotlinmania.tempfile.file

import io.github.kotlinmania.tempfile.Builder
import io.github.kotlinmania.tempfile.dir.tempdir
import io.github.kotlinmania.tempfile.env.tempDir
import io.github.kotlinmania.tempfile.error.IoErrorKind
import io.github.kotlinmania.tempfile.error.IoException
import io.github.kotlinmania.tempfile.util.FastrandRng
import io.github.kotlinmania.tempfile.util.currentDirResult
import io.github.kotlinmania.tempfile.util.joinPath
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NamedTempFileTest {
    @Test
    fun testPrefix() {
        val tmpfile = NamedTempFile.withPrefix("prefix").getOrThrow()
        try {
            val name = tmpfile.path().substringAfterLast('/').substringAfterLast('\\')
            assertTrue(name.startsWith("prefix"))
        } finally {
            tmpfile.close()
        }
    }

    @Test
    fun testSuffix() {
        val tmpfile = NamedTempFile.withSuffix("suffix").getOrThrow()
        try {
            val name = tmpfile.path().substringAfterLast('/').substringAfterLast('\\')
            assertTrue(name.endsWith("suffix"))
        } finally {
            tmpfile.close()
        }
    }

    @Test
    fun testBasic() {
        val tmpfile = NamedTempFile.new().getOrThrow()
        try {
            tmpfile.writeFmt("abcde").getOrThrow()
            tmpfile.seek(SeekFrom.Start(0)).getOrThrow()
            val buf = StringBuilder()
            tmpfile.readToString(buf).getOrThrow()
            assertEquals("abcde", buf.toString())
        } finally {
            tmpfile.close()
        }
    }

    @Test
    fun testDeleted() {
        val tmpfile = NamedTempFile.new().getOrThrow()
        val path = tmpfile.path()
        assertTrue(fsExistsPath(path))
        tmpfile.drop()
        assertFalse(fsExistsPath(path))
    }

    @Test
    fun testPersist() {
        val tmpfile = NamedTempFile.new().getOrThrow()
        val oldPath = tmpfile.path()
        val persistPath = joinPath(tempDir(), "persisted_temporary_file_${FastrandRng.new().nextU64()}")
        tmpfile.writeFmt("abcde").getOrThrow()
        try {
            run {
                assertTrue(fsExistsPath(oldPath))
                val f = tmpfile.persist(persistPath).getOrThrow()
                assertFalse(fsExistsPath(oldPath))

                f.seek(SeekFrom.Start(0)).getOrThrow()
                val buf = StringBuilder()
                f.readToString(buf).getOrThrow()
                assertEquals("abcde", buf.toString())
            }
            run {
                val f = TempFile.open(persistPath).getOrThrow()
                f.seek(SeekFrom.Start(0)).getOrThrow()
                val buf = StringBuilder()
                f.readToString(buf).getOrThrow()
                assertEquals("abcde", buf.toString())
            }
        } finally {
            fsRemoveFile(persistPath)
        }
    }

    @Test
    fun testPersistNoclobber() {
        var tmpfile = NamedTempFile.new().getOrThrow()
        val oldPath = tmpfile.path()
        val persistTarget = NamedTempFile.new().getOrThrow()
        val persistPath = persistTarget.path()
        tmpfile.writeFmt("abcde").getOrThrow()
        assertTrue(fsExistsPath(oldPath))
        try {
            val originalHandle = tmpfile.asFile()
            val errRes = tmpfile.persistNoclobber(persistPath)
            assertTrue(errRes.isFailure)
            val persistErr = errRes.exceptionOrNull()
            assertTrue(persistErr is PersistError<*>)
            tmpfile = NamedTempFile.fromParts(originalHandle, persistErr.file.intoTempPath())
            assertTrue(fsExistsPath(oldPath))
            persistTarget.close().getOrThrow()

            tmpfile.persistNoclobber(persistPath).getOrThrow()
            val f = TempFile.open(persistPath).getOrThrow()
            f.seek(SeekFrom.Start(0)).getOrThrow()
            val buf = StringBuilder()
            f.readToString(buf).getOrThrow()
            assertEquals("abcde", buf.toString())
        } finally {
            fsRemoveFile(persistPath)
            tmpfile.close()
        }
    }

    @Test
    fun testCustomnamed() {
        val tmpfile =
            Builder
                .new()
                .prefix("tmp")
                .suffix(".rs")
                .randBytes(12)
                .tempfile()
                .getOrThrow()
        try {
            val name = tmpfile.path().substringAfterLast('/').substringAfterLast('\\')
            assertTrue(name.startsWith("tmp"))
            assertTrue(name.endsWith(".rs"))
            assertEquals(18, name.length)
        } finally {
            tmpfile.close()
        }
    }

    @Test
    fun testAppend() {
        val tmpfile = Builder.new().append(true).tempfile().getOrThrow()
        try {
            tmpfile.writeAll("a".encodeToByteArray()).getOrThrow()
            tmpfile.seek(SeekFrom.Start(0)).getOrThrow()
            tmpfile.writeAll("b".encodeToByteArray()).getOrThrow()

            tmpfile.seek(SeekFrom.Start(0)).getOrThrow()
            val buf = ByteArray(1)
            tmpfile.readExact(buf).getOrThrow()
            assertContentEquals("a".encodeToByteArray(), buf)
        } finally {
            tmpfile.close()
        }
    }

    @Test
    fun testReopen() {
        val source = NamedTempFile.new().getOrThrow()
        val first = source.reopen().getOrThrow()
        val second = source.reopen().getOrThrow()
        source.drop()

        first.writeString("abcde").getOrThrow()
        val buf = StringBuilder()
        second.readToString(buf).getOrThrow()
        assertEquals("abcde", buf.toString())
    }

    @Test
    fun testIntoFile() {
        val file = NamedTempFile.new().getOrThrow()
        val path = file.path()
        file.writeFmt("abcde").getOrThrow()

        assertTrue(fsExistsPath(path))
        val unlinked = file.intoFile()
        assertFalse(fsExistsPath(path))

        unlinked.seek(SeekFrom.Start(0)).getOrThrow()
        val buf = StringBuilder()
        unlinked.readToString(buf).getOrThrow()
        assertEquals("abcde", buf.toString())
    }

    @Test
    fun testImmut() {
        val tmpfile = NamedTempFile.new().getOrThrow()
        try {
            tmpfile.writeAll("abcde".encodeToByteArray()).getOrThrow()
            tmpfile.seek(SeekFrom.Start(0)).getOrThrow()
            val buf = StringBuilder()
            tmpfile.readToString(buf).getOrThrow()
            assertEquals("abcde", buf.toString())
        } finally {
            tmpfile.close()
        }
    }

    @Test
    fun testTemppath() {
        val tmpfile = NamedTempFile.new().getOrThrow()
        tmpfile.writeFmt("abcde").getOrThrow()
        val path = tmpfile.intoTempPath()
        try {
            assertTrue(fsIsFile(path.path()))
        } finally {
            path.close()
        }
    }

    @Test
    fun testTemppathPersist() {
        val tmpfile = NamedTempFile.new().getOrThrow()
        tmpfile.writeFmt("abcde").getOrThrow()
        val tmppath = tmpfile.intoTempPath()
        val oldPath = tmppath.path()
        val persistPath = joinPath(tempDir(), "persisted_temppath_${FastrandRng.new().nextU64()}")
        try {
            assertTrue(fsExistsPath(oldPath))
            tmppath.persist(persistPath).getOrThrow()
            assertFalse(fsExistsPath(oldPath))

            val f = TempFile.open(persistPath).getOrThrow()
            f.seek(SeekFrom.Start(0)).getOrThrow()
            val buf = StringBuilder()
            f.readToString(buf).getOrThrow()
            assertEquals("abcde", buf.toString())
        } finally {
            fsRemoveFile(persistPath)
        }
    }

    @Test
    fun testTemppathPersistNoclobber() {
        val tmpfile = NamedTempFile.new().getOrThrow()
        tmpfile.writeFmt("abcde").getOrThrow()
        var tmppath = tmpfile.intoTempPath()
        val oldPath = tmppath.path()
        val persistTarget = NamedTempFile.new().getOrThrow()
        val persistPath = persistTarget.path()
        assertTrue(fsExistsPath(oldPath))
        try {
            val errRes = tmppath.persistNoclobber(persistPath)
            assertTrue(errRes.isFailure)
            val pathErr = errRes.exceptionOrNull() as PathPersistError
            tmppath = TempPath.from(pathErr)
            assertTrue(fsExistsPath(oldPath))
            persistTarget.close().getOrThrow()

            tmppath.persistNoclobber(persistPath).getOrThrow()
            val f = TempFile.open(persistPath).getOrThrow()
            f.seek(SeekFrom.Start(0)).getOrThrow()
            val buf = StringBuilder()
            f.readToString(buf).getOrThrow()
            assertEquals("abcde", buf.toString())
        } finally {
            fsRemoveFile(persistPath)
            tmppath.close()
        }
    }

    @Test
    fun tempPathFromExisting() {
        val tmpDir = tempdir().getOrThrow()
        try {
            val tmpFilePath1 = joinPath(tmpDir.path(), "testfile1")
            val tmpFilePath2 = joinPath(tmpDir.path(), "testfile2")

            TempFile.create(tmpFilePath1).getOrThrow()
            assertTrue(fsExistsPath(tmpFilePath1), "Test file 1 hasn't been created")

            TempFile.create(tmpFilePath2).getOrThrow()
            assertTrue(fsExistsPath(tmpFilePath2), "Test file 2 hasn't been created")

            val tmpPath = TempPath.tryFromPath(tmpFilePath1).getOrThrow()
            assertTrue(fsExistsPath(tmpFilePath1), "Test file has been deleted before dropping TempPath")

            tmpPath.drop()
            assertFalse(fsExistsPath(tmpFilePath1), "Test file exists after dropping TempPath")
            assertTrue(fsExistsPath(tmpFilePath2), "Test file 2 has been deleted before dropping TempDir")
        } finally {
            tmpDir.close().getOrThrow()
        }
    }

    // Upstream test_temp_path_resolve_missing_cwd, test_change_dir, and test_change_dir_make mutate
    // the OS process working directory via std::env::set_current_dir, which JVM/WASI/JS runtimes do not support.

    @Test
    fun testTempPathResolveExistingCwd() {
        val cwd = currentDirResult().getOrThrow()
        val resolved = TempPath.tryFromPath("foo").getOrThrow()
        assertEquals(joinPath(cwd, "foo"), resolved.path())
        assertTrue(TempPath.tryFromPath("").isFailure, "empty paths should fail")
    }

    @Test
    fun testWriteAfterClose() {
        val tmppath = NamedTempFile.new().getOrThrow().intoTempPath()
        val targetPath = tmppath.path()
        try {
            TempFile.create(targetPath).getOrThrow().writeAll("test".encodeToByteArray()).getOrThrow()
            assertTrue(fsExistsPath(targetPath))
        } finally {
            tmppath.close()
        }
    }

    @Test
    fun testIntoParts() {
        val file = NamedTempFile.new().getOrThrow()
        file.writeFmt("abcd").getOrThrow()
        val (handle, tempPath) = file.intoParts()
        val path = tempPath.path()

        assertTrue(fsExistsPath(path))
        tempPath.drop()
        assertFalse(fsExistsPath(path))

        handle.writeString("efgh").getOrThrow()
        handle.seek(SeekFrom.Start(0)).getOrThrow()
        val buf = StringBuilder()
        handle.readToString(buf).getOrThrow()
        assertEquals("abcdefgh", buf.toString())
    }

    @Test
    fun testFromParts() {
        val file = NamedTempFile.new().getOrThrow()
        file.writeFmt("abcd").getOrThrow()
        val (handle, tempPath) = file.intoParts()
        val rebuilt = NamedTempFile.fromParts(handle, tempPath)
        try {
            assertTrue(fsExistsPath(rebuilt.path()))
        } finally {
            rebuilt.close()
        }
    }

    @Test
    fun testKeep() {
        val tmpfile = NamedTempFile.new().getOrThrow()
        tmpfile.writeFmt("abcde").getOrThrow()
        val (f, tempPath) = tmpfile.intoParts()
        val keptPath = tempPath.keep().getOrThrow()
        try {
            assertTrue(fsExistsPath(keptPath))
            f.seek(SeekFrom.Start(0)).getOrThrow()
            val buf = StringBuilder()
            f.readToString(buf).getOrThrow()
            assertEquals("abcde", buf.toString())

            val f2 = TempFile.open(keptPath).getOrThrow()
            f2.seek(SeekFrom.Start(0)).getOrThrow()
            val buf2 = StringBuilder()
            f2.readToString(buf2).getOrThrow()
            assertEquals("abcde", buf2.toString())
        } finally {
            fsRemoveFile(keptPath).getOrThrow()
        }
    }

    @Test
    fun testDisableCleanup() {
        for (case in 0 until 4) {
            val inBuilder = (case and 1) > 0
            val toggle = (case and 2) > 0
            val tmpfile =
                Builder
                    .new()
                    .disableCleanup(inBuilder)
                    .tempfile()
                    .getOrThrow()
            tmpfile.writeFmt("abcde").getOrThrow()
            if (toggle) {
                tmpfile.disableCleanup(!inBuilder)
            }
            val path = tmpfile.path()
            tmpfile.drop()

            if (inBuilder xor toggle) {
                val f = TempFile.open(path).getOrThrow()
                val buf = StringBuilder()
                f.readToString(buf).getOrThrow()
                assertEquals("abcde", buf.toString())
                fsRemoveFile(path).getOrThrow()
            } else {
                assertFalse(fsExistsPath(path), "tempfile wasn't deleted")
            }
        }
    }

    @Test
    fun testMake() {
        val tmpfile = Builder.new().make { path -> TempFile.create(path) }.getOrThrow()
        try {
            assertTrue(fsIsFile(tmpfile.path()))
        } finally {
            tmpfile.close()
        }
    }

    @Test
    fun testMakeIn() {
        val tmpDir = tempdir().getOrThrow()
        try {
            val tmpfile =
                Builder
                    .new()
                    .makeIn(tmpDir.path()) { path -> TempFile.create(path) }
                    .getOrThrow()
            try {
                assertTrue(fsIsFile(tmpfile.path()))
                assertTrue(tmpfile.path().startsWith(tmpDir.path()))
            } finally {
                tmpfile.close()
            }
        } finally {
            tmpDir.close()
        }
    }

    @Test
    fun testMakeFnmut() {
        var count = 0
        val tmpfile =
            Builder
                .new()
                .make { path ->
                    count += 1
                    TempFile.create(path)
                }.getOrThrow()
        try {
            assertTrue(count >= 1)
            assertTrue(fsIsFile(tmpfile.path()))
        } finally {
            tmpfile.close()
        }
    }

    // Upstream test_make_uds and test_make_uds_conflict bind std::os::unix::net::UnixListener sockets,
    // which are Unix-only stdlib socket primitives outside multiplatform commonTest.

    @Test
    fun testReseed() {
        FastrandRng.seedGlobal(42uL)
        var attempts = 0
        val createdFiles = mutableListOf<NamedTempFile<TempFile>>()
        try {
            val firstRes =
                Builder.new().make { path ->
                    if (attempts == 5) {
                        Result.failure(IoException(IoErrorKind.Other, "stop!"))
                    } else {
                        attempts += 1
                        val f =
                            TempFile
                                .options()
                                .write(true)
                                .createNew(true)
                                .open(path)
                                .getOrThrow()
                        createdFiles.add(
                            NamedTempFile.fromParts(
                                f,
                                TempPath.tryFromPath(path).getOrThrow(),
                            ),
                        )
                        Result.failure(IoException(IoErrorKind.AlreadyExists, "fake!"))
                    }
                }
            assertTrue(firstRes.isFailure)
            assertEquals(5, attempts)

            attempts = 0
            FastrandRng.seedGlobal(42uL)
            val resolved =
                Builder
                    .new()
                    .make { path ->
                        attempts += 1
                        TempFile
                            .options()
                            .write(true)
                            .createNew(true)
                            .open(path)
                    }.getOrThrow()
            try {
                assertEquals(4, attempts)
            } finally {
                resolved.close()
            }
        } finally {
            for (f in createdFiles) {
                f.close()
            }
        }
    }
}
