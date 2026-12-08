package io.github.kotlinmania.tempfile.file

import io.github.kotlinmania.rustlang.core.clone.clone
import io.github.kotlinmania.rustlang.core.io.error.Error
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.std.fs.File
import io.github.kotlinmania.rustlang.std.fs.OpenOptions
import io.github.kotlinmania.rustlang.std.fs.Permissions
import io.github.kotlinmania.rustlang.std.path.Path
import io.github.kotlinmania.rustlang.std.path.PathBuf
import io.github.kotlinmania.tempfile.env.tempDir
import io.github.kotlinmania.tempfile.error.withErrPath
import io.github.kotlinmania.tempfile.file.imp.unix.create

/**
 * Create a new temporary file. Also see [tempfileIn].
 *
 * The file will be created in the location returned by [env.tempDir].
 *
 * # Security
 *
 * This variant is secure/reliable in the presence of a pathological temporary file cleaner.
 *
 * # Resource Leaking
 *
 * The temporary file will be automatically removed by the OS when the last handle to it is closed.
 * This doesn't rely on Rust destructors being run, so will (almost) never fail to clean up the temporary file.
 *
 * # Errors
 *
 * If the file can not be created, `Err` is returned.
 *
 * # Examples
 *
 * ```kotlin
 * import io.github.kotlinmania.rustlang.core.io.error.Error
 * import io.github.kotlinmania.rustlang.core.result.Result
 *
 * // Create a file inside of `env.tempDir()`.
 * var file = when (val tryResult = tempfile()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
 * file.appendLine("Brian was here. Briefly.")
 * return Result.Ok<Unit, Error>(Unit)
 * ```
 */
public fun tempfile(): Result<File, Error> = tempfileIn(tempDir())

/**
 * Create a new temporary file in the specified directory. Also see [tempfile].
 *
 * # Security
 *
 * This variant is secure/reliable in the presence of a pathological temporary file cleaner.
 * If the temporary file isn't created in [env.tempDir] then temporary file cleaners aren't an issue.
 *
 * # Resource Leaking
 *
 * The temporary file will be automatically removed by the OS when the last handle to it is closed.
 * This doesn't rely on Rust destructors being run, so will (almost) never fail to clean up the temporary file.
 *
 * # Errors
 *
 * If the file can not be created, `Err` is returned.
 *
 * # Examples
 *
 * ```kotlin
 * import io.github.kotlinmania.rustlang.core.result.Result
 *
 * // Create a file inside of the current working directory
 * var file = when (val tryResult = tempfileIn("./")) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
 * file.appendLine("Brian was here. Briefly.")
 * return Result.Ok(Unit)
 * ```
 */
public fun tempfileIn(dir: Path): Result<File, Error> = create(dir)

public fun createNamed(path: PathBuf, openOptions: OpenOptions, permissions: Permissions?, keep: Boolean): Result<NamedTempFile<File>, Error> = io.github.kotlinmania.tempfile.file.imp.unix.createNamed(path, openOptions, permissions).withErrPath({ path.clone() }).map({ file -> NamedTempFile(path = TempPath(path = path.intoBoxedPath(), disableCleanup = keep), file = file) })

public fun fromError(error: PathPersistError): Error = error.error

public fun <F> fromError(error: PersistError<F>): Error = error.error
