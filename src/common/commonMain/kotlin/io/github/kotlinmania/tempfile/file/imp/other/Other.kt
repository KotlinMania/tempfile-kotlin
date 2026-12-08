// port-lint: source file/imp/other.rs
package io.github.kotlinmania.tempfile.file.imp.other

import io.github.kotlinmania.tempfile.error.IoErrorKind
import io.github.kotlinmania.tempfile.error.IoException
import io.github.kotlinmania.tempfile.file.OpenOptions
import io.github.kotlinmania.tempfile.file.Permissions
import io.github.kotlinmania.tempfile.file.TempFile

public fun <T> notSupported(): Result<T> =
    Result.failure(IoException(IoErrorKind.Other, "operation not supported on this platform"))

public fun createNamed(
    path: String,
    openOptions: OpenOptions,
    permissions: Permissions?,
): Result<TempFile> = notSupported()

public fun create(dir: String): Result<TempFile> = notSupported()

public fun reopen(file: TempFile, path: String): Result<TempFile> = notSupported()

public fun persist(
    oldPath: String,
    newPath: String,
    overwrite: Boolean,
): Result<Unit> = notSupported()

public fun keep(path: String): Result<Unit> = notSupported()
