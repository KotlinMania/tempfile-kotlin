// port-lint: source env.rs
package io.github.kotlinmania.tempfile.env

import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.std.path.Path
import io.github.kotlinmania.rustlang.std.path.PathBuf
import io.github.kotlinmania.oncecell.OnceCell as OnceLock
import io.github.kotlinmania.rustlang.std.env.tempDir as tempDirFromEnv

public val DEFAULT_TEMPDIR: OnceLock<PathBuf> = OnceLock.new()

/**
 * Override the default temporary directory (defaults to [std.env.tempDir]). This function
 * changes the _global_ default temporary directory for the entire program and should not be called
 * except in exceptional cases where it's not configured correctly by the platform. Applications
 * should first check if the path returned by [env.tempDir] is acceptable.
 *
 * If you're writing a library and want to control where your temporary files are placed, you
 * should instead use the `_in` variants of the various temporary file/directory constructors
 * ([tempdirIn], [tempfileIn], the so-named functions on [Builder], etc.).
 *
 * Only the first call to this function will succeed. All further calls will fail with `Err(path)`
 * where `path` is previously set default temporary directory override.
 *
 * **NOTE:** This function does not check if the specified directory exists and/or is writable.
 */
public fun overrideTempDir(path: Path): Result<Unit, PathBuf> {
    var weSet = false
    val value =
        DEFAULT_TEMPDIR.getOrInit({
            weSet = true
            path.toPathBuf()
        })
    return if (weSet) {
        Result.Ok<Unit, PathBuf>(Unit)
    } else {
        Result.Err<Unit, PathBuf>(value.toOwned())
    }
}

/**
 * Returns the default temporary directory, used for both temporary directories and files if no
 * directory is explicitly specified.
 *
 * This function simply delegates to [std.env.tempDir] unless the default temporary directory
 * has been overridden by a call to [overrideTempDir].
 *
 * **NOTE:** This function does not check if the returned directory exists and/or is writable.
 */
public fun tempDir(): PathBuf = (DEFAULT_TEMPDIR.get()?.let({ p -> p.toOwned() }) ?: tempDirFromEnv())
