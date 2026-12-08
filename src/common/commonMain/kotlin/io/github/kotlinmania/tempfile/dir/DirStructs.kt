package io.github.kotlinmania.tempfile.dir

import io.github.kotlinmania.rustlang.core.convert.AsRef
import io.github.kotlinmania.rustlang.core.fmt.DebugStruct
import io.github.kotlinmania.rustlang.core.io.error.Error
import io.github.kotlinmania.rustlang.core.mem.forget
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.std.ffi.OsStr
import io.github.kotlinmania.rustlang.std.fs.removeDirAll
import io.github.kotlinmania.rustlang.std.path.Path
import io.github.kotlinmania.rustlang.std.path.PathBuf
import io.github.kotlinmania.tempfile.Builder
import io.github.kotlinmania.tempfile.error.withErrPath

/**
 * A directory in the filesystem that is automatically deleted when
 * it goes out of scope.
 *
 * The [TempDir] type creates a directory on the file system that
 * is deleted once it goes out of scope. At construction, the
 * `TempDir` creates a new directory with a randomly generated name.
 *
 * The default constructor, [TempDir.new], creates directories in
 * the location returned by [env.tempDir], but `TempDir`
 * can be configured to manage a temporary directory in any location
 * by constructing with a [Builder].
 *
 * After creating a `TempDir`, work with the file system by doing
 * standard [std.fs] file system operations on its [Path],
 * which can be retrieved with [TempDir.path]. Once the `TempDir`
 * value is dropped, the directory at the path will be deleted, along
 * with any files and directories it contains. It is your responsibility
 * to ensure that no further file system operations are attempted
 * inside the temporary directory once it has been deleted.
 *
 * # Resource Leaking
 *
 * Various platform-specific conditions may cause `TempDir` to fail
 * to delete the underlying directory. It's important to ensure that
 * handles (like [File] and [ReadDir]) to files inside the
 * directory are dropped before the `TempDir` goes out of scope. The
 * `TempDir` destructor will silently ignore any errors in deleting
 * the directory; to instead handle errors call [TempDir.close].
 *
 * Note that if the program exits before the `TempDir` destructor is
 * run, such as via [std.process.exit], by segfaulting, or by
 * receiving a signal like `SIGINT`, then the temporary directory
 * will not be deleted.
 *
 * # Examples
 *
 * Create a temporary directory with a generated name:
 *
 * ```kotlin
 * import io.github.kotlinmania.rustlang.core.io.error.Error
 * import io.github.kotlinmania.rustlang.core.result.Result
 *
 * // Create a directory inside of `env.tempDir()`
 * val tmpDir = when (val tryResult = TempDir.new()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
 * return Result.Ok<Unit, Error>(Unit)
 * ```
 *
 * Create a temporary directory with a prefix in its name:
 *
 * ```kotlin
 * import Builder
 * import io.github.kotlinmania.rustlang.core.result.Result
 *
 * // Create a directory inside of `env.tempDir()`,
 * // whose name will begin with `example`.
 * val tmpDir = when (val tryResult = Builder.new().prefix("example").tempdir()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
 * return Result.Ok(Unit)
 * ```
 *
 * [File]: http://doc.rust-lang.org/std/fs/struct.File.html
 * [Path]: http://doc.rust-lang.org/std/path/struct.Path.html
 * [ReadDir]: http://doc.rust-lang.org/std/fs/struct.ReadDir.html
 * [Builder]: struct.Builder.html
 * [TempDir.close]: struct.TempDir.html#method.close
 * [TempDir.new]: struct.TempDir.html#method.new
 * [TempDir.path]: struct.TempDir.html#method.path
 * [TempDir]: struct.TempDir.html
 * [std.fs]: http://doc.rust-lang.org/std/fs/index.html
 * [std.process.exit]: http://doc.rust-lang.org/std/process/fn.exit.html
 */
public open class TempDir(
    internal var path: Path,
    internal var disableCleanup: Boolean,
) : AsRef<Path> {
    /**
     * Accesses the [Path] to the temporary directory.
     *
     * [Path]: http://doc.rust-lang.org/std/path/struct.Path.html
     *
     * # Examples
     *
     * ```kotlin
     * import io.github.kotlinmania.rustlang.core.io.error.Error
     * import io.github.kotlinmania.rustlang.core.result.Result
     *
     * val tmpPath: Any?
     * run {
     *     val tmpDir = when (val tryResult = TempDir.new()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     *     tmpPath = tmpDir.path().toOwned()
     *     // Check that the temp directory actually exists.
     *     check(tmpPath.exists())
     *     // End of `tmpDir` scope, directory will be deleted
     * }
     * // Temp directory should be deleted by now
     * check(tmpPath.exists() == false)
     * return Result.Ok<Unit, Error>(Unit)
     * ```
     */
    public open fun path(): Path = this.path.asRef()

    /**
     * Deprecated alias for [TempDir.keep].
     */
    public open fun intoPath(): PathBuf = this.keep()

    /**
     * Persist the temporary directory to disk, returning the [PathBuf] where it is located.
     *
     * This consumes the [TempDir] without deleting directory on the filesystem, meaning that
     * the directory will no longer be automatically deleted.
     *
     * If you want to disable automatic cleanup of the temporary directory in-place, keeping the
     * `TempDir` as-is, use [TempDir.disableCleanup] instead.
     *
     * [TempDir]: struct.TempDir.html
     * [PathBuf]: http://doc.rust-lang.org/std/path/struct.PathBuf.html
     *
     * # Examples
     *
     * ```kotlin
     * import io.github.kotlinmania.rustlang.core.io.error.Error
     * import io.github.kotlinmania.rustlang.core.result.Result
     * import io.github.kotlinmania.rustlang.std.fs.removeDirAll
     *
     * val tmpDir = when (val tryResult = TempDir.new()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * // Persist the temporary directory to disk,
     * // getting the path where it is.
     * val tmpPath = tmpDir.keep()
     * // Delete the temporary directory ourselves.
     * when (val tryResult = removeDirAll(tmpPath)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * return Result.Ok<Unit, Error>(Unit)
     * ```
     */
    public open fun keep(): PathBuf {
        this.disableCleanup(true)
        return (this.path).also { this.path = PathBuf.new().intoBoxedPath() }.into()
    }

    /**
     * Disable cleanup of the temporary directory. If `disableCleanup` is `true`, the temporary
     * directory will not be deleted when this `TempDir` is dropped. This method is equivalent to
     * calling [Builder.disableCleanup] when creating the `TempDir`.
     *
     * **NOTE:** this method is primarily useful for testing/debugging. If you want to simply turn
     * a temporary directory into a non-temporary directory, prefer [TempDir.keep].
     */
    public open fun disableCleanup(disableCleanup: Boolean) {
        this.disableCleanup = disableCleanup
    }

    /**
     * Closes and removes the temporary directory, returning a `Result`.
     *
     * Although `TempDir` removes the directory on drop, in the destructor
     * any errors are ignored. To detect errors cleaning up the temporary
     * directory, call `close` instead.
     *
     * # Errors
     *
     * This function may return a variety of [std.io.Error]s that result from deleting
     * the files and directories contained with the temporary directory,
     * as well as from deleting the temporary directory itself. These errors
     * may be platform specific.
     *
     * [std.io.Error]: http://doc.rust-lang.org/std/io/struct.Error.html
     *
     * # Examples
     *
     * ```kotlin
     * import io.github.kotlinmania.rustlang.core.io.error.Error
     * import io.github.kotlinmania.rustlang.core.result.Result
     * import io.github.kotlinmania.rustlang.std.fs.File
     *
     * // Create a directory inside of `env.tempDir()`.
     * val tmpDir = when (val tryResult = TempDir.new()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * val filePath = tmpDir.path().join("my-temporary-note.txt")
     * var tmpFile = when (val tryResult = File.create(filePath)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * tmpFile.appendLine("Brian was here. Briefly.")
     * // By closing the `TempDir` explicitly we can check that it has
     * // been deleted successfully. If we don't close it explicitly,
     * // the directory will still be deleted when `tmpDir` goes out
     * // of scope, but we won't know whether deleting the directory
     * // succeeded.
     * drop(tmpFile)
     * when (val tryResult = tmpDir.close()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * return Result.Ok<Unit, Error>(Unit)
     * ```
     */
    public open fun close(): Result<Unit, Error> {
        val result = removeDirAll(this.path()).withErrPath({ this.path() })
        // Set self.path to empty Holder to release the memory, since an empty
        // Holder does not allocate any heap memory.
        this.path = PathBuf.new().intoBoxedPath()
        // Prevent the Drop impl from being called.
        forget(this)
        return result
    }

    public override fun asRef(): Path = this.path()

    public open fun fmt(f: StringBuilder): Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> = run { DebugStruct(f, "TempDir").field("path", this.path()).finish(); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }

    public open fun drop() {
        if (!this.disableCleanup) {
            removeDirAll(this.path())
        }
    }

    public companion object {
        /**
         * Attempts to make a temporary directory inside of `env.tempDir()`.
         *
         * See [Builder] for more configuration.
         *
         * The directory and everything inside it will be automatically deleted
         * once the returned `TempDir` is destroyed.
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
         * val tmpDir = when (val tryResult = TempDir.new()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
         * val filePath = tmpDir.path().join("my-temporary-note.txt")
         * var tmpFile = when (val tryResult = File.create(filePath)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
         * tmpFile.appendLine("Brian was here. Briefly.")
         * // `tmpDir` goes out of scope, the directory as well as
         * // `tmpFile` will be deleted here.
         * return Result.Ok<Unit, Error>(Unit)
         * ```
         *
         * [Builder]: struct.Builder.html
         */
        public fun new(): Result<TempDir, Error> = Builder.new().tempdir()

        /**
         * Attempts to make a temporary directory inside of `dir`.
         * The directory and everything inside it will be automatically
         * deleted once the returned `TempDir` is destroyed.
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
         * // Create a directory inside of the current directory
         * val tmpDir = when (val tryResult = TempDir.newIn(".")) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
         * val filePath = tmpDir.path().join("my-temporary-note.txt")
         * var tmpFile = when (val tryResult = File.create(filePath)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
         * tmpFile.appendLine("Brian was here. Briefly.")
         * return Result.Ok<Unit, Error>(Unit)
         * ```
         */
        public fun newIn(dir: Path): Result<TempDir, Error> = Builder.new().tempdirIn(dir)

        /**
         * Attempts to make a temporary directory with the specified prefix inside of
         * `env.tempDir()`. The directory and everything inside it will be automatically
         * deleted once the returned `TempDir` is destroyed.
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
         *
         * // Create a directory inside of the current directory
         * val tmpDir = when (val tryResult = TempDir.withPrefix("foo-")) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
         * val tmpName = tmpDir.path().fileName().unwrap().toStr().unwrap()
         * check(tmpName.startsWith("foo-"))
         * return Result.Ok<Unit, Error>(Unit)
         * ```
         */
        public fun withPrefix(prefix: OsStr): Result<TempDir, Error> = Builder.new().prefix(prefix).tempdir()

        /**
         * Attempts to make a temporary directory with the specified suffix inside of
         * `env.tempDir()`. The directory and everything inside it will be automatically
         * deleted once the returned `TempDir` is destroyed.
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
         *
         * // Create a directory inside of the current directory
         * val tmpDir = when (val tryResult = TempDir.withSuffix("-foo")) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
         * val tmpName = tmpDir.path().fileName().unwrap().toStr().unwrap()
         * check(tmpName.endsWith("-foo"))
         * return Result.Ok<Unit, Error>(Unit)
         * ```
         */
        public fun withSuffix(suffix: OsStr): Result<TempDir, Error> = Builder.new().suffix(suffix).tempdir()

        /**
         * Attempts to make a temporary directory with the specified prefix inside
         * the specified directory. The directory and everything inside it will be
         * automatically deleted once the returned `TempDir` is destroyed.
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
         *
         * // Create a directory inside of the current directory
         * val tmpDir = when (val tryResult = TempDir.withSuffixIn("-foo", ".")) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
         * val tmpName = tmpDir.path().fileName().unwrap().toStr().unwrap()
         * check(tmpName.endsWith("-foo"))
         * return Result.Ok<Unit, Error>(Unit)
         * ```
         */
        public fun withSuffixIn(suffix: OsStr, dir: Path): Result<TempDir, Error> = Builder.new().suffix(suffix).tempdirIn(dir)

        /**
         * Attempts to make a temporary directory with the specified prefix inside
         * the specified directory. The directory and everything inside it will be
         * automatically deleted once the returned `TempDir` is destroyed.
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
         *
         * // Create a directory inside of the current directory
         * val tmpDir = when (val tryResult = TempDir.withPrefixIn("foo-", ".")) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
         * val tmpName = tmpDir.path().fileName().unwrap().toStr().unwrap()
         * check(tmpName.startsWith("foo-"))
         * return Result.Ok<Unit, Error>(Unit)
         * ```
         */
        public fun withPrefixIn(prefix: OsStr, dir: Path): Result<TempDir, Error> = Builder.new().prefix(prefix).tempdirIn(dir)
    }
}
