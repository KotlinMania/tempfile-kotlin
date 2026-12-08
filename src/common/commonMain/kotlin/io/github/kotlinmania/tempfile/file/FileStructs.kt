package io.github.kotlinmania.tempfile.file

import io.github.kotlinmania.rustlang.alloc.alloc.Global
import io.github.kotlinmania.rustlang.alloc.io.error.new
import io.github.kotlinmania.rustlang.alloc.io.read.Read
import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.core.convert.AsRef
import io.github.kotlinmania.rustlang.core.error.Error
import io.github.kotlinmania.rustlang.core.fmt.Arguments
import io.github.kotlinmania.rustlang.core.fmt.fmt
import io.github.kotlinmania.rustlang.core.fmt.writeFmt
import io.github.kotlinmania.rustlang.core.io.error.ErrorKind
import io.github.kotlinmania.rustlang.core.io.ioslice.IoSlice
import io.github.kotlinmania.rustlang.core.io.ioslice.IoSliceMut
import io.github.kotlinmania.rustlang.core.io.seek.Seek
import io.github.kotlinmania.rustlang.core.io.seek.SeekFrom
import io.github.kotlinmania.rustlang.core.io.write.Write
import io.github.kotlinmania.rustlang.core.mem.forget
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.std.env.currentDir
import io.github.kotlinmania.rustlang.std.ffi.OsStr
import io.github.kotlinmania.rustlang.std.fs.File
import io.github.kotlinmania.rustlang.std.fs.removeFile
import io.github.kotlinmania.rustlang.std.os.fd.AsFd
import io.github.kotlinmania.rustlang.std.os.fd.AsRawFd
import io.github.kotlinmania.rustlang.std.os.fd.BorrowedFd
import io.github.kotlinmania.rustlang.std.os.fd.RawFd
import io.github.kotlinmania.rustlang.std.os.windows.io.AsHandle
import io.github.kotlinmania.rustlang.std.os.windows.io.AsRawHandle
import io.github.kotlinmania.rustlang.std.os.windows.io.BorrowedHandle
import io.github.kotlinmania.rustlang.std.os.windows.io.RawHandle
import io.github.kotlinmania.rustlang.std.path.Path
import io.github.kotlinmania.rustlang.std.path.PathBuf
import io.github.kotlinmania.tempfile.Builder
import io.github.kotlinmania.tempfile.error.withErrPath
import io.github.kotlinmania.tempfile.file.imp.unix.persist

/**
 * Error returned when persisting a temporary file path fails.
 */
public open class PathPersistError(
    /**
     * The underlying IO error.
     */
    public var error: io.github.kotlinmania.rustlang.core.io.error.Error,
    /**
     * The temporary file path that couldn't be persisted.
     */
    public var path: TempPath,
) : Error {
    override fun toString(): String = "PathPersistError(error=$error, path=$path)"

    public open fun fmt(f: StringBuilder): Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> = run { f.append("failed to persist temporary file path: ${this.error}"); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }

    public override fun source(): Error? = this.error

    public companion object
}

/**
 * A path to a named temporary file without an open file handle.
 *
 * This is useful when the temporary file needs to be used by a child process,
 * for example.
 *
 * When dropped, the temporary file is deleted unless `disableCleanup(true)` was called on the
 * builder that constructed this temporary file and/or was called on either this `TempPath` or the
 * `NamedTempFile` from which this `TempPath` was constructed.
 */
public open class TempPath(
    public var path: Path,
    internal var disableCleanup: Boolean,
) : AsRef<Path> {
    /**
     * Close and remove the temporary file.
     *
     * Use this if you want to detect errors in deleting the file.
     *
     * # Errors
     *
     * If the file cannot be deleted, `Err` is returned.
     *
     * # Examples
     *
     * ```kotlin
     * import io.github.kotlinmania.rustlang.core.io.error.Error
     * import io.github.kotlinmania.rustlang.core.result.Result
     *
     * val file = when (val tryResult = NamedTempFile.new()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * // Close the file, but keep the path to it around.
     * val path = file.intoTempPath()
     * // By closing the `TempPath` explicitly, we can check that it has
     * // been deleted successfully. If we don't close it explicitly, the
     * // file will still be deleted when `file` goes out of scope, but we
     * // won't know whether deleting the file succeeded.
     * when (val tryResult = path.close()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * return Result.Ok<Unit, Error>(Unit)
     * ```
     */
    public open fun close(): Result<Unit, io.github.kotlinmania.rustlang.core.io.error.Error> {
        val result = removeFile(this.path).withErrPath({ this.path })
        this.path = PathBuf.new().intoBoxedPath()
        forget(this)
        return result
    }

    /**
     * Persist the temporary file at the target path.
     *
     * If a file exists at the target path, persist will atomically replace it.
     * If this method fails, it will return `self` in the resulting
     * [PathPersistError].
     *
     * Note: Temporary files cannot be persisted across filesystems. Also
     * neither the file contents nor the containing directory are
     * synchronized, so the update may not yet have reached the disk when
     * `persist` returns.
     *
     * # Security
     *
     * Only use this method if you're positive that a temporary file cleaner
     * won't have deleted your file. Otherwise, you might end up persisting an
     * attacker controlled file.
     *
     * # Errors
     *
     * If the file cannot be moved to the new location, `Err` is returned.
     *
     * # Examples
     *
     * ```kotlin
     * import io.github.kotlinmania.rustlang.core.io.error.Error
     * import io.github.kotlinmania.rustlang.core.result.Result
     *
     * var file = when (val tryResult = NamedTempFile.new()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * file.appendLine("Brian was here. Briefly.")
     * val path = file.intoTempPath()
     * when (val tryResult = path.persist("./savedFile.txt")) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * return Result.Ok<Unit, Error>(Unit)
     * ```
     *
     * [PathPersistError]: struct.PathPersistError.html
     */
    public open fun persist(newPath: Path): Result<Unit, PathPersistError> =
        run {
            val matchVal = io.github.kotlinmania.tempfile.file.imp.unix.persist(this.path, newPath, true)
            when (matchVal) { is Result.Ok -> {
                // Don't drop `self`. We don't want to try deleting the old
                // temporary file path. (It'll fail, but the failure is never
                // seen.)
                this.path = PathBuf.new().intoBoxedPath()
                forget(this)
                Result.Ok<Unit, PathPersistError>(Unit)
            }; is Result.Err -> {
                val e = matchVal.errValue()
                Result.Err<Unit, PathPersistError>(PathPersistError(error = e, path = this))
            } }
        }

    /**
     * Persist the temporary file at the target path if and only if no file exists there.
     *
     * If a file exists at the target path, fail. If this method fails, it will
     * return `self` in the resulting [PathPersistError].
     *
     * Note: Temporary files cannot be persisted across filesystems. Also Note:
     * This method is not atomic. It can leave the original link to the
     * temporary file behind.
     *
     * # Security
     *
     * Only use this method if you're positive that a temporary file cleaner
     * won't have deleted your file. Otherwise, you might end up persisting an
     * attacker controlled file.
     *
     * # Errors
     *
     * If the file cannot be moved to the new location or a file already exists
     * there, `Err` is returned.
     *
     * # Examples
     *
     * ```kotlin
     * import io.github.kotlinmania.rustlang.core.io.error.Error
     * import io.github.kotlinmania.rustlang.core.result.Result
     *
     * var file = when (val tryResult = NamedTempFile.new()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * file.appendLine("Brian was here. Briefly.")
     * val path = file.intoTempPath()
     * when (val tryResult = path.persistNoclobber("./savedFile.txt")) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * return Result.Ok<Unit, Error>(Unit)
     * ```
     *
     * [PathPersistError]: struct.PathPersistError.html
     */
    public open fun persistNoclobber(newPath: Path): Result<Unit, PathPersistError> =
        run {
            val matchVal = persist(this.path, newPath, false)
            when (matchVal) { is Result.Ok -> {
                // Don't drop `self`. We don't want to try deleting the old
                // temporary file path. (It'll fail, but the failure is never
                // seen.)
                this.path = PathBuf.new().intoBoxedPath()
                forget(this)
                Result.Ok<Unit, PathPersistError>(Unit)
            }; is Result.Err -> {
                val e = matchVal.errValue()
                Result.Err<Unit, PathPersistError>(PathPersistError(error = e, path = this))
            } }
        }

    /**
     * Keep the temporary file from being deleted. This function will turn the
     * temporary file into a non-temporary file without moving it.
     *
     * # Errors
     *
     * On some platforms (e.g., Windows), we need to mark the file as
     * non-temporary. This operation could fail.
     *
     * # Examples
     *
     * ```kotlin
     * import io.github.kotlinmania.rustlang.core.io.error.Error
     * import io.github.kotlinmania.rustlang.core.result.Result
     *
     * var file = when (val tryResult = NamedTempFile.new()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * file.appendLine("Brian was here. Briefly.")
     * val path = file.intoTempPath()
     * val path1 = when (val tryResult = path.keep()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * return Result.Ok<Unit, Error>(Unit)
     * ```
     *
     * [PathPersistError]: struct.PathPersistError.html
     */
    public open fun keep(): Result<PathBuf, PathPersistError> =
        run {
            val matchVal = io.github.kotlinmania.tempfile.file.imp.unix.keep(this.path)
            when (matchVal) { is Result.Ok -> {
                this.disableCleanup(true)
                Result.Ok<PathBuf, PathPersistError>((this.path).also { this.path = PathBuf.new().intoBoxedPath() }.intoPathBuf())
            }; is Result.Err -> {
                val e = matchVal.errValue()
                Result.Err<PathBuf, PathPersistError>(PathPersistError(error = e, path = this))
            } }
        }

    /**
     * Disable cleanup of the temporary file. If `disableCleanup` is `true`, the temporary file
     * will not be deleted when this `TempPath` is dropped. This method is equivalent to calling
     * [Builder.disableCleanup] when creating the original `NamedTempFile`, which see for
     * relevant warnings.
     *
     * **NOTE:** this method is primarily useful for testing/debugging. If you want to simply turn
     * a temporary file-path into a non-temporary file-path, prefer [TempPath.keep].
     */
    public open fun disableCleanup(disableCleanup: Boolean) {
        this.disableCleanup = disableCleanup
    }

    public open fun fmt(f: StringBuilder): Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> = this.path.fmt(f)

    public open fun drop() {
        if (!this.disableCleanup) {
            removeFile(this.path)
        }
    }

    public open fun deref(): Path = this.path

    public override fun asRef(): Path = this.path

    public open fun asRefOsStr(): OsStr = this.path.asOsStr()

    public companion object {
        public fun from(error: PathPersistError): TempPath = error.path

        /**
         * Create a new TempPath from an existing path. This can be done even if no file exists at the
         * given path.
         *
         * This is mostly useful for interacting with libraries and external components that provide
         * files to be consumed or expect a path with no existing file to be given.
         *
         * When passed a relative path, this function first tries to make it absolute (relative to the
         * current directory). If this fails, this function uses the relative path as-is.
         *
         * **DEPRECATED:** Use [TempPath.tryFromPath] instead to handle the case where looking up
         * the current directory fails.
         */
        public fun fromPath(path: PathBuf): TempPath {
            val path1 = path
            var path2 = path1.into()
            // Best effort to resolve a relative path. If we fail, we keep the path as-is to
            // preserve backwards compatibility.
            //
            // Ignore empty paths entirely. There's nothing we can do about them.
            if (path2 != Path.new("") && !path2.isAbsolute()) {
                when (val matchVal = currentDir()) {
                    is Result.Ok -> {
                        val curDir = matchVal.okValue()
                        path2 = curDir.join(path2)
                    }
                    else -> {}
                }
            }
            return TempPath(path = path2.intoBoxedPath(), disableCleanup = false)
        }

        /**
         * Create a new TempPath from an existing path. This can be done even if no file exists at the
         * given path.
         *
         * This is mostly useful for interacting with libraries and external components that provide
         * files to be consumed or expect a path with no existing file to be given.
         *
         * Relative paths are resolved relative to the current working directory. If the passed path is
         * empty or if the current working directory cannot be determined, this function returns an
         * error.
         *
         * **NOTE:** this function does not check if the target path exists.
         */
        public fun tryFromPath(path: PathBuf): Result<TempPath, io.github.kotlinmania.rustlang.core.io.error.Error> {
            val path1 = path
            var path2 = path1.into()
            if (!path2.isAbsolute()) {
                if (path2 == Path.new("")) {
                    return Result.Err<TempPath, io.github.kotlinmania.rustlang.core.io.error.Error>(io.github.kotlinmania.rustlang.core.io.error.Error.new(ErrorKind.InvalidInput, "cannot construct a TempPath from an empty path"))
                }
                val cwd = when (val tryResult = currentDir()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<TempPath, io.github.kotlinmania.rustlang.core.io.error.Error>(tryResult.errValue()) }
                cwd.push(path2)
                path2 = cwd
            }
            return Result.Ok<TempPath, io.github.kotlinmania.rustlang.core.io.error.Error>(TempPath(path = path2.intoBoxedPath(), disableCleanup = false))
        }

        public fun new(path: PathBuf, disableCleanup: Boolean): TempPath = TempPath(path = path.intoBoxedPath(), disableCleanup = disableCleanup)
    }
}

/**
 * A named temporary file.
 *
 * The default constructor, [NamedTempFile.new], creates files in
 * the location returned by [env.tempDir], but `NamedTempFile`
 * can be configured to manage a temporary file in any location
 * by constructing with [NamedTempFile.newIn].
 *
 * # Security
 *
 * Most operating systems employ temporary file cleaners to delete old
 * temporary files. Unfortunately these temporary file cleaners don't always
 * reliably _detect_ whether the temporary file is still being used.
 *
 * Specifically, the following sequence of events can happen:
 *
 * 1. A user creates a temporary file with `NamedTempFile.new()`.
 * 2. Time passes.
 * 3. The temporary file cleaner deletes (unlinks) the temporary file from the
 *    filesystem.
 * 4. Some other program creates a new file to replace this deleted temporary
 *    file.
 * 5. The user tries to re-open the temporary file (in the same program or in a
 *    different program) by path. Unfortunately, they'll end up opening the
 *    file created by the other program, not the original file.
 *
 * ## Operating System Specific Concerns
 *
 * The behavior of temporary files and temporary file cleaners differ by
 * operating system.
 *
 * ### Windows
 *
 * On Windows, temporary files are, by default, created in per-user temporary
 * file directories so only an application running as the same user would be
 * able to interfere (which they could do anyways). However, an application
 * running as the same user can still _accidentally_ re-create deleted
 * temporary files if the number of random bytes in the temporary file name is
 * too small.
 *
 * ### MacOS
 *
 * Like on Windows, temporary files are created in per-user temporary file
 * directories by default so calling `NamedTempFile.new()` should be
 * relatively safe.
 *
 * ### Linux
 *
 * Unfortunately, most _Linux_ distributions don't create per-user temporary
 * file directories. Worse, systemd's tmpfiles daemon (a common temporary file
 * cleaner) will happily remove open temporary files if they haven't been
 * modified within the last 10 days.
 *
 * # Resource Leaking
 *
 * If the program exits before the `NamedTempFile` destructor is
 * run, the temporary file will not be deleted. This can happen
 * if the process exits using [std.process.exit], a segfault occurs,
 * receiving an interrupt signal like `SIGINT` that is not handled, or by using
 * a statically declared `NamedTempFile` instance (like with [lazyStatic]).
 *
 * Use the [tempfile] function unless you need a named file path.
 *
 * [tempfile]: fn.tempfile.html
 * [NamedTempFile.new]: #method.new
 * [NamedTempFile.newIn]: #method.newIn
 * [std.process.exit]: http://doc.rust-lang.org/std/process/fn.exit.html
 * [lazyStatic]: https://github.com/rust-lang-nursery/lazy-static.rs/issues/62
 */
public open class NamedTempFile<F>(
    internal var path: TempPath,
    public var file: F,
) : AsRef<Path> {
    public open fun fmt(f: StringBuilder): Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> = run { f.append("NamedTempFile(${this.path})"); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }

    public override fun asRef(): Path = this.path()

    /**
     * Get the temporary file's path.
     *
     * # Security
     *
     * Referring to a temporary file's path may not be secure in all cases.
     * Please read the security section on the top level documentation of this
     * type for details.
     *
     * # Examples
     *
     * ```kotlin
     * import io.github.kotlinmania.rustlang.core.io.error.Error
     * import io.github.kotlinmania.rustlang.core.result.Result
     *
     * val file = when (val tryResult = NamedTempFile.new()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * println("${file.path()}")
     * return Result.Ok<Unit, Error>(Unit)
     * ```
     */
    public open fun path(): Path = this.path.deref()

    /**
     * Close and remove the temporary file.
     *
     * Use this if you want to detect errors in deleting the file.
     *
     * # Errors
     *
     * If the file cannot be deleted, `Err` is returned.
     *
     * # Examples
     *
     * ```kotlin
     * import io.github.kotlinmania.rustlang.core.io.error.Error
     * import io.github.kotlinmania.rustlang.core.result.Result
     *
     * val file = when (val tryResult = NamedTempFile.new()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * // By closing the `NamedTempFile` explicitly, we can check that it has
     * // been deleted successfully. If we don't close it explicitly,
     * // the file will still be deleted when `file` goes out
     * // of scope, but we won't know whether deleting the file
     * // succeeded.
     * when (val tryResult = file.close()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * return Result.Ok<Unit, Error>(Unit)
     * ```
     */
    public open fun close(): Result<Unit, io.github.kotlinmania.rustlang.core.io.error.Error> {
        val path = this.path
        return path.close()
    }

    /**
     * Persist the temporary file at the target path.
     *
     * If a file exists at the target path, persist will atomically replace it.
     * If this method fails, it will return `self` in the resulting
     * [PersistError].
     *
     * **Note:** Temporary files cannot be persisted across filesystems. Also
     * neither the file contents nor the containing directory are
     * synchronized, so the update may not yet have reached the disk when
     * `persist` returns.
     *
     * # Security
     *
     * This method persists the temporary file using its path and may not be
     * secure in all cases. Please read the security section on the top
     * level documentation of this type for details.
     *
     * # Errors
     *
     * If the file cannot be moved to the new location, `Err` is returned.
     *
     * # Examples
     *
     * ```kotlin
     * import io.github.kotlinmania.rustlang.core.io.error.Error
     * import io.github.kotlinmania.rustlang.core.result.Result
     *
     * val file = when (val tryResult = NamedTempFile.new()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * var persistedFile = when (val tryResult = file.persist("./savedFile.txt")) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * persistedFile.appendLine("Brian was here. Briefly.")
     * return Result.Ok<Unit, Error>(Unit)
     * ```
     *
     * [PersistError]: struct.PersistError.html
     */
    public open fun persist(newPath: Path): Result<F, PersistError<F>> {
        val path = this.path
        val file = this.file
        return run {
            val matchVal = path.persist(newPath)
            when (matchVal) { is Result.Ok -> {
                Result.Ok<F, PersistError<F>>(file)
            }; is Result.Err -> {
                val err = matchVal.errValue()
                val error = err.error
                val path1 = err.path
                Result.Err<F, PersistError<F>>(PersistError(file = NamedTempFile(path = path1, file = file), error = error))
            } }
        }
    }

    /**
     * Persist the temporary file at the target path if and only if no file exists there.
     *
     * If a file exists at the target path, fail. If this method fails, it will
     * return `self` in the resulting PersistError.
     *
     * **Note:** Temporary files cannot be persisted across filesystems.
     *
     * **Atomicity:** This method is not guaranteed to be atomic on all platforms, although it will
     * generally be atomic on Windows and modern Linux filesystems. While it will never overwrite a
     * file at the target path, it may leave the original link to the temporary file behind leaving
     * you with two [hard links][hardlink] in your filesystem pointing at the same underlying file.
     * This can happen if either (a) we lack permission to "unlink" the original filename; (b) this
     * program crashes while persisting the temporary file; or (c) the filesystem is removed,
     * unmounted, etc. while we're performing this operation.
     *
     * # Security
     *
     * This method persists the temporary file using its path and may not be
     * secure in all cases. Please read the security section on the top
     * level documentation of this type for details.
     *
     * # Errors
     *
     * If the file cannot be moved to the new location or a file already exists there,
     * `Err` is returned.
     *
     * # Examples
     *
     * ```kotlin
     * import io.github.kotlinmania.rustlang.core.io.error.Error
     * import io.github.kotlinmania.rustlang.core.result.Result
     *
     * val file = when (val tryResult = NamedTempFile.new()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * var persistedFile = when (val tryResult = file.persistNoclobber("./savedFile.txt")) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * persistedFile.appendLine("Brian was here. Briefly.")
     * return Result.Ok<Unit, Error>(Unit)
     * ```
     *
     * [hardlink]: https://en.wikipedia.org/wiki/HardLink
     */
    public open fun persistNoclobber(newPath: Path): Result<F, PersistError<F>> {
        val path = this.path
        val file = this.file
        return run {
            val matchVal = path.persistNoclobber(newPath)
            when (matchVal) { is Result.Ok -> {
                Result.Ok<F, PersistError<F>>(file)
            }; is Result.Err -> {
                val err = matchVal.errValue()
                val error = err.error
                val path1 = err.path
                Result.Err<F, PersistError<F>>(PersistError(file = NamedTempFile(path = path1, file = file), error = error))
            } }
        }
    }

    /**
     * Keep the temporary file from being deleted. This function will turn the
     * temporary file into a non-temporary file without moving it.
     *
     * # Errors
     *
     * On some platforms (e.g., Windows), we need to mark the file as
     * non-temporary. This operation could fail.
     *
     * # Examples
     *
     * ```kotlin
     * import io.github.kotlinmania.rustlang.core.io.error.Error
     * import io.github.kotlinmania.rustlang.core.result.Result
     *
     * var file = when (val tryResult = NamedTempFile.new()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * file.appendLine("Brian was here. Briefly.")
     * val (file1, path) = when (val tryResult = file.keep()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
     * return Result.Ok<Unit, Error>(Unit)
     * ```
     *
     * [PathPersistError]: struct.PathPersistError.html
     */
    public open fun keep(): Result<Pair<F, PathBuf>, PersistError<F>> {
        val (file, path) = Pair(this.file, this.path)
        return run {
            val matchVal = path.keep()
            when {
                matchVal is Result.Ok -> {
                    val path1 = matchVal.okValue()
                    Result.Ok<Pair<F, PathBuf>, PersistError<F>>(Pair(file, path1))
                }
                matchVal is Result.Err -> {
                    val errValueVal = matchVal.errValue()
                    val error = errValueVal.error
                    val path2 = errValueVal.path
                    Result.Err<Pair<F, PathBuf>, PersistError<F>>(PersistError(file = NamedTempFile(path = path2, file = file), error = error))
                }
                else -> error("unreachable")
            }
        }
    }

    /**
     * Disable cleanup of the temporary file. If `disableCleanup` is `true`, the temporary file
     * will not be deleted when this `TempPath` is dropped. This method is equivalent to calling
     * [Builder.disableCleanup] when creating the original `NamedTempFile`, which see for
     * relevant warnings.
     *
     * **NOTE:** this method is primarily useful for testing/debugging. If you want to simply turn
     * a temporary file into a non-temporary file, prefer [NamedTempFile.keep].
     */
    public open fun disableCleanup(disableCleanup: Boolean) {
        this.path.disableCleanup(disableCleanup)
    }

    /**
     * Get a reference to the underlying file.
     */
    public open fun asFile(): F = this.file

    /**
     * Get a mutable reference to the underlying file.
     */
    public open fun asFileMut(): kotlin.reflect.KMutableProperty0<F> {
        return this::file
    }

    /**
     * Turn this named temporary file into an "unnamed" temporary file as if you
     * had constructed it with [tempfile].
     *
     * The underlying file will be removed from the filesystem but the returned [File]
     * can still be read/written.
     */
    public open fun intoFile(): F = this.file

    /**
     * Closes the file, leaving only the temporary file path.
     *
     * This is useful when another process must be able to open the temporary
     * file.
     */
    public open fun intoTempPath(): TempPath = this.path

    /**
     * Converts the named temporary file into its constituent parts.
     *
     * Note: When the path is dropped, the underlying file will be removed from the filesystem but
     * the returned [File] can still be read/written.
     */
    public open fun intoParts(): Pair<F, TempPath> = Pair(this.file, this.path)

    public companion object {
        public fun <F> from(error: PersistError<F>): NamedTempFile<F> = error.file

        /**
         * Creates a `NamedTempFile` from its constituent parts.
         *
         * This can be used with [NamedTempFile.intoParts] to reconstruct the
         * `NamedTempFile`.
         */
        public fun <F> fromParts(file: F, path: TempPath): NamedTempFile<F> = NamedTempFile(file = file, path = path)
    }
}

/**
 * Create a new named temporary file.
 *
 * See [Builder] for more configuration.
 *
 * # Security
 *
 * This will create a temporary file in the default temporary file
 * directory (platform dependent). This has security implications on many
 * platforms so please read the security section of this type's
 * documentation.
 *
 * Reasons to use this method:
 *
 *   1. The file has a short scope and your temporary file cleaner is
 *      sane (doesn't delete recently accessed files).
 *
 *   2. You trust every user on your system (i.e. you are the only user).
 *
 *   3. You have disabled your system's temporary file cleaner or verified
 *      that your system doesn't have a temporary file cleaner.
 *
 * Reasons not to use this method:
 *
 *   1. You'll fix it later. No you won't.
 *
 *   2. You don't care about the security of the temporary file. If none of
 *      the "reasons to use this method" apply, referring to a temporary
 *      file by name may allow an attacker to create/overwrite your
 *      non-temporary files. There are exceptions but if you don't already
 *      know them, don't use this method.
 *
 * # Errors
 *
 * If the file can not be created, `Err` is returned.
 *
 * # Examples
 *
 * Create a named temporary file and write some data to it:
 *
 * ```kotlin
 * import io.github.kotlinmania.rustlang.core.io.error.Error
 * import io.github.kotlinmania.rustlang.core.result.Result
 *
 * var file = when (val tryResult = NamedTempFile.new()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
 * file.appendLine("Brian was here. Briefly.")
 * return Result.Ok<Unit, Error>(Unit)
 * ```
 *
 * [Builder]: struct.Builder.html
 */
public fun NamedTempFile.Companion.new(): Result<NamedTempFile<File>, io.github.kotlinmania.rustlang.core.io.error.Error> = Builder.new().tempfile()

/**
 * Create a new named temporary file in the specified directory.
 *
 * This is equivalent to:
 *
 * ```ignore
 * Builder.new().tempfileIn(dir)
 * ```
 *
 * See [NamedTempFile.new] for details.
 *
 * [NamedTempFile.new]: #method.new
 */
public fun NamedTempFile.Companion.newIn(dir: Path): Result<NamedTempFile<File>, io.github.kotlinmania.rustlang.core.io.error.Error> = Builder.new().tempfileIn(dir)

/**
 * Create a new named temporary file with the specified filename suffix.
 *
 * See [NamedTempFile.new] for details.
 *
 * [NamedTempFile.new]: #method.new
 */
public fun NamedTempFile.Companion.withSuffix(suffix: OsStr): Result<NamedTempFile<File>, io.github.kotlinmania.rustlang.core.io.error.Error> = Builder.new().suffix(suffix).tempfile()

/**
 * Create a new named temporary file with the specified filename suffix,
 * in the specified directory.
 *
 * This is equivalent to:
 *
 * ```ignore
 * Builder.new().suffix(&suffix).tempfileIn(directory)
 * ```
 *
 * See [NamedTempFile.new] for details.
 *
 * [NamedTempFile.new]: #method.new
 */
public fun NamedTempFile.Companion.withSuffixIn(suffix: OsStr, dir: Path): Result<NamedTempFile<File>, io.github.kotlinmania.rustlang.core.io.error.Error> = Builder.new().suffix(suffix).tempfileIn(dir)

/**
 * Create a new named temporary file with the specified filename prefix.
 *
 * See [NamedTempFile.new] for details.
 *
 * [NamedTempFile.new]: #method.new
 */
public fun NamedTempFile.Companion.withPrefix(prefix: OsStr): Result<NamedTempFile<File>, io.github.kotlinmania.rustlang.core.io.error.Error> = Builder.new().prefix(prefix).tempfile()

/**
 * Create a new named temporary file with the specified filename prefix,
 * in the specified directory.
 *
 * This is equivalent to:
 *
 * ```ignore
 * Builder.new().prefix(&prefix).tempfileIn(directory)
 * ```
 *
 * See [NamedTempFile.new] for details.
 *
 * [NamedTempFile.new]: #method.new
 */
public fun NamedTempFile.Companion.withPrefixIn(prefix: OsStr, dir: Path): Result<NamedTempFile<File>, io.github.kotlinmania.rustlang.core.io.error.Error> = Builder.new().prefix(prefix).tempfileIn(dir)

/**
 * Securely reopen the temporary file.
 *
 * This function is useful when you need multiple independent handles to
 * the same file. It's perfectly fine to drop the original `NamedTempFile`
 * while holding on to `File`s returned by this function; the `File`s will
 * remain usable. However, they may not be nameable.
 *
 * # Errors
 *
 * If the file cannot be reopened, `Err` is returned.
 *
 * # Security
 *
 * Unlike `File.open(myTempFile.path())`, `NamedTempFile.reopen()`
 * guarantees that the re-opened file is the _same_ file, even in the
 * presence of pathological temporary file cleaners.
 *
 * # Examples
 *
 * ```kotlin
 * import io.github.kotlinmania.rustlang.core.io.error.Error
 * import io.github.kotlinmania.rustlang.core.result.Result
 *
 * val file = when (val tryResult = NamedTempFile.new()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
 * val anotherHandle = when (val tryResult = file.reopen()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
 * return Result.Ok<Unit, Error>(Unit)
 * ```
 */
public fun NamedTempFile<File>.reopen(): Result<File, io.github.kotlinmania.rustlang.core.io.error.Error> = io.github.kotlinmania.tempfile.file.imp.unix.reopen(this.asFile(), this.path()).withErrPath({ this.path() })

public fun <F : Read<F>> NamedTempFile<F>.read(buf: MutableList<UByte>): Result<Int, io.github.kotlinmania.rustlang.core.io.error.Error> = this.asFileMut().get().read(buf).withErrPath({ this.path() })

public fun <F : Read<F>> NamedTempFile<F>.readVectored(bufs: MutableList<IoSliceMut>): Result<Int, io.github.kotlinmania.rustlang.core.io.error.Error> = this.asFileMut().get().readVectored(bufs).withErrPath({ this.path() })

public fun <F : Read<F>> NamedTempFile<F>.readToEnd(buf: Vec<UByte, Global>): Result<Int, io.github.kotlinmania.rustlang.core.io.error.Error> = this.asFileMut().get().readToEnd(buf).withErrPath({ this.path() })

public fun <F : Read<F>> NamedTempFile<F>.readToString(buf: RustAllocString): Result<Int, io.github.kotlinmania.rustlang.core.io.error.Error> = this.asFileMut().get().readToString(buf).withErrPath({ this.path() })

public fun <F : Read<F>> NamedTempFile<F>.readExact(buf: MutableList<UByte>): Result<Unit, io.github.kotlinmania.rustlang.core.io.error.Error> = this.asFileMut().get().readExact(buf).withErrPath({ this.path() })

@kotlin.jvm.JvmName("NamedTempFileReadOverload2") public fun NamedTempFile<File>.read(buf: MutableList<UByte>): Result<Int, io.github.kotlinmania.rustlang.core.io.error.Error> = this.asFile().read(buf).withErrPath({ this.path() })

@kotlin.jvm.JvmName("NamedTempFileReadVectoredOverload2") public fun NamedTempFile<File>.readVectored(bufs: MutableList<IoSliceMut>): Result<Int, io.github.kotlinmania.rustlang.core.io.error.Error> = this.asFile().readVectored(bufs).withErrPath({ this.path() })

@kotlin.jvm.JvmName("NamedTempFileReadToEndOverload2") public fun NamedTempFile<File>.readToEnd(buf: Vec<UByte, Global>): Result<Int, io.github.kotlinmania.rustlang.core.io.error.Error> = this.asFile().readToEnd(buf).withErrPath({ this.path() })

@kotlin.jvm.JvmName("NamedTempFileReadToStringOverload2") public fun NamedTempFile<File>.readToString(buf: RustAllocString): Result<Int, io.github.kotlinmania.rustlang.core.io.error.Error> = this.asFile().readToString(buf).withErrPath({ this.path() })

@kotlin.jvm.JvmName("NamedTempFileReadExactOverload2") public fun NamedTempFile<File>.readExact(buf: MutableList<UByte>): Result<Unit, io.github.kotlinmania.rustlang.core.io.error.Error> = this.asFile().readExact(buf).withErrPath({ this.path() })

public fun <F : Write<F>> NamedTempFile<F>.write(buf: List<UByte>): Result<Int, io.github.kotlinmania.rustlang.core.io.error.Error> = this.asFileMut().get().write(buf).withErrPath({ this.path() })

public fun <F : Write<F>> NamedTempFile<F>.flush(): Result<Unit, io.github.kotlinmania.rustlang.core.io.error.Error> = this.asFileMut().get().flush().withErrPath({ this.path() })

public fun <F : Write<F>> NamedTempFile<F>.writeVectored(bufs: List<IoSlice>): Result<Int, io.github.kotlinmania.rustlang.core.io.error.Error> = this.asFileMut().get().writeVectored(bufs).withErrPath({ this.path() })

public fun <F : Write<F>> NamedTempFile<F>.writeAll(buf: List<UByte>): Result<Unit, io.github.kotlinmania.rustlang.core.io.error.Error> = this.asFileMut().get().writeAll(buf).withErrPath({ this.path() })

public fun <F : Write<F>> NamedTempFile<F>.writeFmt(fmt: Arguments): Result<Unit, io.github.kotlinmania.rustlang.core.io.error.Error> = this.asFileMut().get().writeFmt(fmt).withErrPath({ this.path() })

@kotlin.jvm.JvmName("NamedTempFileWriteOverload2") public fun NamedTempFile<File>.write(buf: List<UByte>): Result<Int, io.github.kotlinmania.rustlang.core.io.error.Error> = this.asFile().write(buf).withErrPath({ this.path() })

@kotlin.jvm.JvmName("NamedTempFileFlushOverload2") public fun NamedTempFile<File>.flush(): Result<Unit, io.github.kotlinmania.rustlang.core.io.error.Error> = this.asFile().flush().withErrPath({ this.path() })

@kotlin.jvm.JvmName("NamedTempFileWriteVectoredOverload2") public fun NamedTempFile<File>.writeVectored(bufs: List<IoSlice>): Result<Int, io.github.kotlinmania.rustlang.core.io.error.Error> = this.asFile().writeVectored(bufs).withErrPath({ this.path() })

@kotlin.jvm.JvmName("NamedTempFileWriteAllOverload2") public fun NamedTempFile<File>.writeAll(buf: List<UByte>): Result<Unit, io.github.kotlinmania.rustlang.core.io.error.Error> = this.asFile().writeAll(buf).withErrPath({ this.path() })

@kotlin.jvm.JvmName("NamedTempFileWriteFmtOverload2") public fun NamedTempFile<File>.writeFmt(fmt: Arguments): Result<Unit, io.github.kotlinmania.rustlang.core.io.error.Error> = this.asFile().writeFmt(fmt).withErrPath({ this.path() })

public fun <F : Seek> NamedTempFile<F>.seek(pos: SeekFrom): Result<ULong, io.github.kotlinmania.rustlang.core.io.error.Error> = this.asFileMut().get().seek(pos).withErrPath({ this.path() })

@kotlin.jvm.JvmName("NamedTempFileSeekOverload2") public fun NamedTempFile<File>.seek(pos: SeekFrom): Result<ULong, io.github.kotlinmania.rustlang.core.io.error.Error> = this.asFile().seek(pos).withErrPath({ this.path() })

public fun <F : AsFd> NamedTempFile<F>.asFd(): BorrowedFd = this.asFile().asFd()

public fun <F : AsRawFd> NamedTempFile<F>.asRawFd(): RawFd = this.asFile().asRawFd()

public fun <F : AsHandle> NamedTempFile<F>.asHandle(): BorrowedHandle = this.asFile().asHandle()

public fun <F : AsRawHandle> NamedTempFile<F>.asRawHandle(): RawHandle = this.asFile().asRawHandle()

/**
 * Error returned when persisting a temporary file fails.
 */
public open class PersistError<F>(
    /**
     * The underlying IO error.
     */
    public var error: io.github.kotlinmania.rustlang.core.io.error.Error,
    /**
     * The temporary file that couldn't be persisted.
     */
    public var file: NamedTempFile<F>,
) : Error {
    public open fun fmt(f: StringBuilder): Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> = run { f.append("PersistError(${this.error})"); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }

    public open fun fmtDisplay(f: StringBuilder): Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> = run { f.append("failed to persist temporary file: ${this.error}"); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }

    public override fun source(): Error? = this.error

    public companion object
}
