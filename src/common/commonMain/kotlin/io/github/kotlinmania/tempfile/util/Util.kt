// port-lint: source util.rs
@file:OptIn(ExperimentalUnsignedTypes::class)

package io.github.kotlinmania.tempfile.util

import io.github.kotlinmania.fastrand.Rng
import io.github.kotlinmania.getrandom.u64
import io.github.kotlinmania.rustlang.alloc.io.error.new
import io.github.kotlinmania.rustlang.core.io.error.Error
import io.github.kotlinmania.rustlang.core.io.error.ErrorKind
import io.github.kotlinmania.rustlang.core.num.saturatingAdd
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.rustlang.std.env.currentDir
import io.github.kotlinmania.rustlang.std.ffi.OsStr
import io.github.kotlinmania.rustlang.std.ffi.OsString
import io.github.kotlinmania.rustlang.std.path.Path
import io.github.kotlinmania.rustlang.std.path.PathBuf
import io.github.kotlinmania.tempfile.NUM_RETRIES
import io.github.kotlinmania.tempfile.error.withErrPath

internal fun tmpname(rng: Rng, prefix: OsStr, suffix: OsStr, randLen: Int): OsString {
    val capacity = prefix.len().saturatingAdd(suffix.len()).saturatingAdd(randLen)
    val buf = OsString.withCapacity(capacity)
    buf.push(prefix)
    val charBuf = UByteArray(4) { 0u.toUByte() }
    for (c in List(randLen) { ({ rng.alphanumeric() })() }) {
        buf.push(c.encodeUtf8(charBuf))
    }
    buf.push(suffix)
    return buf
}

public fun <R> createHelper(base: Path, prefix: OsStr, suffix: OsStr, randomLen: Int, f: (PathBuf) -> Result<R, Error>): Result<R, Error> {
    val base1 = base
    // Make the path absolute. Otherwise, changing the current directory can invalidate a stored
    // path (causing issues when cleaning up temporary files).
    var base2 = base1
    // re-borrow to shrink scope
    val basePathStorage: Any?
    // slot to store the absolute path, if necessary.
    if (!base2.isAbsolute()) {
        val curDir = when (val tryResult = currentDir()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<R, Error>(tryResult.errValue()) }
        basePathStorage = curDir.join(base2)
        base2 = basePathStorage
    }
    val numRetries =
        if (randomLen != 0) {
            NUM_RETRIES
        } else {
            1
        }
    // We fork the fastrand rng.
    val rng = Rng.new()
    for (i in 0u until numRetries) {
        // If we fail to create the file the first three times, re-seed from system randomness in
        // case an attacker is predicting our randomness (fastrand is predictable). If re-seeding
        // doesn't help, either:
        //
        // 1. We have lots of temporary files, possibly created by an attacker but not necessarily.
        // Re-seeding the randomness won't help here.
        // 2. We're failing to create random files for some other reason. This shouldn't be the case
        // given that we're checking error kinds, but it could happen.
        if (i == 3u) {
            when (val matchVal = u64()) {
                is Result.Ok -> {
                    val seed = matchVal.okValue()
                    rng.seed(seed)
                }
                else -> {}
            }
        }
        // avoid unused variable warning for the above.
        val path = base2.join(tmpname(rng, prefix, suffix, randomLen))
        return run {
            val matchVal1 = f(path)
            when {
                matchVal1 is Result.Err && matchVal1.errValue().kind() == ErrorKind.AlreadyExists && numRetries > 1u -> { continue }
                // AddrInUse can happen if we're creating a UNIX domain socket and
                // the path already exists.
                matchVal1 is Result.Err && matchVal1.errValue().kind() == ErrorKind.AddrInUse && numRetries > 1u -> { continue }
                else -> {
                    val res = matchVal1
                    res
                }
            }
        }
    }
    return Result.Err<R, Error>(Error.new(ErrorKind.AlreadyExists, "too many temporary files exist")).withErrPath({ base2 })
}
