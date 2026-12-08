package io.github.kotlinmania.tempfile.file

import io.github.kotlinmania.io.IOException
import io.github.kotlinmania.io.buffered
import io.github.kotlinmania.io.files.FileNotFoundException
import io.github.kotlinmania.io.files.Path
import io.github.kotlinmania.io.files.SystemFileSystem
import io.github.kotlinmania.io.readByteArray
import io.github.kotlinmania.tempfile.error.IoErrorKind
import io.github.kotlinmania.tempfile.error.IoException

/**
 * Enumeration of possible methods to seek within an I/O stream.
 */
public sealed class SeekFrom {
    public data class Start(
        public val position: Long,
    ) : SeekFrom()

    public data class End(
        public val offset: Long,
    ) : SeekFrom()

    public data class Current(
        public val offset: Long,
    ) : SeekFrom()
}

/**
 * File permission configuration matching `std::fs::Permissions`.
 */
public data class Permissions(
    public val modeBits: Int = 384,
    public val isReadonly: Boolean = false,
) {
    public fun mode(): Int = modeBits

    public fun readonly(): Boolean = isReadonly

    public companion object {
        public fun fromMode(mode: Int): Permissions =
            Permissions(
                modeBits = mode,
                isReadonly = (mode and 146) == 0,
            )

        public fun readonly(flag: Boolean): Permissions =
            Permissions(
                modeBits = if (flag) 292 else 438,
                isReadonly = flag,
            )
    }
}

/**
 * Options and flags configuring how a [TempFile] is opened, matching `std::fs::OpenOptions`.
 */
public class OpenOptions(
    internal var readFlag: Boolean = false,
    internal var writeFlag: Boolean = false,
    internal var appendFlag: Boolean = false,
    internal var truncateFlag: Boolean = false,
    internal var createFlag: Boolean = false,
    internal var createNewFlag: Boolean = false,
    internal var shareModeValue: Int = 7,
    internal var customFlagsValue: Int = 0,
    internal var modeValue: Int = 384,
) {
    public fun read(read: Boolean): OpenOptions {
        this.readFlag = read
        return this
    }

    public fun write(write: Boolean): OpenOptions {
        this.writeFlag = write
        return this
    }

    public fun append(append: Boolean): OpenOptions {
        this.appendFlag = append
        if (append) {
            this.writeFlag = true
        }
        return this
    }

    public fun truncate(truncate: Boolean): OpenOptions {
        this.truncateFlag = truncate
        return this
    }

    public fun create(create: Boolean): OpenOptions {
        this.createFlag = create
        return this
    }

    public fun createNew(createNew: Boolean): OpenOptions {
        this.createNewFlag = createNew
        return this
    }

    public fun shareMode(shareMode: Int): OpenOptions {
        this.shareModeValue = shareMode
        return this
    }

    public fun customFlags(flags: Int): OpenOptions {
        this.customFlagsValue = flags
        return this
    }

    public fun mode(mode: Int): OpenOptions {
        this.modeValue = mode
        return this
    }

    public fun open(path: String): Result<TempFile> {
        val fsPath = Path(path)
        val parent = fsPath.parent
        if (parent != null && !fsExists(parent)) {
            return Result.failure(IoException(IoErrorKind.NotFound, "parent directory does not exist: $parent"))
        }
        val existsNow = fsExists(fsPath)
        if (createNewFlag && existsNow) {
            return Result.failure(IoException(IoErrorKind.AlreadyExists, "file already exists: $path"))
        }
        if (!existsNow && !createFlag && !createNewFlag) {
            return Result.failure(IoException(IoErrorKind.NotFound, "file does not exist: $path"))
        }
        val meta = runCatching { SystemFileSystem.metadataOrNull(fsPath) }.getOrNull()
        if (meta != null && meta.isDirectory) {
            return Result.failure(IoException(IoErrorKind.IsADirectory, "path is a directory: $path"))
        }
        val initialBytes =
            if (existsNow && !truncateFlag && !createNewFlag) {
                val readRes = fsReadAllBytes(fsPath)
                readRes.getOrElse { err -> return Result.failure(err) }
            } else {
                val writeRes = fsWriteAllBytes(fsPath, ByteArray(0))
                if (writeRes.isFailure) {
                    return Result.failure(writeRes.exceptionOrNull()!!)
                }
                ByteArray(0)
            }
        val shared =
            TempFileSharedState(
                bytes = initialBytes,
                length = initialBytes.size,
                linkedPath = path,
            )
        return Result.success(TempFile(shared = shared, position = 0L, append = appendFlag))
    }

    public companion object {
        public fun new(): OpenOptions = OpenOptions()
    }
}

internal class TempFileSharedState(
    var bytes: ByteArray,
    var length: Int,
    var linkedPath: String?,
) {
    fun flushToDisk(): Result<Unit> {
        val currentPath = linkedPath ?: return Result.success(Unit)
        return fsWriteAllBytes(Path(currentPath), bytes.copyOf(length))
    }

    fun syncFromDiskIfPresent() {
        val currentPath = linkedPath ?: return
        val fsPath = Path(currentPath)
        if (!fsExists(fsPath)) return
        val diskBytes = fsReadAllBytes(fsPath).getOrNull() ?: return
        if (diskBytes.size != length || !bytes.copyOf(length).contentEquals(diskBytes)) {
            bytes = diskBytes
            length = diskBytes.size
        }
    }
}

/**
 * Multiplatform seekable read/write temporary file handle backed by `km-io` [SystemFileSystem].
 */
public class TempFile internal constructor(
    internal val shared: TempFileSharedState,
    private var position: Long = 0L,
    private val append: Boolean = false,
) {
    public fun position(): Long = position

    public fun streamPosition(): Result<Long> = Result.success(position)

    public fun setLen(size: Long): Result<Unit> {
        if (size < 0L || size > Int.MAX_VALUE.toLong()) {
            return Result.failure(IoException(IoErrorKind.InvalidInput, "invalid file length: $size"))
        }
        shared.syncFromDiskIfPresent()
        val targetLen = size.toInt()
        if (targetLen > shared.bytes.size) {
            shared.bytes = shared.bytes.copyOf(targetLen)
        } else if (targetLen > shared.length) {
            shared.bytes.fill(0, shared.length, targetLen)
        } else if (targetLen < shared.length) {
            shared.bytes = shared.bytes.copyOf(targetLen)
        }
        shared.length = targetLen
        return shared.flushToDisk()
    }

    public fun read(buf: ByteArray): Result<Int> {
        shared.syncFromDiskIfPresent()
        if (buf.isEmpty() || position >= shared.length.toLong()) {
            return Result.success(0)
        }
        val available = (shared.length.toLong() - position).toInt()
        val toRead = minOf(buf.size, available)
        val start = position.toInt()
        shared.bytes.copyInto(buf, destinationOffset = 0, startIndex = start, endIndex = start + toRead)
        position += toRead.toLong()
        return Result.success(toRead)
    }

    public fun readVectored(bufs: List<ByteArray>): Result<Int> {
        var total = 0
        for (buf in bufs) {
            val count = read(buf).getOrElse { err -> return Result.failure(err) }
            total += count
            if (count < buf.size) break
        }
        return Result.success(total)
    }

    public fun readToEnd(buf: MutableList<Byte>): Result<Int> {
        shared.syncFromDiskIfPresent()
        if (position >= shared.length.toLong()) {
            return Result.success(0)
        }
        val start = position.toInt()
        val end = shared.length
        for (idx in start until end) {
            buf.add(shared.bytes[idx])
        }
        val count = end - start
        position = end.toLong()
        return Result.success(count)
    }

    public fun readAllBytes(): Result<ByteArray> {
        shared.syncFromDiskIfPresent()
        if (position >= shared.length.toLong()) {
            return Result.success(ByteArray(0))
        }
        val start = position.toInt()
        val out = shared.bytes.copyOfRange(start, shared.length)
        position = shared.length.toLong()
        return Result.success(out)
    }

    public fun readToString(buf: StringBuilder): Result<Int> {
        val slice = readAllBytes().getOrElse { err -> return Result.failure(err) }
        if (slice.isEmpty()) {
            return Result.success(0)
        }
        buf.append(slice.decodeToString())
        return Result.success(slice.size)
    }

    public fun readExact(buf: ByteArray): Result<Unit> {
        shared.syncFromDiskIfPresent()
        if (position > shared.length.toLong() - buf.size.toLong()) {
            return Result.failure(IoException(IoErrorKind.UnexpectedEof, "failed to fill whole buffer"))
        }
        val readCount = read(buf).getOrElse { err -> return Result.failure(err) }
        return if (readCount == buf.size) {
            Result.success(Unit)
        } else {
            Result.failure(IoException(IoErrorKind.UnexpectedEof, "failed to fill whole buffer"))
        }
    }

    public fun write(buf: ByteArray): Result<Int> {
        shared.syncFromDiskIfPresent()
        val writeOffset = if (append) shared.length.toLong() else position
        if (writeOffset < 0L || writeOffset > Int.MAX_VALUE.toLong() - buf.size.toLong()) {
            return Result.failure(IoException(IoErrorKind.InvalidInput, "write position overflow"))
        }
        val start = writeOffset.toInt()
        val end = start + buf.size
        if (end > shared.bytes.size) {
            val grown = maxOf(end, shared.bytes.size * 2)
            shared.bytes = shared.bytes.copyOf(grown)
        } else if (start > shared.length) {
            shared.bytes.fill(0, shared.length, start)
        }
        buf.copyInto(shared.bytes, destinationOffset = start)
        if (end > shared.length) {
            shared.length = end
        }
        position = end.toLong()
        val flushRes = shared.flushToDisk()
        if (flushRes.isFailure) {
            return Result.failure(flushRes.exceptionOrNull()!!)
        }
        return Result.success(buf.size)
    }

    public fun writeAll(buf: ByteArray): Result<Unit> = write(buf).map { }

    public fun writeString(text: String): Result<Unit> = writeAll(text.encodeToByteArray())

    public fun writeVectored(bufs: List<ByteArray>): Result<Int> {
        var total = 0
        for (buf in bufs) {
            val written = write(buf).getOrElse { err -> return Result.failure(err) }
            total += written
        }
        return Result.success(total)
    }

    public fun flush(): Result<Unit> = shared.flushToDisk()

    public fun seek(pos: SeekFrom): Result<Long> {
        shared.syncFromDiskIfPresent()
        val target =
            when (pos) {
                is SeekFrom.Start -> pos.position
                is SeekFrom.End -> {
                    val base = shared.length.toLong()
                    val sum = base + pos.offset
                    if ((pos.offset > 0 && sum < base) || (pos.offset < 0 && sum > base)) {
                        return Result.failure(IoException(IoErrorKind.InvalidInput, "seek overflow"))
                    }
                    sum
                }
                is SeekFrom.Current -> {
                    val base = position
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
        position = target
        return Result.success(position)
    }

    public companion object {
        public fun options(): OpenOptions = OpenOptions.new()

        public fun open(path: String): Result<TempFile> =
            OpenOptions
                .new()
                .read(true)
                .open(path)

        public fun create(path: String): Result<TempFile> =
            OpenOptions
                .new()
                .write(true)
                .create(true)
                .truncate(true)
                .open(path)
    }
}

internal fun fsExists(path: Path): Boolean =
    runCatching { SystemFileSystem.exists(path) }.getOrDefault(false)

internal fun fsExistsPath(path: String): Boolean {
    if (path.isEmpty()) return false
    return fsExists(Path(path))
}

internal fun fsIsFile(path: String): Boolean {
    if (path.isEmpty()) return false
    val meta = runCatching { SystemFileSystem.metadataOrNull(Path(path)) }.getOrNull() ?: return false
    return meta.isRegularFile
}

internal fun fsIsDir(path: String): Boolean {
    if (path.isEmpty()) return false
    val meta = runCatching { SystemFileSystem.metadataOrNull(Path(path)) }.getOrNull() ?: return false
    return meta.isDirectory
}

internal fun fsReadAllBytes(path: Path): Result<ByteArray> =
    runCatching {
        SystemFileSystem.source(path).buffered().use { it.readByteArray() }
    }.fold(
        onSuccess = { Result.success(it) },
        onFailure = { err -> Result.failure(mapFsThrowable(err)) },
    )

internal fun fsWriteAllBytes(path: Path, bytes: ByteArray): Result<Unit> =
    runCatching {
        SystemFileSystem.sink(path, append = false).buffered().use { sink ->
            sink.write(bytes)
            sink.flush()
        }
    }.fold(
        onSuccess = { Result.success(Unit) },
        onFailure = { err -> Result.failure(mapFsThrowable(err)) },
    )

internal fun fsRemoveFile(path: String): Result<Unit> {
    if (path.isEmpty()) {
        return Result.failure(IoException(IoErrorKind.NotFound, "empty file path"))
    }
    val fsPath = Path(path)
    val meta = runCatching { SystemFileSystem.metadataOrNull(fsPath) }.getOrNull()
    if (meta == null) {
        return Result.failure(IoException(IoErrorKind.NotFound, "file does not exist: $path"))
    }
    if (meta.isDirectory) {
        return Result.failure(IoException(IoErrorKind.IsADirectory, "path is a directory: $path"))
    }
    return runCatching {
        SystemFileSystem.delete(fsPath, mustExist = true)
    }.fold(
        onSuccess = { Result.success(Unit) },
        onFailure = { err -> Result.failure(mapFsThrowable(err)) },
    )
}

internal fun fsRename(oldPath: String, newPath: String, overwrite: Boolean): Result<Unit> {
    val src = Path(oldPath)
    val dst = Path(newPath)
    if (!fsExists(src)) {
        return Result.failure(IoException(IoErrorKind.NotFound, "source file does not exist: $oldPath"))
    }
    if (!overwrite && fsExists(dst)) {
        return Result.failure(IoException(IoErrorKind.AlreadyExists, "destination already exists: $newPath"))
    }
    val dstParent = dst.parent
    if (dstParent != null && !fsExists(dstParent)) {
        return Result.failure(IoException(IoErrorKind.NotFound, "destination directory does not exist: $dstParent"))
    }
    return runCatching {
        SystemFileSystem.atomicMove(src, dst)
    }.fold(
        onSuccess = { Result.success(Unit) },
        onFailure = { err -> Result.failure(mapFsThrowable(err)) },
    )
}

internal fun fsCreateDirSingle(path: String): Result<Unit> {
    if (path.isEmpty()) {
        return Result.failure(IoException(IoErrorKind.InvalidInput, "empty directory path"))
    }
    val fsPath = Path(path)
    val parent = fsPath.parent
    if (parent != null && !fsExists(parent)) {
        return Result.failure(IoException(IoErrorKind.NotFound, "parent directory does not exist: $parent"))
    }
    if (fsExists(fsPath)) {
        return Result.failure(IoException(IoErrorKind.AlreadyExists, "directory already exists: $path"))
    }
    return runCatching {
        SystemFileSystem.createDirectories(fsPath, mustCreate = true)
    }.fold(
        onSuccess = { Result.success(Unit) },
        onFailure = { err -> Result.failure(mapFsThrowable(err)) },
    )
}

public fun removeDirAll(path: String): Result<Unit> {
    if (path.isEmpty()) {
        return Result.failure(IoException(IoErrorKind.NotFound, "empty directory path"))
    }
    val root = Path(path)
    val meta =
        runCatching { SystemFileSystem.metadataOrNull(root) }.getOrElse { err ->
            return Result.failure(mapFsThrowable(err))
        } ?: return Result.failure(IoException(IoErrorKind.NotFound, "directory does not exist: $path"))
    if (!meta.isDirectory) {
        return Result.failure(IoException(IoErrorKind.NotADirectory, "not a directory: $path"))
    }
    return deleteDirectoryTree(root)
}

private fun deleteDirectoryTree(dir: Path): Result<Unit> {
    val entries =
        runCatching { SystemFileSystem.list(dir) }.getOrElse { err ->
            return Result.failure(mapFsThrowable(err))
        }
    for (entry in entries) {
        val entryMeta =
            runCatching { SystemFileSystem.metadataOrNull(entry) }.getOrElse { err ->
                return Result.failure(mapFsThrowable(err))
            }
        if (entryMeta != null && entryMeta.isDirectory) {
            val childRes = deleteDirectoryTree(entry)
            if (childRes.isFailure) return childRes
        } else {
            val delRes = runCatching { SystemFileSystem.delete(entry, mustExist = false) }
            if (delRes.isFailure) {
                return Result.failure(mapFsThrowable(delRes.exceptionOrNull()!!))
            }
        }
    }
    return runCatching {
        SystemFileSystem.delete(dir, mustExist = true)
    }.fold(
        onSuccess = { Result.success(Unit) },
        onFailure = { err -> Result.failure(mapFsThrowable(err)) },
    )
}

internal fun mapFsThrowable(err: Throwable): IoException {
    if (err is IoException) return err
    if (err is FileNotFoundException) {
        return IoException(IoErrorKind.NotFound, err)
    }
    val msg = err.message ?: ""
    val lower = msg.lowercase()
    val kind =
        when {
            lower.contains("already exists") || lower.contains("eexist") -> IoErrorKind.AlreadyExists
            lower.contains("does not exist") || lower.contains("no such file") || lower.contains("enoent") ->
                IoErrorKind.NotFound
            lower.contains("permission") || lower.contains("eacces") || lower.contains("eperm") ->
                IoErrorKind.PermissionDenied
            lower.contains("not empty") || lower.contains("enotempty") -> IoErrorKind.DirectoryNotEmpty
            lower.contains("not a directory") || lower.contains("enotdir") -> IoErrorKind.NotADirectory
            lower.contains("is a directory") || lower.contains("eisdir") -> IoErrorKind.IsADirectory
            err is UnsupportedOperationException -> IoErrorKind.Unsupported
            err is IOException -> IoErrorKind.Other
            else -> IoErrorKind.Other
        }
    return IoException(kind, err)
}
