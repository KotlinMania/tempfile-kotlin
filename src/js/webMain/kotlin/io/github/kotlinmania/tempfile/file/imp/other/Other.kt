// port-lint: source file/imp/other.rs
package io.github.kotlinmania.tempfile.file.imp.other

import io.github.kotlinmania.rustlang.alloc.io.error.new
import io.github.kotlinmania.rustlang.core.io.error.Error
import io.github.kotlinmania.rustlang.core.io.error.ErrorKind
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.std.fs.File
import io.github.kotlinmania.rustlang.std.fs.OpenOptions
import io.github.kotlinmania.rustlang.std.fs.Permissions
import io.github.kotlinmania.rustlang.std.path.Path

internal fun <T> notSupported(): Result<T, Error> = Result.Err<T, Error>(Error.new(ErrorKind.Other, "operation not supported on this platform"))

public fun createNamed(path: Path, openOptions: OpenOptions, permissions: Permissions?): Result<File, Error> = notSupported()

public fun create(dir: Path): Result<File, Error> = notSupported()

public fun reopen(file: File, path: Path): Result<File, Error> = notSupported()

public fun persist(oldPath: Path, newPath: Path, overwrite: Boolean): Result<Unit, Error> = notSupported()

public fun keep(path: Path): Result<Unit, Error> = notSupported()
