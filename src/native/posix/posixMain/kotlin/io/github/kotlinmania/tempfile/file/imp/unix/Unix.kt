// port-lint: source file/imp/unix.rs
package io.github.kotlinmania.tempfile.file.imp.unix

import io.github.kotlinmania.rustix.fs.CWD
import io.github.kotlinmania.rustix.fs.RenameFlags
import io.github.kotlinmania.rustix.fs.fstat
import io.github.kotlinmania.rustix.fs.rename
import io.github.kotlinmania.rustix.fs.renameatWith
import io.github.kotlinmania.rustix.fs.unlink
import io.github.kotlinmania.rustix.io.Errno
import io.github.kotlinmania.rustlang.alloc.io.error.new
import io.github.kotlinmania.rustlang.core.io.error.Error
import io.github.kotlinmania.rustlang.core.io.error.ErrorKind
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.sync.atomic.AtomicBool
import io.github.kotlinmania.rustlang.core.sync.atomic.Ordering.Relaxed
import io.github.kotlinmania.rustlang.core.sync.atomic.load
import io.github.kotlinmania.rustlang.core.sync.atomic.new
import io.github.kotlinmania.rustlang.core.sync.atomic.store
import io.github.kotlinmania.rustlang.std.env.currentDir
import io.github.kotlinmania.rustlang.std.ffi.OsStr
import io.github.kotlinmania.rustlang.std.fs.File
import io.github.kotlinmania.rustlang.std.fs.OpenOptions
import io.github.kotlinmania.rustlang.std.fs.Permissions
import io.github.kotlinmania.rustlang.std.fs.hardLink
import io.github.kotlinmania.rustlang.std.fs.removeFile
import io.github.kotlinmania.rustlang.std.os.unix.fs.OpenOptionsExt
import io.github.kotlinmania.rustlang.std.os.unix.fs.PermissionsExt
import io.github.kotlinmania.rustlang.std.path.Path
import io.github.kotlinmania.tempfile.NUM_RAND_CHARS
import io.github.kotlinmania.tempfile.util.createHelper

public fun createNamed(path: Path, openOptions: OpenOptions, permissions: Permissions?): Result<File, Error> {
    openOptions.read(true).write(true).createNew(true)
    run {
        openOptions.mode((permissions?.let({ p -> p.mode() }) ?: 384u))
    }
    return openOptions.open(path)
}

internal fun createUnlinked(path: Path): Result<File, Error> {
    val path1 = path
    val tmp: Any?
    // shadow this to decrease the scope. It can't live longer than `tmp`.
    var path2 = path1
    if (!path2.isAbsolute()) {
        val curDir = when (val tryResult = currentDir()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<File, Error>(tryResult.errValue()) }
        tmp = curDir.join(path2)
        path2 = tmp
    }
    val f = when (val tryResult = createNamed(path2, OpenOptions.new(), null)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<File, Error>(tryResult.errValue()) }
    // don't care whether the path has already been unlinked,
    // but perhaps there are some IO error conditions we should send up?
    removeFile(path2)
    return Result.Ok<File, Error>(f)
}

public fun create(dir: Path): Result<File, Error> = createUnix(dir)

internal fun createUnix(dir: Path): Result<File, Error> = createHelper(dir, OsStr.new(".tmp"), OsStr.new(""), NUM_RAND_CHARS, { path -> createUnlinked(path) })

public fun reopen(file: File, path: Path): Result<File, Error> {
    val newFile = when (val tryResult = OpenOptions.new().read(true).write(true).open(path)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<File, Error>(tryResult.errValue()) }
    val oldMeta = when (val tryResult = fstat(file)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<File, Error>(tryResult.errValue()) }
    val newMeta = when (val tryResult = fstat(newFile)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<File, Error>(tryResult.errValue()) }
    if (oldMeta.stDev != newMeta.stDev || oldMeta.stIno != newMeta.stIno) {
        return Result.Err<File, Error>(Error.new(ErrorKind.NotFound, "original tempfile has been replaced"))
    }
    return Result.Ok<File, Error>(newFile)
}

public fun persist(oldPath: Path, newPath: Path, overwrite: Boolean): Result<Unit, Error> {
    if (overwrite) {
        when (val tryResult = rename(oldPath, newPath)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
    } else {
        // On Linux, apple and redox operating systems, use `renameatWith` to avoid overwriting an
        // existing name, if the kernel and the filesystem support it.
        run {
            val NOSYS: AtomicBool = AtomicBool.new(false)
            if (!NOSYS.load(Relaxed)) {
                run {
                    val matchVal = renameatWith(CWD, oldPath, CWD, newPath, RenameFlags.NOREPLACE)
                    when {
                        matchVal is Result.Ok -> { return Result.Ok<Unit, Error>(Unit) }
                        matchVal is Result.Err && matchVal.errValue() == Errno.NOSYS -> NOSYS.store(true, Relaxed)
                        matchVal is Result.Err && matchVal.errValue() == Errno.INVAL -> {}
                        matchVal is Result.Err -> {
                            val e = matchVal.errValue()
                            return Result.Err<Unit, Error>(e.into())
                        }
                        else -> error("unreachable")
                    }
                }
            }
        }
        // Otherwise use `hardLink` to create the new filesystem name, which
        // will fail if the name already exists, and then `unlink` to remove
        // the old name.
        when (val tryResult = hardLink(oldPath, newPath)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
        // Ignore unlink errors. Can we do better?
        unlink(oldPath)
    }
    return Result.Ok<Unit, Error>(Unit)
}

public fun keep(arg0: Path): Result<Unit, Error> = Result.Ok<Unit, Error>(Unit)
