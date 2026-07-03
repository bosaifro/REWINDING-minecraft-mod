// Stores immutable content-addressed NBT blobs for snapshots.

package io.github.bosaifro.rewinding.save;

import io.github.bosaifro.rewinding.Rewinding;
import io.github.bosaifro.rewinding.util.AtomicFiles;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;

import java.io.ByteArrayOutputStream;
import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.stream.Stream;

public final class ObjectStore {
    private final Path objectsDir;
    private final Path tmpDir;

    public ObjectStore(Path objectsDir) throws IOException {
        this.objectsDir = objectsDir;
        this.tmpDir = objectsDir.resolve("tmp");
        Files.createDirectories(tmpDir);
        sweepTmp();
    }

    private void sweepTmp() throws IOException {
        try (Stream<Path> leftovers = Files.list(tmpDir)) {
            for (Path p : leftovers.toList()) {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException e) {
                    Rewinding.LOGGER.warn("[rewinding] could not sweep tmp entry {}: {}", p.getFileName(), e.getMessage());
                }
            }
        }
    }

    public static boolean isValidHash(String hash) {
        if (hash == null || hash.length() != 64) return false;
        for (int i = 0; i < 64; i++) {
            char c = hash.charAt(i);
            if ((c < '0' || c > '9') && (c < 'a' || c > 'f')) return false;
        }
        return true;
    }

    public record PutResult(String hash, boolean wasNew) {}

    public PutResult put(CompoundTag tag) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        NbtIo.write(tag, (DataOutput) new DataOutputStream(bytes));
        String hash = hashOf(bytes.toByteArray());

        Path dest = pathFor(hash);
        if (Files.exists(dest)) return new PutResult(hash, false);

        Files.createDirectories(dest.getParent());
        Path tmp = tmpDir.resolve(hash + ".tmp");
        NbtIo.writeCompressed(tag, tmp);
        AtomicFiles.move(tmp, dest);
        return new PutResult(hash, true);
    }

    public boolean contains(String hash) {
        return isValidHash(hash) && Files.exists(pathFor(hash));
    }

    public CompoundTag get(String hash) throws IOException {
        if (!isValidHash(hash)) throw new IOException("not a valid blob hash: " + hash);
        return NbtIo.readCompressed(pathFor(hash), NbtAccounter.unlimitedHeap());
    }

    private Path pathFor(String hash) {
        return objectsDir.resolve(hash.substring(0, 2)).resolve(hash + ".nbt");
    }

    private static String hashOf(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
