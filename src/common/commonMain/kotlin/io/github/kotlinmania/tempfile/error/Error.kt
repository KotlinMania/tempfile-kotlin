// port-lint: source error.rs
package io.github.kotlinmania.tempfile.error

import io.github.kotlinmania.rustlang.alloc.io.error.new
import io.github.kotlinmania.rustlang.core.error.Error
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.std.path.PathBuf

public open class PathError(
    public var path: PathBuf,
    public var err: io.github.kotlinmania.rustlang.core.io.error.Error,
) : Error {
    override fun toString(): String = "PathError(path=$path, err=$err)"

    public open fun fmt(f: StringBuilder): Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> = run { f.append("${this.err} at path ${this.path}"); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }

    public override fun source(): Error? = this.err.source()

    public companion object
}

public interface IoResultExt<T, SelfType> {
    public fun withErrPath(path: () -> P): SelfType
}

public fun <T> Result<T, io.github.kotlinmania.rustlang.core.io.error.Error>.withErrPath(path: () -> P): Result<T, io.github.kotlinmania.rustlang.core.io.error.Error> =
    this.mapErr({ e ->
        io.github.kotlinmania.rustlang.core.io.error.Error.new(e.kind(), PathError(path = path().into(), err = e))
    })
