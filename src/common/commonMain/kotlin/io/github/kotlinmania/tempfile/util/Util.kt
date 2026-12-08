// port-lint: source util.rs
package io.github.kotlinmania.tempfile.util

import io.github.kotlinmania.getrandom.getrandom
import io.github.kotlinmania.io.files.Path
import io.github.kotlinmania.io.files.SystemFileSystem
import io.github.kotlinmania.rustlang.core.U128
import io.github.kotlinmania.rustlang.core.num.saturatingAdd
import io.github.kotlinmania.rustlang.core.sync.atomic.AtomicU64
import io.github.kotlinmania.rustlang.core.sync.atomic.Ordering
import io.github.kotlinmania.rustlang.core.sync.atomic.store
import io.github.kotlinmania.tempfile.NUM_RETRIES
import io.github.kotlinmania.tempfile.error.IoErrorKind
import io.github.kotlinmania.tempfile.error.IoException
import io.github.kotlinmania.tempfile.error.withErrPath

private const val WYRAND_ADD: ULong = 0xA0761D6478BD642FuL
private const val WYRAND_XOR: ULong = 0xE7037ED1A0B428DBuL

private val ALPHANUMERIC_CHARS: CharArray =
    (
        "ABCDEFGHIJKLMNOPQRSTUVWXYZ" +
            "abcdefghijklmnopqrstuvwxyz" +
            "0123456789"
    ).toCharArray()

private val globalRngSeed: AtomicU64 = AtomicU64.new(initialSystemSeed())

private fun initialSystemSeed(): ULong = readSystemEntropyU64() ?: 0x4D595DF4D0F33173uL

internal fun readSystemEntropyU64(): ULong? {
    val bytes = ByteArray(8)
    val res = getrandom(bytes)
    if (!res.isOk) return null
    var value = 0uL
    for (i in 0 until 8) {
        value = (value shl 8) or (bytes[i].toULong() and 0xFFuL)
    }
    return value
}

private fun wyMix(x: ULong, y: ULong): ULong {
    val product = U128(high = 0uL, low = x) * U128(high = 0uL, low = y)
    return product.high xor product.low
}

/**
 * Deterministic WyRand generator matching `fastrand::Rng`.
 */
public class FastrandRng(
    private var state: ULong,
) {
    public fun seed(newSeed: ULong) {
        state = newSeed
    }

    public fun nextU64(): ULong {
        val s = state + WYRAND_ADD
        state = s
        return wyMix(s, s xor WYRAND_XOR)
    }

    public fun alphanumeric(): Char {
        val idx = (nextU64() % ALPHANUMERIC_CHARS.size.toULong()).toInt()
        return ALPHANUMERIC_CHARS[idx]
    }

    public companion object {
        public fun new(): FastrandRng {
            val prev = globalRngSeed.fetchAdd(WYRAND_ADD, Ordering.Relaxed)
            val forked = wyMix(prev, prev xor WYRAND_XOR)
            return FastrandRng(forked)
        }

        public fun seedGlobal(seed: ULong) {
            globalRngSeed.store(seed, Ordering.Relaxed)
        }
    }
}

public fun tmpname(
    rng: FastrandRng,
    prefix: String,
    suffix: String,
    randLen: Int,
): String {
    val capacity = prefix.length.saturatingAdd(suffix.length).saturatingAdd(randLen)
    val buf = StringBuilder(capacity)
    buf.append(prefix)
    for (unused in 0 until randLen) {
        buf.append(rng.alphanumeric())
    }
    buf.append(suffix)
    return buf.toString()
}

public fun <R> createHelper(
    base: String,
    prefix: String,
    suffix: String,
    randomLen: Int,
    f: (String) -> Result<R>,
): Result<R> {
    var resolvedBase = base
    if (!isAbsolutePath(resolvedBase)) {
        val curDirRes = currentDirResult()
        val curDir =
            curDirRes.getOrElse { err ->
                return Result.failure(err)
            }
        resolvedBase = joinPath(curDir, resolvedBase)
    }

    val numRetries = if (randomLen != 0) NUM_RETRIES else 1
    val rng = FastrandRng.new()

    for (i in 0 until numRetries) {
        if (i == 3) {
            val seed = readSystemEntropyU64()
            if (seed != null) {
                rng.seed(seed)
            }
        }
        val candidatePath = joinPath(resolvedBase, tmpname(rng, prefix, suffix, randomLen))
        val attempt = f(candidatePath)
        val failure = attempt.exceptionOrNull()
        if (failure is IoException && numRetries > 1) {
            if (failure.kind == IoErrorKind.AlreadyExists || failure.kind == IoErrorKind.AddrInUse) {
                continue
            }
        }
        return attempt
    }

    return Result
        .failure<R>(IoException(IoErrorKind.AlreadyExists, "too many temporary files exist"))
        .withErrPath { resolvedBase }
}

internal fun currentDirResult(): Result<String> =
    runCatching {
        SystemFileSystem.resolve(Path(".")).toString()
    }.fold(
        onSuccess = { Result.success(it) },
        onFailure = { err -> Result.failure(IoException(IoErrorKind.NotFound, err)) },
    )

internal fun isAbsolutePath(path: String): Boolean {
    if (path.isEmpty()) return false
    if (path[0] == '/' || path[0] == '\\') return true
    if (path.length >= 3 && path[1] == ':' && (path[2] == '/' || path[2] == '\\')) {
        val drive = path[0]
        return (drive in 'A'..'Z') || (drive in 'a'..'z')
    }
    return false
}

internal fun joinPath(base: String, leaf: String): String {
    if (leaf.isEmpty()) return base
    if (isAbsolutePath(leaf)) return leaf
    if (base.isEmpty() || base == ".") return leaf
    if (leaf == "." || leaf == "./") return base
    val cleanLeaf = if (leaf.startsWith("./")) leaf.substring(2) else leaf
    if (cleanLeaf.isEmpty()) return base
    val last = base.last()
    return if (last == '/' || last == '\\') base + cleanLeaf else "$base/$cleanLeaf"
}
