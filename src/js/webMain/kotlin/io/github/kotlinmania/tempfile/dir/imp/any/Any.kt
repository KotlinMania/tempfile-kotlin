// port-lint: source dir/imp/any.rs
package io.github.kotlinmania.tempfile.dir.imp.any

import io.github.kotlinmania.rustlang.alloc.io.error.new
import io.github.kotlinmania.rustlang.core.io.error.Error
import io.github.kotlinmania.rustlang.core.io.error.ErrorKind
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.std.fs.Permissions
import io.github.kotlinmania.rustlang.std.fs.createDir
import io.github.kotlinmania.rustlang.std.path.PathBuf
import io.github.kotlinmania.tempfile.dir.TempDir
import io.github.kotlinmania.tempfile.error.withErrPath

internal fun <T> notSupported(msg: String): Result<T, Error> = Result.Err<T, Error>(Error.new(ErrorKind.Other, msg))

public fun create(path: PathBuf, permissions: Permissions?, disableCleanup: Boolean): Result<TempDir, Error> {
    if ((permissions?.let({ p -> p.readonly() }) ?: false)) {
        return notSupported("changing permissions is not supported on this platform")
    }
    return createDir(path).withErrPath({ path }).map({ TempDir(path = path.intoBoxedPath(), disableCleanup = disableCleanup) })
}
