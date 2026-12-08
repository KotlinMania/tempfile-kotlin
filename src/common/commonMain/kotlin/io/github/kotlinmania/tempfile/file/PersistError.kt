package io.github.kotlinmania.tempfile.file

import io.github.kotlinmania.tempfile.error.IoException

/**
 * Error returned when persisting a [TempPath] fails.
 */
public open class PathPersistError(
    public val error: IoException,
    public val path: TempPath,
) : RuntimeException("failed to persist temporary file path: $error", error) {
    public open fun fmt(f: StringBuilder) {
        f.append("failed to persist temporary file path: $error")
    }

    public open fun fmt(): String {
        val sb = StringBuilder()
        fmt(sb)
        return sb.toString()
    }

    public open fun source(): Throwable? = error

    public open fun intoError(): IoException = error

    public open fun intoTempPath(): TempPath = path

    override fun toString(): String = fmt()
}

/**
 * Error returned when persisting a [NamedTempFile] fails.
 */
public open class PersistError<F>(
    public val error: IoException,
    public val file: NamedTempFile<F>,
) : RuntimeException("failed to persist temporary file: $error", error) {
    public open fun fmt(f: StringBuilder) {
        f.append("failed to persist temporary file: $error")
    }

    public open fun fmt(): String {
        val sb = StringBuilder()
        fmt(sb)
        return sb.toString()
    }

    public open fun source(): Throwable? = error

    public open fun intoError(): IoException = error

    public open fun intoNamedTempFile(): NamedTempFile<F> = file

    override fun toString(): String = fmt()
}
