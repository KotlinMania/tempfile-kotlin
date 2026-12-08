import Foundation
import Tempfile
import Testing

@Suite struct TempfileExportTests {
    @Test func versionAndDefaultTempDirAreExported() {
        #expect(Tempfile.shared.VERSION == "3.17.1")
        let defaultDir = env.tempDir()
        #expect(!defaultDir.isEmpty)
    }

    @Test func tempDirLifecycleAndRecursiveCleanup() throws {
        let created = try Builder.companion.new()
            .prefix(prefix: "swift-dir-")
            .suffix(suffix: "-end")
            .randBytes(rand: 8)
            .tempdir()
        let dirPath = created.path()
        #expect(dirPath.contains("swift-dir-"))
        #expect(dirPath.hasSuffix("-end"))
        #expect(FileManager.default.fileExists(atPath: dirPath))

        let nestedDir = (dirPath as NSString).appendingPathComponent("nested")
        try FileManager.default.createDirectory(atPath: nestedDir, withIntermediateDirectories: true)
        let nestedFile = (nestedDir as NSString).appendingPathComponent("note.txt")
        try "hello swift".write(toFile: nestedFile, atomically: true, encoding: .utf8)
        #expect(FileManager.default.fileExists(atPath: nestedFile))

        _ = try created.close()
        #expect(!FileManager.default.fileExists(atPath: dirPath))
    }

    @Test func tempDirKeepAndExplicitRemoveDirAll() throws {
        let created = try dir.tempdir()
        let keptPath = created.keep()
        #expect(!keptPath.isEmpty)
        #expect(FileManager.default.fileExists(atPath: keptPath))

        _ = try file.removeDirAll(path: keptPath)
        #expect(!FileManager.default.fileExists(atPath: keptPath))
    }

    @Test func namedTempFileWriteSeekReadAndClose() throws {
        let named = try file.NamedTempFile.companion.withPrefix(prefix: "swift-file-")
        let filePath = named.path()
        #expect(FileManager.default.fileExists(atPath: filePath))

        let handle = named.asFile() as! file.TempFile
        _ = try handle.writeString(text: "Brian was here.")
        let pos = try handle.seek(pos: file.SeekFrom.Start(position: 0))
        #expect(pos == 0)

        let readBack = try handle.readAllBytes()
        #expect(readBack.size == 15)

        _ = try named.close()
        #expect(!FileManager.default.fileExists(atPath: filePath))
    }

    @Test func spooledTempFileRolloverAndSeek() throws {
        let spooledFile = spooled.spooledTempfile(maxSize: 8)
        #expect(!spooledFile.isRolled())

        let probePath = (env.tempDir() as NSString).appendingPathComponent("swift-spooled-probe-\(UUID().uuidString)")
        let firstHandle = try file.TempFile.companion.create(path: probePath)
        defer {
            try? FileManager.default.removeItem(atPath: probePath)
        }
        _ = try firstHandle.writeString(text: "abcd")
        _ = try firstHandle.seek(pos: file.SeekFrom.Start(position: 0))
        let smallBytes = try firstHandle.readAllBytes()

        let writtenSmall = try spooledFile.write(buf: smallBytes)
        #expect(writtenSmall == 4)
        #expect(!spooledFile.isRolled())

        let writtenSecond = try spooledFile.write(buf: smallBytes)
        #expect(writtenSecond == 4)
        #expect(!spooledFile.isRolled())

        let writtenThird = try spooledFile.write(buf: smallBytes)
        #expect(writtenThird == 4)
        #expect(spooledFile.isRolled())
        #expect(try spooledFile.streamPosition() == 12)
    }
}
