package io.github.kotlinmania.tempfile.file

import io.github.kotlinmania.rustlang.core.mem.forget
import io.github.kotlinmania.tempfile.error.IoErrorKind
import io.github.kotlinmania.tempfile.error.IoException
import io.github.kotlinmania.tempfile.error.withErrPath
import io.github.kotlinmania.tempfile.file.imp.unix.keep as unixKeep
import io.github.kotlinmania.tempfile.file.imp.unix.persist as unixPersist
import io.github.kotlinmania.tempfile.util.currentDirResult
import io.github.kotlinmania.tempfile.util.isAbsolutePath
import io.github.kotlinmania.tempfile.util.joinPath

/**
 * A path to a named temporary file without an open file handle.
 */
public open class TempPath internal constructor(
    private var pathValue: String,
    public var disableCleanup: Boolean = false,
    internal var linkedSharedState: TempFileSharedState? = null,
) {
    public constructor(
        path: String,
        disableCleanup: Boolean = false,
    ) : this(pathValue = path, disableCleanup = disableCleanup, linkedSharedState = null)

    public open fun path(): String = pathValue

    public open fun deref(): String = pathValue

    public open fun asRef(): String = pathValue

    public open fun asPath(): String = pathValue

    public open fun asRefOsStr(): String = pathValue

    /**
     * Close and remove the temporary file on disk.
     */
    public open fun close(): Result<Unit> {
        val target = pathValue
        if (target.isEmpty()) {
            return Result.success(Unit)
        }
        val state = linkedSharedState
        if (state != null && state.linkedPath == target) {
            state.linkedPath = null
        }
        val result = fsRemoveFile(target).withErrPath { target }
        pathValue = ""
        forget(this)
        return result
    }

    /**
     * Persist the temporary file at [newPath], replacing any existing file.
     */
    public open fun persist(newPath: String): Result<Unit> {
        val target = pathValue
        val res = unixPersist(target, newPath, true)
        return if (res.isSuccess) {
            val state = linkedSharedState
            if (state != null && state.linkedPath == target) {
                state.linkedPath = newPath
            }
            pathValue = ""
            forget(this)
            Result.success(Unit)
        } else {
            val ioErr = mapFsThrowable(res.exceptionOrNull() ?: IoException(IoErrorKind.Other, "persist failed"))
            Result.failure(PathPersistError(error = ioErr, path = this))
        }
    }

    /**
     * Persist the temporary file at [newPath] if and only if no file exists there.
     */
    public open fun persistNoclobber(newPath: String): Result<Unit> {
        val target = pathValue
        val res = unixPersist(target, newPath, false)
        return if (res.isSuccess) {
            val state = linkedSharedState
            if (state != null && state.linkedPath == target) {
                state.linkedPath = newPath
            }
            pathValue = ""
            forget(this)
            Result.success(Unit)
        } else {
            val ioErr =
                mapFsThrowable(res.exceptionOrNull() ?: IoException(IoErrorKind.AlreadyExists, "persist failed"))
            Result.failure(PathPersistError(error = ioErr, path = this))
        }
    }

    /**
     * Keep the temporary file from being deleted without moving it.
     */
    public open fun keep(): Result<String> {
        val target = pathValue
        val res = unixKeep(target)
        return if (res.isSuccess) {
            disableCleanup(true)
            pathValue = ""
            Result.success(target)
        } else {
            val ioErr = mapFsThrowable(res.exceptionOrNull() ?: IoException(IoErrorKind.Other, "keep failed"))
            Result.failure(PathPersistError(error = ioErr, path = this))
        }
    }

    public open fun disableCleanup(disableCleanup: Boolean) {
        this.disableCleanup = disableCleanup
    }

    public open fun fmt(f: StringBuilder) {
        f.append(pathValue)
    }

    public open fun fmt(): String = pathValue

    public open fun drop() {
        val target = pathValue
        if (!disableCleanup && target.isNotEmpty()) {
            val state = linkedSharedState
            if (state != null && state.linkedPath == target) {
                state.linkedPath = null
            }
            pathValue = ""
            fsRemoveFile(target)
        }
    }

    override fun toString(): String = pathValue

    public companion object {
        public fun from(error: PathPersistError): TempPath = error.path

        @Deprecated("use TempPath.tryFromPath", ReplaceWith("tryFromPath(path)"))
        public fun fromPath(path: String): TempPath {
            var resolved = path
            if (resolved.isNotEmpty() && !isAbsolutePath(resolved)) {
                val curDir = currentDirResult().getOrNull()
                if (curDir != null) {
                    resolved = joinPath(curDir, resolved)
                }
            }
            return TempPath(pathValue = resolved, disableCleanup = false)
        }

        public fun tryFromPath(path: String): Result<TempPath> {
            var resolved = path
            if (!isAbsolutePath(resolved)) {
                if (resolved.isEmpty()) {
                    return Result.failure(
                        IoException(IoErrorKind.InvalidInput, "cannot construct a TempPath from an empty path"),
                    )
                }
                val cwd =
                    currentDirResult().getOrElse { err ->
                        return Result.failure(err)
                    }
                resolved = joinPath(cwd, resolved)
            }
            return Result.success(TempPath(pathValue = resolved, disableCleanup = false))
        }

        internal fun new(
            path: String,
            disableCleanup: Boolean,
            linkedSharedState: TempFileSharedState? = null,
        ): TempPath =
            TempPath(
                pathValue = path,
                disableCleanup = disableCleanup,
                linkedSharedState = linkedSharedState,
            )
    }
}
