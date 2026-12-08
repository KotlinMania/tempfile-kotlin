// port-lint: source spooled.rs
package io.github.kotlinmania.tempfile.spooled

import io.github.kotlinmania.rustlang.core.num.saturatingAdd
import io.github.kotlinmania.tempfile.error.IoErrorKind
import io.github.kotlinmania.tempfile.error.IoException
import io.github.kotlinmania.tempfile.file.SeekFrom
import io.github.kotlinmania.tempfile.file.TempFile
import io.github.kotlinmania.tempfile.file.tempfile
import io.github.kotlinmania.tempfile.file.tempfileIn

/**
 * In-memory seekable byte cursor matching `std::io::Cursor<Vec<u8>>` for [SpooledData.InMemory].
 */
public class SpooledCursor(
    private var data: ByteArray = ByteArray(0),
    private var length: Int = 0,
    private var cursorPos: Long = 0L,
) {
    public fun position(): Long = cursorPos

    public fun setPosition(pos: Long) {
        cursorPos = pos
    }

    public fun getRef(): ByteArray = data.copyOf(length)

    public fun resize(newLen: Int, fillByte: Byte = 0) {
        if (newLen > data.size) {
            val startFill = length
            data = data.copyOf(newLen)
            if (fillByte.toInt() != 0 && newLen > startFill) {
                data.fill(fillByte, startFill, newLen)
            }
        } else if (newLen > length) {
            data.fill(fillByte, length, newLen)
        } else if (newLen < length) {
            data = data.copyOf(newLen)
        }
        length = newLen
    }

    public fun read(buf: ByteArray): Result<Int> {
        if (buf.isEmpty() || cursorPos >= length.toLong()) {
            return Result.success(0)
        }
        val available = (length.toLong() - cursorPos).toInt()
        val toRead = minOf(buf.size, available)
        val start = cursorPos.toInt()
        data.copyInto(buf, destinationOffset = 0, startIndex = start, endIndex = start + toRead)
        cursorPos += toRead.toLong()
        return Result.success(toRead)
    }

    public fun readVectored(bufs: List<ByteArray>): Result<Int> {
        var total = 0
        for (buf in bufs) {
            val n = read(buf).getOrElse { err -> return Result.failure(err) }
            total += n
            if (n < buf.size) break
        }
        return Result.success(total)
    }

    public fun readToEnd(buf: MutableList<Byte>): Result<Int> {
        if (cursorPos >= length.toLong()) {
            return Result.success(0)
        }
        val start = cursorPos.toInt()
        for (idx in start until length) {
            buf.add(data[idx])
        }
        val count = length - start
        cursorPos = length.toLong()
        return Result.success(count)
    }

    public fun readAllBytes(): Result<ByteArray> {
        if (cursorPos >= length.toLong()) {
            return Result.success(ByteArray(0))
        }
        val start = cursorPos.toInt()
        val out = data.copyOfRange(start, length)
        cursorPos = length.toLong()
        return Result.success(out)
    }

    public fun readToString(buf: StringBuilder): Result<Int> {
        val slice = readAllBytes().getOrElse { err -> return Result.failure(err) }
        if (slice.isEmpty()) return Result.success(0)
        buf.append(slice.decodeToString())
        return Result.success(slice.size)
    }

    public fun readExact(buf: ByteArray): Result<Unit> {
        if (cursorPos > length.toLong() - buf.size.toLong()) {
            return Result.failure(IoException(IoErrorKind.UnexpectedEof, "failed to fill whole buffer"))
        }
        val n = read(buf).getOrElse { err -> return Result.failure(err) }
        return if (n == buf.size) {
            Result.success(Unit)
        } else {
            Result.failure(IoException(IoErrorKind.UnexpectedEof, "failed to fill whole buffer"))
        }
    }

    public fun write(buf: ByteArray): Result<Int> {
        if (cursorPos < 0L || cursorPos > Int.MAX_VALUE.toLong() - buf.size.toLong()) {
            return Result.failure(IoException(IoErrorKind.InvalidInput, "cursor write overflow"))
        }
        val start = cursorPos.toInt()
        val end = start + buf.size
        if (end > data.size) {
            data = data.copyOf(maxOf(end, data.size * 2))
        } else if (start > length) {
            data.fill(0, length, start)
        }
        buf.copyInto(data, destinationOffset = start)
        if (end > length) {
            length = end
        }
        cursorPos = end.toLong()
        return Result.success(buf.size)
    }

    public fun writeVectored(bufs: List<ByteArray>): Result<Int> {
        var total = 0
        for (buf in bufs) {
            val n = write(buf).getOrElse { err -> return Result.failure(err) }
            total += n
        }
        return Result.success(total)
    }

    public fun flush(): Result<Unit> = Result.success(Unit)

    public fun seek(pos: SeekFrom): Result<Long> {
        val target =
            when (pos) {
                is SeekFrom.Start -> pos.position
                is SeekFrom.End -> {
                    val base = length.toLong()
                    val sum = base + pos.offset
                    if ((pos.offset > 0 && sum < base) || (pos.offset < 0 && sum > base)) {
                        return Result.failure(IoException(IoErrorKind.InvalidInput, "seek overflow"))
                    }
                    sum
                }
                is SeekFrom.Current -> {
                    val base = cursorPos
                    val sum = base + pos.offset
                    if ((pos.offset > 0 && sum < base) || (pos.offset < 0 && sum > base)) {
                        return Result.failure(IoException(IoErrorKind.InvalidInput, "seek overflow"))
                    }
                    sum
                }
            }
        if (target < 0L) {
            return Result.failure(
                IoException(IoErrorKind.InvalidInput, "invalid seek to a negative or overflowing position"),
            )
        }
        cursorPos = target
        return Result.success(cursorPos)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SpooledCursor) return false
        return cursorPos == other.cursorPos && getRef().contentEquals(other.getRef())
    }

    override fun hashCode(): Int = 31 * getRef().contentHashCode() + cursorPos.hashCode()
}

/**
 * Wrapper for the two backing states of a [SpooledTempFile]: in-memory [SpooledCursor] or on-disk [TempFile].
 */
public sealed class SpooledData {
    public data class InMemory(
        public val cursor: SpooledCursor,
    ) : SpooledData()

    public data class OnDisk(
        public val file: TempFile,
    ) : SpooledData()
}

/**
 * Create a new [SpooledTempFile] with maximum in-memory size [maxSize].
 */
public fun spooledTempfile(maxSize: Int): SpooledTempFile = SpooledTempFile.new(maxSize)

/**
 * Construct a new [SpooledTempFile] backed by a temporary file in [dir] upon rollover.
 */
public fun spooledTempfileIn(maxSize: Int, dir: String): SpooledTempFile = SpooledTempFile.newIn(maxSize, dir)

internal fun cursorToTempfile(cursor: SpooledCursor, dir: String?): Result<TempFile> {
    val created =
        if (dir != null) {
            tempfileIn(dir)
        } else {
            tempfile()
        }
    val file = created.getOrElse { err -> return Result.failure(err) }
    val writeRes = file.writeAll(cursor.getRef())
    if (writeRes.isFailure) {
        return Result.failure(writeRes.exceptionOrNull()!!)
    }
    val seekRes = file.seek(SeekFrom.Start(cursor.position()))
    if (seekRes.isFailure) {
        return Result.failure(seekRes.exceptionOrNull()!!)
    }
    return Result.success(file)
}

/**
 * Temporary file that buffers writes in memory up to [maxSize] bytes before rolling over to disk.
 */
public open class SpooledTempFile(
    public var maxSize: Int,
    public var dir: String? = null,
    private var innerState: SpooledData = SpooledData.InMemory(SpooledCursor()),
) {
    public open fun isRolled(): Boolean =
        when (innerState) {
            is SpooledData.InMemory -> false
            is SpooledData.OnDisk -> true
        }

    public open fun roll(): Result<Unit> {
        val current = innerState
        if (current is SpooledData.InMemory) {
            val diskFile =
                cursorToTempfile(current.cursor, dir).getOrElse { err ->
                    return Result.failure(err)
                }
            innerState = SpooledData.OnDisk(diskFile)
        }
        return Result.success(Unit)
    }

    public open fun setLen(size: Long): Result<Unit> {
        if (size < 0L) {
            return Result.failure(IoException(IoErrorKind.InvalidInput, "negative length: $size"))
        }
        if (size > maxSize.toLong()) {
            val rollRes = roll()
            if (rollRes.isFailure) return rollRes
        }
        return when (val current = innerState) {
            is SpooledData.InMemory -> {
                current.cursor.resize(size.toInt(), 0)
                Result.success(Unit)
            }
            is SpooledData.OnDisk -> current.file.setLen(size)
        }
    }

    public open fun intoInner(): SpooledData = innerState

    public open fun intoFile(): Result<TempFile> =
        when (val current = innerState) {
            is SpooledData.InMemory -> cursorToTempfile(current.cursor, dir)
            is SpooledData.OnDisk -> Result.success(current.file)
        }

    public open fun read(buf: ByteArray): Result<Int> =
        when (val current = innerState) {
            is SpooledData.InMemory -> current.cursor.read(buf)
            is SpooledData.OnDisk -> current.file.read(buf)
        }

    public open fun readVectored(bufs: List<ByteArray>): Result<Int> =
        when (val current = innerState) {
            is SpooledData.InMemory -> current.cursor.readVectored(bufs)
            is SpooledData.OnDisk -> current.file.readVectored(bufs)
        }

    public open fun readToEnd(buf: MutableList<Byte>): Result<Int> =
        when (val current = innerState) {
            is SpooledData.InMemory -> current.cursor.readToEnd(buf)
            is SpooledData.OnDisk -> current.file.readToEnd(buf)
        }

    public open fun readAllBytes(): Result<ByteArray> =
        when (val current = innerState) {
            is SpooledData.InMemory -> current.cursor.readAllBytes()
            is SpooledData.OnDisk -> current.file.readAllBytes()
        }

    public open fun readToString(buf: StringBuilder): Result<Int> =
        when (val current = innerState) {
            is SpooledData.InMemory -> current.cursor.readToString(buf)
            is SpooledData.OnDisk -> current.file.readToString(buf)
        }

    public open fun readExact(buf: ByteArray): Result<Unit> =
        when (val current = innerState) {
            is SpooledData.InMemory -> current.cursor.readExact(buf)
            is SpooledData.OnDisk -> current.file.readExact(buf)
        }

    public open fun write(buf: ByteArray): Result<Int> {
        val current = innerState
        if (current is SpooledData.InMemory) {
            val curPos = current.cursor.position()
            if (curPos < 0L || curPos > Int.MAX_VALUE.toLong() - buf.size.toLong()) {
                return Result.failure(IoException(IoErrorKind.InvalidInput, "spooled write position overflow"))
            }
            val projected = curPos.toULong().saturatingAdd(buf.size.toULong())
            if (projected > maxSize.toULong()) {
                val rollRes = roll()
                if (rollRes.isFailure) return Result.failure(rollRes.exceptionOrNull()!!)
            }
        }
        return when (val updated = innerState) {
            is SpooledData.InMemory -> updated.cursor.write(buf)
            is SpooledData.OnDisk -> updated.file.write(buf)
        }
    }

    public open fun writeAll(buf: ByteArray): Result<Unit> = write(buf).map { }

    public open fun writeVectored(bufs: List<ByteArray>): Result<Int> {
        val current = innerState
        if (current is SpooledData.InMemory) {
            var projected = current.cursor.position().toULong()
            for (b in bufs) {
                projected = projected.saturatingAdd(b.size.toULong())
            }
            if (projected > maxSize.toULong()) {
                val rollRes = roll()
                if (rollRes.isFailure) return Result.failure(rollRes.exceptionOrNull()!!)
            }
        }
        return when (val updated = innerState) {
            is SpooledData.InMemory -> updated.cursor.writeVectored(bufs)
            is SpooledData.OnDisk -> updated.file.writeVectored(bufs)
        }
    }

    public open fun flush(): Result<Unit> =
        when (val current = innerState) {
            is SpooledData.InMemory -> current.cursor.flush()
            is SpooledData.OnDisk -> current.file.flush()
        }

    public open fun seek(pos: SeekFrom): Result<Long> =
        when (val current = innerState) {
            is SpooledData.InMemory -> current.cursor.seek(pos)
            is SpooledData.OnDisk -> current.file.seek(pos)
        }

    public open fun streamPosition(): Result<Long> = seek(SeekFrom.Current(0L))

    public companion object {
        public fun new(maxSize: Int): SpooledTempFile =
            SpooledTempFile(
                maxSize = maxSize,
                dir = null,
                innerState = SpooledData.InMemory(SpooledCursor()),
            )

        public fun newIn(maxSize: Int, dir: String): SpooledTempFile =
            SpooledTempFile(
                maxSize = maxSize,
                dir = dir,
                innerState = SpooledData.InMemory(SpooledCursor()),
            )
    }
}
