// port-lint: source file/imp/unix.rs
package io.github.kotlinmania.tempfile.file.imp.unix

import io.github.kotlinmania.tempfile.NUM_RAND_CHARS
import io.github.kotlinmania.tempfile.error.IoErrorKind
import io.github.kotlinmania.tempfile.error.IoException
import io.github.kotlinmania.tempfile.file.OpenOptions
import io.github.kotlinmania.tempfile.file.Permissions
import io.github.kotlinmania.tempfile.file.TempFile
import io.github.kotlinmania.tempfile.file.fsExistsPath
import io.github.kotlinmania.tempfile.file.fsRemoveFile
import io.github.kotlinmania.tempfile.file.fsRename
import io.github.kotlinmania.tempfile.util.createHelper
import io.github.kotlinmania.tempfile.util.currentDirResult
import io.github.kotlinmania.tempfile.util.isAbsolutePath
import io.github.kotlinmania.tempfile.util.joinPath

public fun createNamed(
    path: String,
    openOptions: OpenOptions,
    permissions: Permissions?,
): Result<TempFile> {
    openOptions.read(true).write(true).createNew(true)
    val mode = permissions?.mode() ?: 384
    openOptions.mode(mode)
    return openOptions.open(path)
}

public fun createUnlinked(path: String): Result<TempFile> {
    var resolved = path
    if (!isAbsolutePath(resolved)) {
        val curDir =
            currentDirResult().getOrElse { err ->
                return Result.failure(err)
            }
        resolved = joinPath(curDir, resolved)
    }
    val file =
        createNamed(resolved, OpenOptions.new(), null).getOrElse { err ->
            return Result.failure(err)
        }
    file.shared.linkedPath = null
    fsRemoveFile(resolved)
    return Result.success(file)
}

public fun create(dir: String): Result<TempFile> = createUnix(dir)

public fun createUnix(dir: String): Result<TempFile> =
    createHelper(dir, ".tmp", "", NUM_RAND_CHARS) { path ->
        createUnlinked(path)
    }

public fun reopen(file: TempFile, path: String): Result<TempFile> {
    if (path.isEmpty() || !fsExistsPath(path) || file.shared.linkedPath != path) {
        return Result.failure(IoException(IoErrorKind.NotFound, "original tempfile has been replaced"))
    }
    file.shared.syncFromDiskIfPresent()
    return Result.success(TempFile(shared = file.shared, position = 0L, append = false))
}

public fun persist(
    oldPath: String,
    newPath: String,
    overwrite: Boolean,
): Result<Unit> = fsRename(oldPath, newPath, overwrite)

public fun keep(path: String): Result<Unit> {
    if (path.isEmpty() || !fsExistsPath(path)) {
        return Result.failure(IoException(IoErrorKind.NotFound, "temporary file does not exist: $path"))
    }
    return Result.success(Unit)
}
