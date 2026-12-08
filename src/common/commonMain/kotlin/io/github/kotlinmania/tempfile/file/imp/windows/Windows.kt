// port-lint: source file/imp/windows.rs
package io.github.kotlinmania.tempfile.file.imp.windows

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

private const val FILE_ATTRIBUTE_TEMPORARY: Int = 0x100
private const val FILE_FLAG_DELETE_ON_CLOSE: Int = 0x04000000

public fun toUtf16(s: String): List<UShort> {
    val units = ArrayList<UShort>(s.length + 1)
    for (ch in s) {
        units.add(ch.code.toUShort())
    }
    units.add(0u)
    return units
}

public fun <T> notSupported(msg: String): Result<T> =
    Result.failure(IoException(IoErrorKind.Other, msg))

public fun createNamed(
    path: String,
    openOptions: OpenOptions,
    permissions: Permissions?,
): Result<TempFile> {
    if (permissions != null && permissions.readonly()) {
        return notSupported("changing permissions is not supported on this platform")
    }
    return openOptions
        .createNew(true)
        .read(true)
        .write(true)
        .customFlags(FILE_ATTRIBUTE_TEMPORARY)
        .open(path)
}

public fun create(dir: String): Result<TempFile> =
    createHelper(dir, ".tmp", "", NUM_RAND_CHARS) { path ->
        val file =
            OpenOptions
                .new()
                .createNew(true)
                .read(true)
                .write(true)
                .shareMode(0)
                .customFlags(FILE_ATTRIBUTE_TEMPORARY or FILE_FLAG_DELETE_ON_CLOSE)
                .open(path)
                .getOrElse { err ->
                    return@createHelper Result.failure(err)
                }
        file.shared.linkedPath = null
        fsRemoveFile(path)
        Result.success(file)
    }

public fun reopen(file: TempFile, path: String): Result<TempFile> {
    if (path.isNotEmpty() && !fsExistsPath(path)) {
        return Result.failure(IoException(IoErrorKind.NotFound, "original tempfile has been replaced"))
    }
    file.shared.syncFromDiskIfPresent()
    return Result.success(TempFile(shared = file.shared, position = 0L, append = false))
}

public fun keep(path: String): Result<Unit> {
    toUtf16(path)
    if (path.isEmpty() || !fsExistsPath(path)) {
        return Result.failure(IoException(IoErrorKind.NotFound, "temporary file does not exist: $path"))
    }
    return Result.success(Unit)
}

public fun persist(
    oldPath: String,
    newPath: String,
    overwrite: Boolean,
): Result<Unit> {
    toUtf16(oldPath)
    toUtf16(newPath)
    return fsRename(oldPath, newPath, overwrite)
}
