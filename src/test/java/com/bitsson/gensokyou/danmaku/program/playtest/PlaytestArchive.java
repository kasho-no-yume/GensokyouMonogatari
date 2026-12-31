package com.bitsson.gensokyou.danmaku.program.playtest;

import com.google.gson.JsonObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import static com.bitsson.gensokyou.danmaku.program.playtest.PlaytestTypes.*;

/** Fixed-root, bounded recording I/O. No API accepts an arbitrary filesystem path. */
final class PlaytestArchive {
    private PlaytestArchive() {}
    static byte[] compress(Object value) throws IOException {
        var output = new ByteArrayOutputStream();
        try (var gzip = new GZIPOutputStream(output)) { gzip.write(PlaytestJson.encode(value).getBytes(StandardCharsets.UTF_8)); }
        return output.toByteArray();
    }
    static JsonObject json(byte[] bytes, boolean compressed) throws IOException {
        if (compressed) try (var input = new GZIPInputStream(new ByteArrayInputStream(bytes))) {
            bytes = input.readNBytes((int)PlaytestRecord.MAX_BYTES + 1);
        }
        if (bytes.length > PlaytestRecord.MAX_BYTES) throw new Failure("EVIDENCE_BUDGET", "recording block exceeds the read budget");
        return PlaytestJson.parseRecording(new String(bytes, StandardCharsets.UTF_8));
    }
    static Path file(Path root, String relative) throws IOException {
        if (relative == null || !relative.matches("[a-zA-Z0-9_./-]+") || relative.contains("..") || relative.startsWith("/"))
            throw new Failure("INVALID_PATH", "canonical relative recording file required");
        Path path = root.resolve(relative).normalize();
        if (!path.toAbsolutePath().startsWith(root.toAbsolutePath()) || !path.toRealPath().startsWith(root.toRealPath()))
            throw new Failure("INVALID_PATH", "recording file leaves its output root");
        if (!Files.isRegularFile(path) || Files.size(path) > PlaytestRecord.MAX_BYTES)
            throw new Failure("EVIDENCE_BUDGET", "bounded regular recording file required");
        return path;
    }
    static byte[] read(Path root, String relative) throws IOException { return Files.readAllBytes(file(root, relative)); }
    static void atomic(Path path, byte[] data) throws IOException {
        Path temporary = path.resolveSibling(path.getFileName() + ".tmp");
        Files.write(temporary, data, StandardOpenOption.CREATE_NEW);
        try { Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
        catch (AtomicMoveNotSupportedException ignored) { Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING); }
        finally { Files.deleteIfExists(temporary); }
    }
}
