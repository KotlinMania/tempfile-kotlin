package io.github.kotlinmania.tempfile.dir

import io.github.kotlinmania.tempfile.dir.imp.unix.create as createUnixDir
import io.github.kotlinmania.tempfile.file.Permissions

/**
 * Create a new temporary directory inside [io.github.kotlinmania.tempfile.env.tempDir].
 */
public fun tempdir(): Result<TempDir> = TempDir.new()

/**
 * Create a new temporary directory inside the specified [dir].
 */
public fun tempdirIn(dir: String): Result<TempDir> = TempDir.newIn(dir)

internal fun createDir(
    path: String,
    permissions: Permissions?,
    disableCleanup: Boolean,
): Result<TempDir> = createUnixDir(path, permissions, disableCleanup)

internal fun create(
    path: String,
    permissions: Permissions?,
    disableCleanup: Boolean,
): Result<TempDir> = createUnixDir(path, permissions, disableCleanup)
