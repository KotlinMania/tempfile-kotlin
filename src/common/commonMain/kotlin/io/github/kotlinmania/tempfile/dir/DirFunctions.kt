package io.github.kotlinmania.tempfile.dir

import io.github.kotlinmania.rustlang.core.io.error.Error
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.std.fs.Permissions
import io.github.kotlinmania.rustlang.std.path.Path
import io.github.kotlinmania.rustlang.std.path.PathBuf

/**
 * Create a new temporary directory. Also see [tempdirIn].
 *
 * The `tempdir` function creates a directory in the file system and returns a
 * [TempDir]. The directory will be automatically deleted when the `TempDir`s
 * destructor is run.
 *
 * # Resource Leaking
 *
 * See [the resource leaking][resource-leaking] docs on `TempDir`.
 *
 * # Security
 *
 * Temporary directories are created with the default permissions unless otherwise
 * specified via [Builder.permissions]. Depending on your platform, this may make
 * them world-readable.
 *
 * # Errors
 *
 * If the directory can not be created, `Err` is returned.
 *
 * # Examples
 *
 * ```kotlin
 * import io.github.kotlinmania.rustlang.core.io.error.Error
 * import io.github.kotlinmania.rustlang.core.result.Result
 * import io.github.kotlinmania.rustlang.std.fs.File
 *
 * // Create a directory inside of `env.tempDir()`
 * val tmpDir = when (val tryResult = tempdir()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
 * val filePath = tmpDir.path().join("my-temporary-note.txt")
 * var tmpFile = when (val tryResult = File.create(filePath)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
 * tmpFile.appendLine("Brian was here. Briefly.")
 * // `tmpDir` goes out of scope, the directory as well as
 * // `tmpFile` will be deleted here.
 * drop(tmpFile)
 * when (val tryResult = tmpDir.close()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
 * return Result.Ok<Unit, Error>(Unit)
 * ```
 *
 * [TempDir]: struct.TempDir.html
 * [resource-leaking]: struct.TempDir.html#resource-leaking
 */
public fun tempdir(): Result<TempDir, Error> = TempDir.new()

/**
 * Create a new temporary directory in a specific directory. Also see [tempdir].
 *
 * The `tempdirIn` function creates a directory in the specified directory
 * and returns a [TempDir].
 * The directory will be automatically deleted when the `TempDir`s
 * destructor is run.
 *
 * # Resource Leaking
 *
 * See [the resource leaking][resource-leaking] docs on `TempDir`.
 *
 * # Errors
 *
 * If the directory can not be created, `Err` is returned.
 *
 * # Examples
 *
 * ```kotlin
 * import io.github.kotlinmania.rustlang.core.result.Result
 * import io.github.kotlinmania.rustlang.std.fs.File
 *
 * // Create a directory inside of the current directory.
 * val tmpDir = when (val tryResult = tempdirIn(".")) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
 * val filePath = tmpDir.path().join("my-temporary-note.txt")
 * var tmpFile = when (val tryResult = File.create(filePath)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
 * tmpFile.appendLine("Brian was here. Briefly.")
 * // `tmpDir` goes out of scope, the directory as well as
 * // `tmpFile` will be deleted here.
 * drop(tmpFile)
 * when (val tryResult = tmpDir.close()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
 * return Result.Ok(Unit)
 * ```
 *
 * [TempDir]: struct.TempDir.html
 * [resource-leaking]: struct.TempDir.html#resource-leaking
 */
public fun tempdirIn(dir: Path): Result<TempDir, Error> = TempDir.newIn(dir)

public fun create(path: PathBuf, permissions: Permissions?, disableCleanup: Boolean): Result<TempDir, Error> = io.github.kotlinmania.tempfile.dir.imp.unix.create(path, permissions, disableCleanup)
