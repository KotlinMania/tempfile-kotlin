package io.github.kotlinmania.tempfile

import io.github.kotlinmania.rustlang.core.io.error.Error
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.std.ffi.OsStr
import io.github.kotlinmania.rustlang.std.fs.OpenOptions
import io.github.kotlinmania.rustlang.std.fs.Permissions
import io.github.kotlinmania.rustlang.std.path.Path
import io.github.kotlinmania.tempfile.dir.TempDir
import io.github.kotlinmania.tempfile.dir.create
import io.github.kotlinmania.tempfile.dir.tempdir
import io.github.kotlinmania.tempfile.dir.tempdirIn
import io.github.kotlinmania.tempfile.env.tempDir
import io.github.kotlinmania.tempfile.file.NamedTempFile
import io.github.kotlinmania.tempfile.file.TempPath
import io.github.kotlinmania.tempfile.file.createNamed
import io.github.kotlinmania.tempfile.file.tempfile
import io.github.kotlinmania.tempfile.file.tempfileIn
import io.github.kotlinmania.tempfile.util.createHelper

/**
 * Create a new temporary file or directory with custom options.
 */
public open class Builder(
    public var randomLen: Int,
    internal var prefix: OsStr,
    internal var suffix: OsStr,
    internal var append: Boolean,
    internal var permissions: Permissions?,
    internal var disableCleanup: Boolean,
) {
    public open fun clone(): Builder = Builder(randomLen, prefix, suffix, append, permissions, disableCleanup)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Builder) return false
        if (this.randomLen != other.randomLen) return false
        if (this.prefix != other.prefix) return false
        if (this.suffix != other.suffix) return false
        if (this.append != other.append) return false
        if (this.permissions != other.permissions) return false
        if (this.disableCleanup != other.disableCleanup) return false
        return true
    }

    override fun hashCode(): Int {
        var result = this.randomLen.hashCode()
        result = 31 * result + this.prefix.hashCode()
        result = 31 * result + this.suffix.hashCode()
        result = 31 * result + this.append.hashCode()
        result = 31 * result + (this.permissions?.hashCode() ?: 0)
        result = 31 * result + this.disableCleanup.hashCode()
        return result
    }

    override fun toString(): String = "Builder(randomLen=$randomLen, prefix=$prefix, suffix=$suffix, append=$append, permissions=$permissions, disableCleanup=$disableCleanup)"

    /**
     * Set a custom filename prefix.
     *
     * Path separators are legal but not advisable.
     * Default: `.tmp`.
     *
     * # Examples
     *
     * ```kotlin
     * import file.tempfile
     * import io.github.kotlinmania.rustlang.core.io.error.Error
     * import io.github.kotlinmania.rustlang.core.result.Result
     *
     * val namedTempfile = when (val tryResult = Builder.new().prefix("my-temporary-note").tempfile()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * return Result.Ok<Unit, Error>(Unit)
     * ```
     */
    public open fun prefix(prefix: OsStr): Builder {
        this.prefix = prefix
        return this
    }

    /**
     * Set a custom filename suffix.
     *
     * Path separators are legal but not advisable.
     * Default: empty.
     *
     * # Examples
     *
     * ```kotlin
     * import file.tempfile
     * import io.github.kotlinmania.rustlang.core.io.error.Error
     * import io.github.kotlinmania.rustlang.core.result.Result
     *
     * val namedTempfile = when (val tryResult = Builder.new().suffix(".txt").tempfile()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * return Result.Ok<Unit, Error>(Unit)
     * ```
     */
    public open fun suffix(suffix: OsStr): Builder {
        this.suffix = suffix
        return this
    }

    /**
     * Set the number of random bytes.
     *
     * Default: `6`.
     *
     * # Examples
     *
     * ```kotlin
     * import file.tempfile
     * import io.github.kotlinmania.rustlang.core.io.error.Error
     * import io.github.kotlinmania.rustlang.core.result.Result
     *
     * val namedTempfile = when (val tryResult = Builder.new().randBytes(5).tempfile()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * return Result.Ok<Unit, Error>(Unit)
     * ```
     */
    public open fun randBytes(rand: Int): Builder {
        this.randomLen = rand
        return this
    }

    /**
     * Configure the file to be opened in append-only mode.
     *
     * Default: `false`.
     *
     * # Examples
     *
     * ```kotlin
     * import file.tempfile
     * import io.github.kotlinmania.rustlang.core.io.error.Error
     * import io.github.kotlinmania.rustlang.core.result.Result
     *
     * val namedTempfile = when (val tryResult = Builder.new().append(true).tempfile()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * return Result.Ok<Unit, Error>(Unit)
     * ```
     */
    public open fun append(append: Boolean): Builder {
        this.append = append
        return this
    }

    /**
     * Set the permissions for the new temporary file/directory.
     *
     * # Platform Notes
     *
     * ## Windows
     *
     * This setting is only fully-supported on unix-like platforms. On Windows, if this method is
     * called with a [Permissions] object where `permissions.readonly` returns true, creating
     * temporary files and directories will fail with an error.
     *
     * ## Unix
     *
     * On unix-like systems, the actual permission bits set on the tempfile or tempdir will be
     * affected by the `umask` applied by the underlying syscall. The actual permission bits are
     * calculated via `permissions & !umask`. In other words, depending on your umask, the
     * permissions of the created file may be more restrictive (but never more permissive) than the
     * ones you specified.
     *
     * Permissions default to `0o600` for tempfiles and `0o777` for tempdirs. Note, this doesn't
     * include effects of the current `umask`. For example, combined with the standard umask
     * `0o022`, the defaults yield `0o600` for tempfiles and `0o755` for tempdirs.
     *
     * ## WASI
     *
     * While custom permissions are allowed on WASI, they will be ignored as the platform has no
     * concept of permissions or file modes (or multiple users for that matter).
     *
     * # Examples
     *
     * Create a named temporary file that is world-readable.
     *
     * ```kotlin
     * import file.tempfile
     * import io.github.kotlinmania.rustlang.core.io.error.Error
     * import io.github.kotlinmania.rustlang.core.result.Result
     * import io.github.kotlinmania.rustlang.std.fs.Permissions
     *
     * val allReadWrite = Permissions.fromMode(438)
     * val tempfile = when (val tryResult = Builder.new().permissions(allReadWrite).tempfile()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * // Check that this worked and that the file is world-readable.
     * //
     * // NOTE: the file likely won't actually be created with 0o666 permissions because it's
     * // restricted by the user's umask.
     * //
     * // NOTE: This test will fail if the user's umask is, e.g., 0o066.
     * val actualPermissions = when (val tryResult = tempfile.path().metadata()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }.permissions()
     * check(actualPermissions.mode() and 36 == 36)
     * return Result.Ok<Unit, Error>(Unit)
     * ```
     *
     * Create a named temporary directory that is restricted to the owner.
     *
     * ```kotlin
     * import dir.tempdir
     * import io.github.kotlinmania.rustlang.core.io.error.Error
     * import io.github.kotlinmania.rustlang.core.result.Result
     * import io.github.kotlinmania.rustlang.std.fs.Permissions
     *
     * val ownerRwx = Permissions.fromMode(448)
     * val tempdir = when (val tryResult = Builder.new().permissions(ownerRwx).tempdir()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * val actualPermissions = when (val tryResult = tempdir.path().metadata()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }.permissions()
     * check(actualPermissions.mode() and 61440.inv() == 448)
     * return Result.Ok<Unit, Error>(Unit)
     * ```
     */
    public open fun permissions(permissions: Permissions): Builder {
        this.permissions = permissions
        return this
    }

    /**
     * Disable cleanup of the file/folder to even when the [NamedTempFile]/[TempDir] goes out
     * of scope. Prefer [NamedTempFile.keep] and [TempDir.keep] where possible;
     * `disableCleanup` is provided for testing & debugging.
     *
     * By default, the file/folder is automatically cleaned up in the destructor of
     * [NamedTempFile]/[TempDir]. When `disableCleanup` is set to `true`, this behavior is
     * suppressed. If you wish to disable cleanup after creating a temporary file/directory, call
     * [NamedTempFile.disableCleanup] or [TempDir.disableCleanup].
     *
     * # Warnings
     *
     * On some platforms (for now, only Windows), temporary files are marked with a special
     * "temporary file" (`FILE_ATTRIBUTE_TEMPORARY`) attribute. Disabling cleanup _will not_ unset
     * this attribute while calling [NamedTempFile.keep] will.
     *
     * # Examples
     *
     * ```kotlin
     * import file.tempfile
     * import io.github.kotlinmania.rustlang.core.io.error.Error
     * import io.github.kotlinmania.rustlang.core.result.Result
     *
     * val namedTempfile = when (val tryResult = Builder.new().disableCleanup(true).tempfile()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * return Result.Ok<Unit, Error>(Unit)
     * ```
     */
    public open fun disableCleanup(disableCleanup: Boolean): Builder {
        this.disableCleanup = disableCleanup
        return this
    }

    /**
     * Deprecated alias for [Builder.disableCleanup].
     */
    public open fun keep(keep: Boolean): Builder = this.disableCleanup(keep)

    /**
     * Create the named temporary file.
     *
     * # Security
     *
     * See [the security][security] docs on `NamedTempFile`.
     *
     * # Resource leaking
     *
     * See [the resource leaking][resource-leaking] docs on `NamedTempFile`.
     *
     * # Errors
     *
     * If the file cannot be created, `Err` is returned.
     *
     * # Examples
     *
     * ```kotlin
     * import file.tempfile
     * import io.github.kotlinmania.rustlang.core.io.error.Error
     * import io.github.kotlinmania.rustlang.core.result.Result
     *
     * val tempfile = when (val tryResult = Builder.new().tempfile()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * return Result.Ok<Unit, Error>(Unit)
     * ```
     *
     * [security]: struct.NamedTempFile.html#security
     * [resource-leaking]: struct.NamedTempFile.html#resource-leaking
     */
    public open fun tempfile(): Result<NamedTempFile<File>, Error> = this.tempfileIn(tempDir())

    /**
     * Create the named temporary file in the specified directory.
     *
     * # Security
     *
     * See [the security][security] docs on `NamedTempFile`.
     *
     * # Resource leaking
     *
     * See [the resource leaking][resource-leaking] docs on `NamedTempFile`.
     *
     * # Errors
     *
     * If the file cannot be created, `Err` is returned.
     *
     * # Examples
     *
     * ```kotlin
     * import file.tempfile
     * import file.tempfileIn
     * import io.github.kotlinmania.rustlang.core.io.error.Error
     * import io.github.kotlinmania.rustlang.core.result.Result
     *
     * val tempfile = when (val tryResult = Builder.new().tempfileIn("./")) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * return Result.Ok<Unit, Error>(Unit)
     * ```
     *
     * [security]: struct.NamedTempFile.html#security
     * [resource-leaking]: struct.NamedTempFile.html#resource-leaking
     */
    public open fun tempfileIn(dir: Path): Result<NamedTempFile<File>, Error> =
        createHelper(dir, this.prefix, this.suffix, this.randomLen, { path ->
            createNamed(path, OpenOptions.new().append(this.append), this.permissions, this.disableCleanup)
        })

    /**
     * Attempts to make a temporary directory inside of [env.tempDir] whose
     * name will have the prefix, `prefix`. The directory and
     * everything inside it will be automatically deleted once the
     * returned `TempDir` is destroyed.
     *
     * # Resource leaking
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
     * import dir.tempdir
     * import io.github.kotlinmania.rustlang.core.io.error.Error
     * import io.github.kotlinmania.rustlang.core.result.Result
     *
     * val tmpDir = when (val tryResult = Builder.new().tempdir()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * return Result.Ok<Unit, Error>(Unit)
     * ```
     *
     * [resource-leaking]: struct.TempDir.html#resource-leaking
     */
    public open fun tempdir(): Result<TempDir, Error> = this.tempdirIn(tempDir())

    /**
     * Attempts to make a temporary directory inside of `dir`.
     * The directory and everything inside it will be automatically
     * deleted once the returned `TempDir` is destroyed.
     *
     * # Resource leaking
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
     * import dir.tempdirIn
     * import io.github.kotlinmania.rustlang.core.io.error.Error
     * import io.github.kotlinmania.rustlang.core.result.Result
     *
     * val tmpDir = when (val tryResult = Builder.new().tempdirIn("./")) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * return Result.Ok<Unit, Error>(Unit)
     * ```
     *
     * [resource-leaking]: struct.TempDir.html#resource-leaking
     */
    public open fun tempdirIn(dir: Path): Result<TempDir, Error> = createHelper(dir, this.prefix, this.suffix, this.randomLen, { path -> create(path, this.permissions, this.disableCleanup) })

    /**
     * Attempts to create a temporary file (or file-like object) using the
     * provided closure. The closure is passed a temporary file path and
     * returns an [std.io.Result]. The path provided to the closure will be
     * inside of [env.tempDir]. Use [Builder.makeIn] to provide
     * a custom temporary directory. If the closure returns one of the
     * following errors, then another randomized file path is tried:
     *  - [std.io.ErrorKind.AlreadyExists]
     *  - [std.io.ErrorKind.AddrInUse]
     *
     * This can be helpful for taking full control over the file creation, but
     * leaving the temporary file path construction up to the library. This
     * also enables creating a temporary UNIX domain socket, since it is not
     * possible to bind to a socket that already exists.
     *
     * Note that [Builder.append] is ignored when using [Builder.make].
     *
     * # Security
     *
     * This has the same [security implications][security] as
     * [NamedTempFile], but with additional caveats. Specifically, it is up
     * to the closure to ensure that the file does not exist and that such a
     * check is *atomic*. Otherwise, a [time-of-check to time-of-use
     * bug][TOCTOU] could be introduced.
     *
     * For example, the following is **not** secure:
     *
     * ```kotlin
     * import file.tempfile
     * import io.github.kotlinmania.rustlang.core.io.error.Error
     * import io.github.kotlinmania.rustlang.core.io.error.ErrorKind
     * import io.github.kotlinmania.rustlang.core.result.Result
     * import io.github.kotlinmania.rustlang.std.fs.File
     *
     * // This is NOT secure!
     * val tempfile = when (val tryResult = Builder.new().make(closure@{ path ->
     *     if (path.isFile()) {
     *         return@closure Result.Err<R, Error>(ErrorKind.AlreadyExists.into())
     *     }
     *     // Between the check above and the usage below, an attacker could
     *     // have replaced `path` with another file, which would get truncated
     *     // by `File.create`.
     *     File.create(path)
     * })) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * return Result.Ok<Unit, Error>(Unit)
     * ```
     *
     * Note that simply using [std.fs.File.create] alone is not correct
     * because it does not fail if the file already exists:
     *
     * ```kotlin
     * import file.tempfile
     * import io.github.kotlinmania.rustlang.core.io.error.Error
     * import io.github.kotlinmania.rustlang.core.result.Result
     * import io.github.kotlinmania.rustlang.std.fs.File
     *
     * // This could overwrite an existing file
     * val tempfile = when (val tryResult = Builder.new().make({ path -> File.create(path) })) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * return Result.Ok<Unit, Error>(Unit)
     * ```
     * For creating regular temporary files, use [Builder.tempfile] instead
     * to avoid these problems. This function is meant to enable more exotic
     * use-cases.
     *
     * # Resource leaking
     *
     * See [the resource leaking][resource-leaking] docs on `NamedTempFile`.
     *
     * # Errors
     *
     * If the closure returns any error besides
     * [std.io.ErrorKind.AlreadyExists] or
     * [std.io.ErrorKind.AddrInUse], then `Err` is returned.
     *
     * # Examples
     * ```kotlin
     * import io.github.kotlinmania.rustlang.core.io.error.Error
     * import io.github.kotlinmania.rustlang.core.result.Result
     * import io.github.kotlinmania.rustlang.std.os.unix.net.UnixListener
     *
     * val tempsock = when (val tryResult = Builder.new().make({ path -> UnixListener.bind(path) })) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * return Result.Ok<Unit, Error>(Unit)
     * ```
     *
     * [TOCTOU]: https://en.wikipedia.org/wiki/Time-of-checkToTime-of-use
     * [security]: struct.NamedTempFile.html#security
     * [resource-leaking]: struct.NamedTempFile.html#resource-leaking
     */
    public open fun <R> make(f: (Path) -> Result<R, Error>): Result<NamedTempFile<R>, Error> = this.makeIn(tempDir(), f)

    /**
     * This is the same as [Builder.make], except `dir` is used as the base
     * directory for the temporary file path.
     *
     * See [Builder.make] for more details and security implications.
     *
     * # Examples
     * ```kotlin
     * import io.github.kotlinmania.rustlang.core.io.error.Error
     * import io.github.kotlinmania.rustlang.core.result.Result
     * import io.github.kotlinmania.rustlang.std.os.unix.net.UnixListener
     *
     * val tempsock = when (val tryResult = Builder.new().makeIn("./", { path -> UnixListener.bind(path) })) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * return Result.Ok<Unit, Error>(Unit)
     * ```
     */
    public open fun <R> makeIn(dir: Path, f: (Path) -> Result<R, Error>): Result<NamedTempFile<R>, Error> {
        return createHelper(dir, this.prefix, this.suffix, this.randomLen, closure@{ path ->
            Result.Ok<NamedTempFile<R>, Error>(NamedTempFile.fromParts<R>(when (val tryResult = f(path)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return@closure Result.Err<NamedTempFile<R>, Error>(tryResult.errValue()) }, TempPath.new(path, this.disableCleanup)))
        })
    }

    public companion object {
        public fun default(): Builder = Builder(randomLen = NUM_RAND_CHARS, prefix = OsStr.new(".tmp"), suffix = OsStr.new(""), append = false, permissions = null, disableCleanup = false)

        /**
         * Create a new `Builder`.
         *
         * # Examples
         *
         * Create a named temporary file and write some data into it:
         *
         * ```kotlin
         * import file.tempfile
         * import io.github.kotlinmania.rustlang.core.io.error.Error
         * import io.github.kotlinmania.rustlang.core.result.Result
         * import io.github.kotlinmania.rustlang.std.ffi.OsStr
         *
         * val namedTempfile = when (val tryResult = Builder.new().prefix("my-temporary-note").suffix(".txt").randBytes(5).tempfile()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
         * val name = namedTempfile.path().fileName().andThen(OsStr.toStr)
         * if (name != null) {
         *     val name1 = name
         *     check(name1.startsWith("my-temporary-note"))
         *     check(name1.endsWith(".txt"))
         *     check(name1.len() == ("my-temporary-note.txt").length + 5)
         * }
         * return Result.Ok<Unit, Error>(Unit)
         * ```
         *
         * Create a temporary directory and add a file to it:
         *
         * ```kotlin
         * import dir.tempdir
         * import io.github.kotlinmania.rustlang.core.io.error.Error
         * import io.github.kotlinmania.rustlang.core.result.Result
         * import io.github.kotlinmania.rustlang.std.fs.File
         *
         * val dir = when (val tryResult = Builder.new().prefix("my-temporary-dir").randBytes(5).tempdir()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
         * val filePath = dir.path().join("my-temporary-note.txt")
         * var file = when (val tryResult = File.create(filePath)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
         * file.appendLine("Brian was here. Briefly.")
         * // By closing the `TempDir` explicitly, we can check that it has
         * // been deleted successfully. If we don't close it explicitly,
         * // the directory will still be deleted when `dir` goes out
         * // of scope, but we won't know whether deleting the directory
         * // succeeded.
         * drop(file)
         * when (val tryResult = dir.close()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
         * return Result.Ok<Unit, Error>(Unit)
         * ```
         *
         * Create a temporary directory with a chosen prefix under a chosen folder:
         *
         * ```kotlin
         * import dir.tempdirIn
         * import io.github.kotlinmania.rustlang.core.io.error.Error
         * import io.github.kotlinmania.rustlang.core.result.Result
         *
         * val dir = when (val tryResult = Builder.new().prefix("my-temporary-dir").tempdirIn("folder-with-tempdirs")) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
         * return Result.Ok<Unit, Error>(Unit)
         * ```
         */
        public fun new(): Builder = Builder.default()
    }
}
