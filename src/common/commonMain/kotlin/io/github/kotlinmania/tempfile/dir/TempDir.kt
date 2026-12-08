package io.github.kotlinmania.tempfile.dir

import io.github.kotlinmania.rustlang.core.fmt.DebugStruct
import io.github.kotlinmania.rustlang.core.mem.forget
import io.github.kotlinmania.tempfile.Builder
import io.github.kotlinmania.tempfile.error.withErrPath
import io.github.kotlinmania.tempfile.file.Permissions
import io.github.kotlinmania.tempfile.file.removeDirAll

/**
 * A directory in the filesystem that is automatically deleted when closed or dropped.
 */
public open class TempDir(
    private var pathValue: String,
    public var disableCleanup: Boolean = false,
) {
    /**
     * Accesses the filesystem path to the temporary directory.
     */
    public open fun path(): String = pathValue

    /**
     * Accesses the path to the temporary directory, matching `AsRef<Path>::as_ref`.
     */
    public open fun asRef(): String = path()

    /**
     * Accesses the path to the temporary directory.
     */
    public open fun asPath(): String = path()

    /**
     * Deprecated alias for [TempDir.keep].
     */
    @Deprecated("use TempDir.keep()", ReplaceWith("keep()"))
    public open fun intoPath(): String = keep()

    /**
     * Persist the temporary directory to disk, returning the path where it is located.
     */
    public open fun keep(): String {
        disableCleanup(true)
        val retained = pathValue
        pathValue = ""
        return retained
    }

    /**
     * Configure whether automatic cleanup is disabled when this [TempDir] is dropped.
     */
    public open fun disableCleanup(disableCleanup: Boolean) {
        this.disableCleanup = disableCleanup
    }

    /**
     * Closes and recursively removes the temporary directory and all of its contents.
     */
    public open fun close(): Result<Unit> {
        val target = pathValue
        if (target.isEmpty()) {
            return Result.success(Unit)
        }
        val result = removeDirAll(target).withErrPath { target }
        pathValue = ""
        forget(this)
        return result
    }

    /**
     * Runs cleanup matching `Drop::drop` unless [disableCleanup] is `true`.
     */
    public open fun drop() {
        val target = pathValue
        if (!disableCleanup && target.isNotEmpty()) {
            pathValue = ""
            removeDirAll(target)
        }
    }

    public open fun fmt(f: StringBuilder) {
        DebugStruct(f, "TempDir").field("path", path()).finish()
    }

    public open fun fmt(): String {
        val sb = StringBuilder()
        fmt(sb)
        return sb.toString()
    }

    override fun toString(): String = fmt()

    public companion object {
        public fun new(): Result<TempDir> = Builder.new().tempdir()

        public fun newIn(dir: String): Result<TempDir> = Builder.new().tempdirIn(dir)

        public fun withPrefix(prefix: String): Result<TempDir> = Builder.new().prefix(prefix).tempdir()

        public fun withSuffix(suffix: String): Result<TempDir> = Builder.new().suffix(suffix).tempdir()

        public fun withSuffixIn(suffix: String, dir: String): Result<TempDir> =
            Builder.new().suffix(suffix).tempdirIn(dir)

        public fun withPrefixIn(prefix: String, dir: String): Result<TempDir> =
            Builder.new().prefix(prefix).tempdirIn(dir)

        public fun create(
            path: String,
            permissions: Permissions? = null,
            disableCleanup: Boolean = false,
        ): Result<TempDir> = createDir(path, permissions, disableCleanup)
    }
}
