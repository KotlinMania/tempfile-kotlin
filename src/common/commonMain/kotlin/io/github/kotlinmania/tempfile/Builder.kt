package io.github.kotlinmania.tempfile

import io.github.kotlinmania.tempfile.dir.TempDir
import io.github.kotlinmania.tempfile.dir.create as dirCreate
import io.github.kotlinmania.tempfile.env.tempDir
import io.github.kotlinmania.tempfile.file.NamedTempFile
import io.github.kotlinmania.tempfile.file.OpenOptions
import io.github.kotlinmania.tempfile.file.Permissions
import io.github.kotlinmania.tempfile.file.TempFile
import io.github.kotlinmania.tempfile.file.TempPath
import io.github.kotlinmania.tempfile.file.createNamed
import io.github.kotlinmania.tempfile.util.createHelper

/**
 * Create a new temporary file or directory with custom options.
 */
public open class Builder(
    public var randomLen: Int = NUM_RAND_CHARS,
    public var prefix: String = ".tmp",
    public var suffix: String = "",
    public var append: Boolean = false,
    public var permissions: Permissions? = null,
    public var disableCleanup: Boolean = false,
) {
    public open fun clone(): Builder =
        Builder(
            randomLen = randomLen,
            prefix = prefix,
            suffix = suffix,
            append = append,
            permissions = permissions,
            disableCleanup = disableCleanup,
        )

    /**
     * Set a custom filename prefix. Default: `".tmp"`.
     */
    public open fun prefix(prefix: String): Builder {
        this.prefix = prefix
        return this
    }

    /**
     * Set a custom filename suffix. Default: `""`.
     */
    public open fun suffix(suffix: String): Builder {
        this.suffix = suffix
        return this
    }

    /**
     * Set the number of random characters in the generated name. Default: `6`.
     */
    public open fun randBytes(rand: Int): Builder {
        require(rand >= 0) { "rand must be non-negative" }
        this.randomLen = rand
        return this
    }

    /**
     * Configure the file to be opened in append-only mode. Default: `false`.
     */
    public open fun append(append: Boolean): Builder {
        this.append = append
        return this
    }

    /**
     * Set the permissions for the new temporary file or directory.
     */
    public open fun permissions(permissions: Permissions): Builder {
        this.permissions = permissions
        return this
    }

    /**
     * Disable automatic cleanup when the resulting [NamedTempFile] or [TempDir] is dropped.
     */
    public open fun disableCleanup(disableCleanup: Boolean): Builder {
        this.disableCleanup = disableCleanup
        return this
    }

    /**
     * Deprecated alias for [Builder.disableCleanup].
     */
    @Deprecated("Use Builder.disableCleanup", ReplaceWith("disableCleanup(keep)"))
    public open fun keep(keep: Boolean): Builder = disableCleanup(keep)

    /**
     * Create a named temporary file inside [tempDir].
     */
    public open fun tempfile(): Result<NamedTempFile<TempFile>> = tempfileIn(tempDir())

    /**
     * Create a named temporary file inside [dir].
     */
    public open fun tempfileIn(dir: String): Result<NamedTempFile<TempFile>> =
        createHelper(dir, prefix, suffix, randomLen) { path ->
            createNamed(
                path = path,
                openOptions = OpenOptions.new().append(append),
                permissions = permissions,
                keep = disableCleanup,
            )
        }

    /**
     * Create a temporary directory inside [tempDir].
     */
    public open fun tempdir(): Result<TempDir> = tempdirIn(tempDir())

    /**
     * Create a temporary directory inside [dir].
     */
    public open fun tempdirIn(dir: String): Result<TempDir> =
        createHelper(dir, prefix, suffix, randomLen) { path ->
            dirCreate(path, permissions, disableCleanup)
        }

    /**
     * Create a temporary file or resource inside [tempDir] using closure [f].
     */
    public open fun <R> make(f: (String) -> Result<R>): Result<NamedTempFile<R>> = makeIn(tempDir(), f)

    /**
     * Create a temporary file or resource inside [dir] using closure [f].
     */
    public open fun <R> makeIn(dir: String, f: (String) -> Result<R>): Result<NamedTempFile<R>> =
        createHelper(dir, prefix, suffix, randomLen) { path ->
            f(path).map { created ->
                NamedTempFile.fromParts(
                    file = created,
                    path = TempPath.new(path = path, disableCleanup = disableCleanup),
                )
            }
        }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Builder) return false
        return randomLen == other.randomLen &&
            prefix == other.prefix &&
            suffix == other.suffix &&
            append == other.append &&
            permissions == other.permissions &&
            disableCleanup == other.disableCleanup
    }

    override fun hashCode(): Int {
        var result = randomLen
        result = 31 * result + prefix.hashCode()
        result = 31 * result + suffix.hashCode()
        result = 31 * result + append.hashCode()
        result = 31 * result + (permissions?.hashCode() ?: 0)
        result = 31 * result + disableCleanup.hashCode()
        return result
    }

    override fun toString(): String =
        "Builder(randomLen=$randomLen, prefix=$prefix, suffix=$suffix, " +
            "append=$append, permissions=$permissions, disableCleanup=$disableCleanup)"

    public companion object {
        public fun default(): Builder = Builder()

        public fun new(): Builder = default()
    }
}
