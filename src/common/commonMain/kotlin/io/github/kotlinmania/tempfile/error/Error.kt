// port-lint: source error.rs
package io.github.kotlinmania.tempfile.error

/**
 * Error kind classification matching `std::io::ErrorKind`.
 */
public enum class IoErrorKind {
    NotFound,
    PermissionDenied,
    ConnectionRefused,
    ConnectionReset,
    HostUnreachable,
    NetworkUnreachable,
    ConnectionAborted,
    NotConnected,
    AddrInUse,
    AddrNotAvailable,
    NetworkDown,
    BrokenPipe,
    AlreadyExists,
    WouldBlock,
    NotADirectory,
    IsADirectory,
    DirectoryNotEmpty,
    ReadOnlyFilesystem,
    FilesystemLoop,
    StaleNetworkFileHandle,
    InvalidInput,
    InvalidData,
    TimedOut,
    WriteZero,
    StorageFull,
    NotSeekable,
    FileTooLarge,
    ResourceBusy,
    ExecutableFileBusy,
    Deadlock,
    CrossesDevices,
    TooManyLinks,
    InvalidFilename,
    ArgumentListTooLong,
    Interrupted,
    Unsupported,
    UnexpectedEof,
    OutOfMemory,
    Other,
}

/**
 * Structured I/O error matching `std::io::Error`.
 */
public open class IoException : RuntimeException {
    public val kind: IoErrorKind
    private val renderedPayload: String?

    public constructor(kind: IoErrorKind, message: String) : super(message) {
        this.kind = kind
        this.renderedPayload = null
    }

    public constructor(kind: IoErrorKind, payload: Throwable) : super(payload.message, payload.cause ?: payload) {
        this.kind = kind
        this.renderedPayload = payload.toString()
    }

    override fun toString(): String = renderedPayload ?: (message ?: kind.name)
}

/**
 * Error wrapper attaching filesystem path context to an [IoException].
 */
public open class PathError(
    public val path: String,
    public val err: IoException,
) : RuntimeException("$err at path \"$path\"", err.cause ?: err) {
    public open fun fmt(f: StringBuilder) {
        f.append("$err at path \"$path\"")
    }

    public open fun fmt(): String {
        val sb = StringBuilder()
        fmt(sb)
        return sb.toString()
    }

    public open fun source(): Throwable? = err.cause

    override fun toString(): String = fmt()
}

/**
 * Extension contract attaching path context to a `Result` on failure.
 */
public interface IoResultExt<T> {
    public fun withErrPath(path: () -> String): Result<T>
}

/**
 * Attaches the path returned by [path] to an [IoException] failure.
 */
public fun <T> Result<T>.withErrPath(path: () -> String): Result<T> =
    fold(
        onSuccess = { Result.success(it) },
        onFailure = { e ->
            val ioErr =
                if (e is IoException) {
                    e
                } else {
                    IoException(IoErrorKind.Other, e)
                }
            Result.failure(IoException(ioErr.kind, PathError(path = path(), err = ioErr)))
        },
    )
