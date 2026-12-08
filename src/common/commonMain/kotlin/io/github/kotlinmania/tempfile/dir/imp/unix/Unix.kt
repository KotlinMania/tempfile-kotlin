// port-lint: source dir/imp/unix.rs
package io.github.kotlinmania.tempfile.dir.imp.unix

import io.github.kotlinmania.tempfile.dir.TempDir
import io.github.kotlinmania.tempfile.error.withErrPath
import io.github.kotlinmania.tempfile.file.Permissions
import io.github.kotlinmania.tempfile.file.fsCreateDirSingle

public fun create(
    path: String,
    permissions: Permissions?,
    disableCleanup: Boolean,
): Result<TempDir> {
    if (permissions != null) {
        permissions.mode()
    }
    return fsCreateDirSingle(path)
        .withErrPath { path }
        .map { TempDir(pathValue = path, disableCleanup = disableCleanup) }
}
