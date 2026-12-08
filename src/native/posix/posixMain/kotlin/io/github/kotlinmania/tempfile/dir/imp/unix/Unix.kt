// port-lint: source dir/imp/unix.rs
package io.github.kotlinmania.tempfile.dir.imp.unix

import io.github.kotlinmania.rustlang.core.io.error.Error
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.std.fs.DirBuilder
import io.github.kotlinmania.rustlang.std.fs.Permissions
import io.github.kotlinmania.rustlang.std.os.unix.fs.DirBuilderExt
import io.github.kotlinmania.rustlang.std.os.unix.fs.PermissionsExt
import io.github.kotlinmania.rustlang.std.path.PathBuf
import io.github.kotlinmania.tempfile.dir.TempDir
import io.github.kotlinmania.tempfile.error.withErrPath

public fun create(path: PathBuf, permissions: Permissions?, disableCleanup: Boolean): Result<TempDir, Error> {
    val dirOptions = DirBuilder.new()
    run {
        if (permissions != null) {
            val p = permissions
            dirOptions.mode(p.mode())
        }
    }
    return dirOptions.create(path).withErrPath({ path }).map({ TempDir(path = path.intoBoxedPath(), disableCleanup = disableCleanup) })
}
