// port-lint: source spooled.rs
package io.github.kotlinmania.tempfile.spooled

import io.github.kotlinmania.rustlang.alloc.alloc.Global
import io.github.kotlinmania.rustlang.alloc.io.read.Read
import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.alloc.vec.new
import io.github.kotlinmania.rustlang.core.io.cursor.Cursor
import io.github.kotlinmania.rustlang.core.io.error.Error
import io.github.kotlinmania.rustlang.core.io.ioslice.IoSlice
import io.github.kotlinmania.rustlang.core.io.ioslice.IoSliceMut
import io.github.kotlinmania.rustlang.core.io.seek.Seek
import io.github.kotlinmania.rustlang.core.io.seek.SeekFrom
import io.github.kotlinmania.rustlang.core.io.write.Write
import io.github.kotlinmania.rustlang.core.num.saturatingAdd
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.slice.getMut
import io.github.kotlinmania.rustlang.std.fs.File
import io.github.kotlinmania.rustlang.std.path.Path
import io.github.kotlinmania.rustlang.std.path.PathBuf
import io.github.kotlinmania.tempfile.file.readExact
import io.github.kotlinmania.tempfile.file.readToEnd
import io.github.kotlinmania.tempfile.file.readToString
import io.github.kotlinmania.tempfile.file.readVectored
import io.github.kotlinmania.tempfile.file.seek
import io.github.kotlinmania.tempfile.file.tempfile
import io.github.kotlinmania.tempfile.file.tempfileIn
import io.github.kotlinmania.tempfile.file.writeAll
import io.github.kotlinmania.tempfile.file.writeVectored

/**
 * A wrapper for the two states of a [SpooledTempFile]. Either:
 *
 * 1. An in-memory [Cursor] representing the state of the file.
 * 2. A temporary [File].
 */
public sealed class SpooledData {
    public class InMemory internal constructor(valueCtorArg: Cursor<Vec<UByte, Global>>) : SpooledData() {
        public var value: Cursor<Vec<UByte, Global>> = valueCtorArg
            internal set

        public operator fun component1(): Cursor<Vec<UByte, Global>> = this.value

        public fun copy(value: Cursor<Vec<UByte, Global>> = this.value): InMemory = InMemory(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is InMemory) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun invoke(
                value: Cursor<Vec<UByte, Global>>,
            ): InMemory = InMemory(
                valueCtorArg = value,
            )
        }
    }
    public data class OnDisk(public var value: File) : SpooledData()
}

/**
 * An object that behaves like a regular temporary file, but keeps data in
 * memory until it reaches a configured size, at which point the data is
 * written to a temporary file on disk, and further operations use the file
 * on disk.
 */
public open class SpooledTempFile(
    public var maxSize: Int,
    public var dir: PathBuf?,
    public var inner: SpooledData,
) : Read<SpooledTempFile>, Write<SpooledTempFile>, Seek {
    override fun toString(): String = "SpooledTempFile(maxSize=$maxSize, dir=$dir, inner=$inner)"

    public override fun byRef(): SpooledTempFile = this

    /**
     * Returns true if the file has been rolled over to disk.
     */
    public open fun isRolled(): Boolean =
        when (this.inner) {
            is SpooledData.InMemory -> false
            is SpooledData.OnDisk -> true
        }

    /**
     * Rolls over to a file on disk, regardless of current size. Does nothing
     * if already rolled over.
     */
    public open fun roll(): Result<Unit, Error> {
        when (val matchVal = this.inner) {
            is SpooledData.InMemory -> {
                val (cursor) = matchVal
                this.inner = SpooledData.OnDisk(when (val tryResult = cursorToTempfile(cursor, this.dir)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) })
            }
            else -> {}
        }
        return Result.Ok<Unit, Error>(Unit)
    }

    /**
     * Truncate the file to the specified size.
     */
    public open fun setLen(size: ULong): Result<Unit, Error> {
        if (size > this.maxSize.toULong()) {
            when (val tryResult = this.roll()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
            // does nothing if already rolled over
        }
        return when (val matchVal = this.inner) {
            is SpooledData.InMemory -> {
                val (cursor) = matchVal
                cursor.getMut().resize(size.toInt(), 0)
                Result.Ok<Unit, Error>(Unit)
            }
            is SpooledData.OnDisk -> {
                val (file) = matchVal
                file.setLen(size)
            }
        }
    }

    /**
     * Consumes and returns the inner `SpooledData` type.
     */
    public open fun intoInner(): SpooledData = this.inner

    /**
     * Convert into a regular unnamed temporary file, writing it to disk if necessary.
     */
    public open fun intoFile(): Result<File, Error> =
        when (val matchVal = this.inner) {
            is SpooledData.InMemory -> {
                val (cursor) = matchVal
                cursorToTempfile(cursor, this.dir)
            }
            is SpooledData.OnDisk -> {
                val (file) = matchVal
                Result.Ok<File, Error>(file)
            }
        }

    public override fun read(buf: MutableList<UByte>): Result<Int, Error> =
        when (val matchVal = this.inner) {
            is SpooledData.InMemory -> {
                val (cursor) = matchVal
                cursor.read(buf)
            }
            is SpooledData.OnDisk -> {
                val (file) = matchVal
                file.read(buf)
            }
        }

    public override fun readVectored(bufs: MutableList<IoSliceMut>): Result<Int, Error> =
        when (val matchVal = this.inner) {
            is SpooledData.InMemory -> {
                val (cursor) = matchVal
                cursor.readVectored(bufs)
            }
            is SpooledData.OnDisk -> {
                val (file) = matchVal
                file.readVectored(bufs)
            }
        }

    public override fun readToEnd(buf: Vec<UByte, Global>): Result<Int, Error> =
        when (val matchVal = this.inner) {
            is SpooledData.InMemory -> {
                val (cursor) = matchVal
                cursor.readToEnd(buf)
            }
            is SpooledData.OnDisk -> {
                val (file) = matchVal
                file.readToEnd(buf)
            }
        }

    public override fun readToString(buf: RustAllocString): Result<Int, Error> =
        when (val matchVal = this.inner) {
            is SpooledData.InMemory -> {
                val (cursor) = matchVal
                cursor.readToString(buf)
            }
            is SpooledData.OnDisk -> {
                val (file) = matchVal
                file.readToString(buf)
            }
        }

    public override fun readExact(buf: MutableList<UByte>): Result<Unit, Error> =
        when (val matchVal = this.inner) {
            is SpooledData.InMemory -> {
                val (cursor) = matchVal
                cursor.readExact(buf)
            }
            is SpooledData.OnDisk -> {
                val (file) = matchVal
                file.readExact(buf)
            }
        }

    public override fun write(buf: List<UByte>): Result<Int, Error> {
        // roll over to file if necessary
        if (run {
            val matchVal = this.inner
            when {
                matchVal is SpooledData.InMemory && matchVal.value.position().saturatingAdd(buf.size.toULong()) > this.maxSize.toULong() -> true
                else -> false
            }
        }) {
            when (val tryResult = this.roll()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Int, Error>(tryResult.errValue()) }
        }
        // write the bytes
        return when (val matchVal1 = this.inner) {
            is SpooledData.InMemory -> {
                val (cursor) = matchVal1
                cursor.write(buf)
            }
            is SpooledData.OnDisk -> {
                val (file) = matchVal1
                file.write(buf)
            }
        }
    }

    public override fun writeVectored(bufs: List<IoSlice>): Result<Int, Error> {
        if (run {
            val matchVal = this.inner
            when {
                matchVal is SpooledData.InMemory && bufs.fold(matchVal.value.position(), { a, b -> a.saturatingAdd(b.deref().size.toULong()) }) > this.maxSize.toULong() -> true
                else -> false
            }
        }) {
            when (val tryResult = this.roll()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Int, Error>(tryResult.errValue()) }
        }
        return when (val matchVal1 = this.inner) {
            is SpooledData.InMemory -> {
                val (cursor) = matchVal1
                cursor.writeVectored(bufs)
            }
            is SpooledData.OnDisk -> {
                val (file) = matchVal1
                file.writeVectored(bufs)
            }
        }
    }

    public override fun flush(): Result<Unit, Error> =
        when (val matchVal = this.inner) {
            is SpooledData.InMemory -> {
                val (cursor) = matchVal
                cursor.flush()
            }
            is SpooledData.OnDisk -> {
                val (file) = matchVal
                file.flush()
            }
        }

    public override fun seek(pos: SeekFrom): Result<ULong, Error> =
        when (val matchVal = this.inner) {
            is SpooledData.InMemory -> {
                val (cursor) = matchVal
                cursor.seek(pos)
            }
            is SpooledData.OnDisk -> {
                val (file) = matchVal
                file.seek(pos)
            }
        }

    public companion object {
        /**
         * Construct a new [SpooledTempFile].
         */
        public fun new(maxSize: Int): SpooledTempFile = SpooledTempFile(maxSize = maxSize, dir = null, inner = SpooledData.InMemory(Cursor.new(Vec.new())))

        /**
         * Construct a new [SpooledTempFile], backed by a file in the specified directory.
         */
        public fun newIn(maxSize: Int, dir: Path): SpooledTempFile = SpooledTempFile(maxSize = maxSize, dir = dir.toOwned(), inner = SpooledData.InMemory(Cursor.new(Vec.new())))
    }
}

/**
 * Create a new [SpooledTempFile]. Also see [spooledTempfileIn].
 *
 * # Security
 *
 * This variant is secure/reliable in the presence of a pathological temporary
 * file cleaner.
 *
 * # Backing Storage
 *
 * By default, the underlying temporary file will be created in your operating system's temporary
 * file directory which is _often_ an in-memory filesystem. You may want to consider using
 * [spooledTempfileIn] instead, passing a storage-backed filesystem (e.g., `/ var / tmp` on
 * Linux).
 *
 * # Resource Leaking
 *
 * The temporary file will be automatically removed by the OS when the last
 * handle to it is closed. This doesn't rely on Rust destructors being run, so
 * will (almost) never fail to clean up the temporary file.
 *
 * # Examples
 *
 * ```kotlin
 * import io.github.kotlinmania.rustlang.core.io.write.Write
 * import io.github.kotlinmania.rustlang.core.result.Result
 * import tempfile.spooledTempfile
 *
 * var file = spooledTempfile(15)
 * file.appendLine("short line")
 * check(!file.isRolled())
 * // as a result of this write call, the size of the data will exceed
 * // `maxSize` (15), so it will be written to a temporary file on disk,
 * // and the in-memory buffer will be dropped
 * file.appendLine("marvin gardens")
 * check(file.isRolled())
 * return Result.Ok(Unit)
 * ```
 */
public fun spooledTempfile(maxSize: Int): SpooledTempFile = SpooledTempFile.new(maxSize)

/**
 * Construct a new [SpooledTempFile], backed by a file in the specified directory. Use this when,
 * e.g., you need the temporary file to be backed by a specific filesystem (e.g., when your default
 * temporary directory is in-memory). Also see [spooledTempfile].
 *
 * **NOTE:** The specified path isn't checked until the temporary file is "rolled over" into a real
 * temporary file. If the specified directory isn't writable, writes to the temporary file will
 * fail once the `maxSize` is reached.
 */
public fun spooledTempfileIn(maxSize: Int, dir: Path): SpooledTempFile = SpooledTempFile.newIn(maxSize, dir)

/**
 * Write a cursor into a temporary file, returning the temporary file.
 */
internal fun cursorToTempfile(cursor: Cursor<Vec<UByte, Global>>, p: PathBuf?): Result<File, Error> {
    var file =
        when (p) {
            null -> when (val tryResult = tempfile()) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<File, Error>(tryResult.errValue()) }
            else -> {
                val p1 = p
                when (val tryResult = tempfileIn(p1)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<File, Error>(tryResult.errValue()) }
            }
        }
    when (val tryResult = file.writeAll(cursor.getRef())) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<File, Error>(tryResult.errValue()) }
    when (val tryResult = file.seek(SeekFrom.Start(cursor.position()))) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<File, Error>(tryResult.errValue()) }
    return Result.Ok<File, Error>(file)
}
