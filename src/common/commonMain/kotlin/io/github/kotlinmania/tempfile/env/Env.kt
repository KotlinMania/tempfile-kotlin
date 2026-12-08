// port-lint: source env.rs
package io.github.kotlinmania.tempfile.env

import io.github.kotlinmania.io.files.SystemTemporaryDirectory
import io.github.kotlinmania.oncecell.sync.OnceCell as OnceLock

private var defaultTempDirCell: OnceLock<String> = OnceLock.new()

/**
 * Error returned when [overrideTempDir] has already been configured once.
 */
public class OverrideTempDirAlreadySet(
    public val previouslySet: String,
) : IllegalStateException("temporary directory override already set to \"$previouslySet\"")

/**
 * Override the default temporary directory (defaults to [SystemTemporaryDirectory]).
 *
 * Only the first call to this function succeeds; all subsequent calls fail with
 * [OverrideTempDirAlreadySet] carrying the previously configured directory path.
 */
public fun overrideTempDir(path: String): Result<Unit> {
    val cell = defaultTempDirCell
    var weSet = false
    val value =
        cell.getOrInit {
            weSet = true
            path
        }
    return if (weSet) {
        Result.success(Unit)
    } else {
        Result.failure(OverrideTempDirAlreadySet(value))
    }
}

/**
 * Returns the default temporary directory, delegating to [SystemTemporaryDirectory]
 * unless overridden via [overrideTempDir].
 */
public fun tempDir(): String {
    val cell = defaultTempDirCell
    return cell.get() ?: SystemTemporaryDirectory.toString()
}

internal fun resetTempDirForTesting() {
    defaultTempDirCell = OnceLock.new()
}
