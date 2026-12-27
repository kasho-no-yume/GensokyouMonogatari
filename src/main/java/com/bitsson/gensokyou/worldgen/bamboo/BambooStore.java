package com.bitsson.gensokyou.worldgen.bamboo;

import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Axis;
import com.bitsson.gensokyou.worldgen.bamboo.BambooPlan.Swap;
import com.bitsson.gensokyou.worldgen.bamboo.BambooSites.Cell;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.CRC32;

/** Per-dimension decision. An empty region directory is also created for brand new levels. */
final class BambooStore {
    static final String FILE = "data/gensokyou_bamboo_folds.dat";
    private static final int VERSION = 3;
    enum Mode { LEGACY, NEW, SAVED }

    private BambooStore() {}

    static Mode mode(Path dimension) throws IOException {
        if (!Files.notExists(dimension.resolve(FILE))) return Mode.SAVED;
        if (!Files.notExists(dimension.resolve("data/gensokyou_forest_sites.dat"))) return Mode.LEGACY;
        Path region = dimension.resolve("region");
        if (!Files.notExists(region)) {
            try (var files = Files.newDirectoryStream(region, "r.*.*.mca")) {
                if (files.iterator().hasNext()) return Mode.LEGACY;
            }
        }
        return Mode.NEW;
    }

    // SavedData catches read errors as if data were missing. Use a strict, write-once file so a
    // truncated or newer table can never be replaced by a newly rolled one during autosave.
    static void save(Path directory, long seed, BambooPlanner.Result result) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            out.writeInt(VERSION);
            out.writeLong(seed);
            out.writeByte(result.plan().nodeSizeChunks());
            out.writeInt(result.attempt());
            out.writeInt(result.cells());
            out.writeInt(result.routes().missedIn());
            out.writeInt(result.routes().missedOut());
            out.writeInt(result.plan().groups().size());
            for (var group : result.plan().groups()) {
                out.writeInt(group.size());
                for (Cell cell : new TreeSet<>(group)) writeCell(out, cell);
            }
            out.writeInt(result.plan().swaps().size());
            for (var swap : result.plan().swaps()) {
                out.writeByte(swap.axis().ordinal());
                writeCell(out, swap.a());
                writeCell(out, swap.b());
                out.writeByte(swap.length());
            }
            out.writeInt(checksum(bytes.toByteArray(), bytes.size()));
        }
        Path path = directory.resolve(FILE);
        Files.createDirectories(path.getParent());
        if (!Files.notExists(path)) throw new IOException("Bamboo plan already exists: " + path);
        Path temp = Files.createTempFile(path.getParent(), "bamboo-", ".tmp");
        try {
            Files.write(temp, bytes.toByteArray());
            Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    static BambooPlanner.Result read(Path directory, long seed, BambooPlanner planner) throws IOException {
        Path path = directory.resolve(FILE);
        if (Files.size(path) > 4_194_304) throw new IOException("Oversized bamboo plan");
        byte[] bytes = Files.readAllBytes(path);
        int size = bytes.length - 4;
        if (size < 36 || ByteBuffer.wrap(bytes).getInt(size) != checksum(bytes, size))
            throw new IOException("Damaged bamboo plan: " + path);
        try (var in = new DataInputStream(new ByteArrayInputStream(bytes, 0, size))) {
            int version = in.readInt();
            if (version < 1 || version > VERSION || in.readLong() != seed) throw new IOException("Bamboo version or seed mismatch");
            int nodeSize = version == 1 ? 1 : in.readUnsignedByte();
            int attempt = in.readInt(), cells = in.readInt(), missedIn = in.readInt(), missedOut = in.readInt();
            var groups = new ArrayList<Set<Cell>>();
            for (int n = count(in, 1024); n > 0; n--) {
                var group = new TreeSet<Cell>();
                for (int i = count(in, 100_000); i > 0; i--) {
                    if (!group.add(readCell(in))) throw new IOException("Duplicate group cell");
                }
                groups.add(group);
            }
            var swaps = new ArrayList<Swap>();
            // Even a one-chunk swap consumes four distinct directed edges. The actual forest
            // bounds the number of swaps independently of the untrusted count in the file.
            for (int n = count(in, planner.forestSize()); n > 0; n--) {
                int axis = in.readUnsignedByte();
                if (axis > 1) throw new IOException("Invalid bamboo axis");
                swaps.add(new Swap(Axis.values()[axis], readCell(in), readCell(in), in.readUnsignedByte()));
            }
            if (in.available() != 0 || attempt < 0 || attempt >= 32) throw new IOException("Malformed bamboo table");
            var result = planner.verify(new BambooPlan(nodeSize, groups, swaps, version >= 3), attempt);
            if (result.cells() != cells || result.routes().missedIn() != missedIn || result.routes().missedOut() != missedOut)
                throw new IOException("Bamboo validation summary mismatch");
            return result;
        } catch (IllegalArgumentException e) {
            throw new IOException("Invalid bamboo plan: " + path, e);
        }
    }

    private static int checksum(byte[] bytes, int size) {
        var crc = new CRC32();
        crc.update(bytes, 0, size);
        return (int) crc.getValue();
    }

    private static int count(DataInputStream in, int max) throws IOException {
        int count = in.readInt();
        if (count < 1 || count > max) throw new IOException("Invalid bamboo table size: " + count);
        return count;
    }

    private static void writeCell(DataOutputStream out, Cell cell) throws IOException {
        out.writeShort(cell.x());
        out.writeShort(cell.z());
    }

    private static Cell readCell(DataInputStream in) throws IOException { return new Cell(in.readShort(), in.readShort()); }
}
