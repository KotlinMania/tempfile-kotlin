package io.github.kotlinmania.tempfile.file

import io.github.kotlinmania.tempfile.env.tempDir
import io.github.kotlinmania.tempfile.error.IoException
import io.github.kotlinmania.tempfile.error.withErrPath
import io.github.kotlinmania.tempfile.file.imp.unix.create as unixCreate
import io.github.kotlinmania.tempfile.file.imp.unix.createNamed as unixCreateNamed

/**
 * Create a new unnamed temporary file inside [tempDir].
 */
public fun tempfile(): Result<TempFile> = tempfileIn(tempDir())

/**
 * Create a new unnamed temporary file inside [dir].
 */
public fun tempfileIn(dir: String): Result<TempFile> = unixCreate(dir)

internal fun createNamed(
    path: String,
    openOptions: OpenOptions,
    permissions: Permissions?,
    keep: Boolean,
): Result<NamedTempFile<TempFile>> =
    unixCreateNamed(path, openOptions, permissions)
        .withErrPath { path }
        .map { file ->
            NamedTempFile(
                tempPath =
                    TempPath.new(
                        path = path,
                        disableCleanup = keep,
                        linkedSharedState = file.shared,
                    ),
                fileHandle = file,
            )
        }

public fun fromError(error: PathPersistError): IoException = error.error

public fun <F> fromError(error: PersistError<F>): IoException = error.error
