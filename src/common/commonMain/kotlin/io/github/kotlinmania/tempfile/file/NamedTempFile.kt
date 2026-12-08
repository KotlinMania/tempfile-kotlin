package io.github.kotlinmania.tempfile.file

import io.github.kotlinmania.tempfile.Builder
import io.github.kotlinmania.tempfile.error.IoErrorKind
import io.github.kotlinmania.tempfile.error.IoException
import io.github.kotlinmania.tempfile.error.withErrPath
import io.github.kotlinmania.tempfile.file.imp.unix.reopen as unixReopen

/**
 * A named temporary file managed on the filesystem.
 */
public open class NamedTempFile<F>(
    private var tempPath: TempPath,
    private var fileHandle: F,
) {
    public open fun fmt(f: StringBuilder) {
        f.append("NamedTempFile(${tempPath.path()})")
    }

    public open fun fmt(): String = "NamedTempFile(${tempPath.path()})"

    public open fun path(): String = tempPath.path()

    public open fun asRef(): String = path()

    public open fun asPath(): String = path()

    public open fun close(): Result<Unit> = tempPath.close()

    public open fun drop() {
        tempPath.drop()
    }

    public open fun persist(newPath: String): Result<F> {
        val res = tempPath.persist(newPath)
        return if (res.isSuccess) {
            Result.success(fileHandle)
        } else {
            val cause = res.exceptionOrNull()
            val pathErr =
                if (cause is PathPersistError) {
                    cause
                } else {
                    PathPersistError(mapFsThrowable(cause ?: IoException(IoErrorKind.Other, "persist failed")), tempPath)
                }
            Result.failure(
                PersistError(
                    error = pathErr.error,
                    file = NamedTempFile(tempPath = pathErr.path, fileHandle = fileHandle),
                ),
            )
        }
    }

    public open fun persistNoclobber(newPath: String): Result<F> {
        val res = tempPath.persistNoclobber(newPath)
        return if (res.isSuccess) {
            Result.success(fileHandle)
        } else {
            val cause = res.exceptionOrNull()
            val pathErr =
                if (cause is PathPersistError) {
                    cause
                } else {
                    PathPersistError(
                        mapFsThrowable(cause ?: IoException(IoErrorKind.AlreadyExists, "persist failed")),
                        tempPath,
                    )
                }
            Result.failure(
                PersistError(
                    error = pathErr.error,
                    file = NamedTempFile(tempPath = pathErr.path, fileHandle = fileHandle),
                ),
            )
        }
    }

    public open fun keep(): Result<Pair<F, String>> {
        val res = tempPath.keep()
        return if (res.isSuccess) {
            Result.success(Pair(fileHandle, res.getOrThrow()))
        } else {
            val cause = res.exceptionOrNull()
            val pathErr =
                if (cause is PathPersistError) {
                    cause
                } else {
                    PathPersistError(mapFsThrowable(cause ?: IoException(IoErrorKind.Other, "keep failed")), tempPath)
                }
            Result.failure(
                PersistError(
                    error = pathErr.error,
                    file = NamedTempFile(tempPath = pathErr.path, fileHandle = fileHandle),
                ),
            )
        }
    }

    public open fun disableCleanup(disableCleanup: Boolean) {
        tempPath.disableCleanup(disableCleanup)
    }

    public open fun asFile(): F = fileHandle

    public open fun asFileMut(): F = fileHandle

    /**
     * Converts this named temporary file into an unnamed file handle, unlinking the filesystem path.
     */
    public open fun intoFile(): F {
        tempPath.drop()
        return fileHandle
    }

    /**
     * Closes the file handle and retains only the [TempPath].
     */
    public open fun intoTempPath(): TempPath = tempPath

    /**
     * Splits this [NamedTempFile] into its underlying file handle and [TempPath].
     */
    public open fun intoParts(): Pair<F, TempPath> = Pair(fileHandle, tempPath)

    override fun toString(): String = fmt()

    public companion object {
        public fun new(): Result<NamedTempFile<TempFile>> = Builder.new().tempfile()

        public fun newIn(dir: String): Result<NamedTempFile<TempFile>> = Builder.new().tempfileIn(dir)

        public fun withSuffix(suffix: String): Result<NamedTempFile<TempFile>> =
            Builder.new().suffix(suffix).tempfile()

        public fun withSuffixIn(suffix: String, dir: String): Result<NamedTempFile<TempFile>> =
            Builder.new().suffix(suffix).tempfileIn(dir)

        public fun withPrefix(prefix: String): Result<NamedTempFile<TempFile>> =
            Builder.new().prefix(prefix).tempfile()

        public fun withPrefixIn(prefix: String, dir: String): Result<NamedTempFile<TempFile>> =
            Builder.new().prefix(prefix).tempfileIn(dir)

        public fun <F> from(error: PersistError<F>): NamedTempFile<F> = error.file

        public fun <F> fromParts(file: F, path: TempPath): NamedTempFile<F> {
            if (file is TempFile && path.linkedSharedState == null) {
                path.linkedSharedState = file.shared
            }
            return NamedTempFile(tempPath = path, fileHandle = file)
        }
    }
}

public fun NamedTempFile<TempFile>.reopen(): Result<TempFile> =
    unixReopen(asFile(), path()).withErrPath { path() }

public fun NamedTempFile<TempFile>.read(buf: ByteArray): Result<Int> =
    asFileMut().read(buf).withErrPath { path() }

public fun NamedTempFile<TempFile>.readVectored(bufs: List<ByteArray>): Result<Int> =
    asFileMut().readVectored(bufs).withErrPath { path() }

public fun NamedTempFile<TempFile>.readToEnd(buf: MutableList<Byte>): Result<Int> =
    asFileMut().readToEnd(buf).withErrPath { path() }

public fun NamedTempFile<TempFile>.readAllBytes(): Result<ByteArray> =
    asFileMut().readAllBytes().withErrPath { path() }

public fun NamedTempFile<TempFile>.readToString(buf: StringBuilder): Result<Int> =
    asFileMut().readToString(buf).withErrPath { path() }

public fun NamedTempFile<TempFile>.readExact(buf: ByteArray): Result<Unit> =
    asFileMut().readExact(buf).withErrPath { path() }

public fun NamedTempFile<TempFile>.write(buf: ByteArray): Result<Int> =
    asFileMut().write(buf).withErrPath { path() }

public fun NamedTempFile<TempFile>.flush(): Result<Unit> =
    asFileMut().flush().withErrPath { path() }

public fun NamedTempFile<TempFile>.writeVectored(bufs: List<ByteArray>): Result<Int> =
    asFileMut().writeVectored(bufs).withErrPath { path() }

public fun NamedTempFile<TempFile>.writeAll(buf: ByteArray): Result<Unit> =
    asFileMut().writeAll(buf).withErrPath { path() }

public fun NamedTempFile<TempFile>.writeFmt(text: String): Result<Unit> =
    asFileMut().writeString(text).withErrPath { path() }

public fun NamedTempFile<TempFile>.seek(pos: SeekFrom): Result<Long> =
    asFileMut().seek(pos).withErrPath { path() }

public fun NamedTempFile<TempFile>.setLen(size: Long): Result<Unit> =
    asFileMut().setLen(size).withErrPath { path() }
