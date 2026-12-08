// port-lint: source dir/imp/any.rs
package io.github.kotlinmania.tempfile.dir.imp.any

import io.github.kotlinmania.tempfile.dir.TempDir
import io.github.kotlinmania.tempfile.error.IoErrorKind
import io.github.kotlinmania.tempfile.error.IoException
import io.github.kotlinmania.tempfile.error.withErrPath
import io.github.kotlinmania.tempfile.file.Permissions
import io.github.kotlinmania.tempfile.file.fsCreateDirSingle

public fun <T> notSupported(msg: String): Result<T> =
    Result.failure(IoException(IoErrorKind.Other, msg))

public fun create(
    path: String,
    permissions: Permissions?,
    disableCleanup: Boolean,
): Result<TempDir> {
    if (permissions != null && permissions.readonly()) {
        return notSupported("changing permissions is not supported on this platform")
    }
    return fsCreateDirSingle(path)
        .withErrPath { path }
        .map { TempDir(pathValue = path, disableCleanup = disableCleanup) }
}
