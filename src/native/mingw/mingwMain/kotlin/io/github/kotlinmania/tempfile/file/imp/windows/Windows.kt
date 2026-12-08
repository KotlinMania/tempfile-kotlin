// port-lint: source file/imp/windows.rs
package io.github.kotlinmania.tempfile.file.imp.windows

import io.github.kotlinmania.rustlang.alloc.alloc.Global
import io.github.kotlinmania.rustlang.alloc.io.error.new
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.core.io.error.Error
import io.github.kotlinmania.rustlang.core.io.error.ErrorKind
import io.github.kotlinmania.rustlang.core.ptr.constptr.read
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.slice.asPtr
import io.github.kotlinmania.rustlang.std.ffi.OsStr
import io.github.kotlinmania.rustlang.std.fs.File
import io.github.kotlinmania.rustlang.std.fs.OpenOptions
import io.github.kotlinmania.rustlang.std.fs.Permissions
import io.github.kotlinmania.rustlang.std.io.error.lastOsError
import io.github.kotlinmania.rustlang.std.os.windows.io.FromRawHandle
import io.github.kotlinmania.rustlang.std.os.windows.io.RawHandle
import io.github.kotlinmania.rustlang.std.path.Path
import io.github.kotlinmania.tempfile.NUM_RAND_CHARS
import io.github.kotlinmania.tempfile.file.asRawHandle
import io.github.kotlinmania.tempfile.util.createHelper
import io.github.kotlinmania.windowssys.windows.win32.foundation.Handle
import io.github.kotlinmania.windowssys.windows.win32.foundation.INVALID_HANDLE_VALUE
import io.github.kotlinmania.windowssys.windows.win32.storage.filesystem.FILE_ATTRIBUTE_NORMAL
import io.github.kotlinmania.windowssys.windows.win32.storage.filesystem.FILE_ATTRIBUTE_TEMPORARY
import io.github.kotlinmania.windowssys.windows.win32.storage.filesystem.FILE_FLAG_DELETE_ON_CLOSE
import io.github.kotlinmania.windowssys.windows.win32.storage.filesystem.FILE_GENERIC_READ
import io.github.kotlinmania.windowssys.windows.win32.storage.filesystem.FILE_GENERIC_WRITE
import io.github.kotlinmania.windowssys.windows.win32.storage.filesystem.FILE_SHARE_DELETE
import io.github.kotlinmania.windowssys.windows.win32.storage.filesystem.FILE_SHARE_READ
import io.github.kotlinmania.windowssys.windows.win32.storage.filesystem.FILE_SHARE_WRITE
import io.github.kotlinmania.windowssys.windows.win32.storage.filesystem.MOVEFILE_REPLACE_EXISTING
import io.github.kotlinmania.windowssys.windows.win32.storage.filesystem.MoveFileExW
import io.github.kotlinmania.windowssys.windows.win32.storage.filesystem.ReOpenFile
import io.github.kotlinmania.windowssys.windows.win32.storage.filesystem.SetFileAttributesW

internal fun toUtf16(s: Path): Vec<UShort, Global> = Vec.from(s.asOsStr().encodeWide().chain(Iter.once(0)).toList())

internal fun <T> notSupported(msg: String): Result<T, Error> = Result.Err<T, Error>(Error.new(ErrorKind.Other, msg))

public fun createNamed(path: Path, openOptions: OpenOptions, permissions: Permissions?): Result<File, Error> {
    if ((permissions?.let({ p -> p.readonly() }) ?: false)) {
        return notSupported("changing permissions is not supported on this platform")
    }
    return openOptions.createNew(true).read(true).write(true).customFlags(FILE_ATTRIBUTE_TEMPORARY).open(path)
}

public fun create(dir: Path): Result<File, Error> {
    return createHelper(dir, OsStr.new(".tmp"), OsStr.new(""), NUM_RAND_CHARS, closure@{ path ->
        val f = when (val tryResult = OpenOptions.new().createNew(true).read(true).write(true).shareMode(0).customFlags(FILE_ATTRIBUTE_TEMPORARY or FILE_FLAG_DELETE_ON_CLOSE).open(path)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return@closure Result.Err<File, Error>(tryResult.errValue()) }
        // NOTE: in theory, we could delete the file immediately (we open the file in "unix
        // semantics" mode) but this seemed to corrupt something in Windows at scale (see #339).
        // So we just rely on `FILE_FLAG_DELETE_ON_CLOSE`.
        Result.Ok<File, Error>(f)
    })
}

public fun reopen(file: File, path: Path): Result<File, Error> {
    val handle = file.asRawHandle()
    return run {
        val handle1 = ReOpenFile(((handle as Any?) as Handle), FILE_GENERIC_READ or FILE_GENERIC_WRITE, FILE_SHARE_DELETE or FILE_SHARE_READ or FILE_SHARE_WRITE, 0)
        if (handle1 == INVALID_HANDLE_VALUE) {
            Result.Err<T, Error>(Error.lastOsError())
        } else {
            Result.Ok<T, Error>(FromRawHandle.fromRawHandle(((handle1 as Any?) as RawHandle)))
        }
    }
}

public fun keep(path: Path): Result<Unit, Error> =
    run {
        val pathW = toUtf16(path)
        if (SetFileAttributesW(pathW.asPtr(), FILE_ATTRIBUTE_NORMAL) == 0) {
            Result.Err<Unit, Error>(Error.lastOsError())
        } else {
            Result.Ok<Unit, Error>(Unit)
        }
    }

public fun persist(oldPath: Path, newPath: Path, overwrite: Boolean): Result<Unit, Error> {
    return run {
        val oldPathW = toUtf16(oldPath)
        val newPathW = toUtf16(newPath)
        // Don't succeed if this fails. We don't want to claim to have successfully persisted a file
        // still marked as temporary because this file won't have the same consistency guarantees.
        if (SetFileAttributesW(oldPathW.asPtr(), FILE_ATTRIBUTE_NORMAL) == 0) {
            return Result.Err<Unit, Error>(Error.lastOsError())
        }
        var flags = 0
        if (overwrite) {
            flags = flags or MOVEFILE_REPLACE_EXISTING
        }
        if (MoveFileExW(oldPathW.asPtr(), newPathW.asPtr(), flags) == 0) {
            val e = Error.lastOsError()
            // If this fails, the temporary file is now un-hidden and no longer marked temporary
            // (slightly less efficient) but it will still work.
            SetFileAttributesW(oldPathW.asPtr(), FILE_ATTRIBUTE_TEMPORARY)
            Result.Err<Unit, Error>(e)
        } else {
            Result.Ok<Unit, Error>(Unit)
        }
    }
}
