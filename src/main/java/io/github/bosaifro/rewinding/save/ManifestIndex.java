// Maintains the in-memory index of saved snapshot manifests.

package io.github.bosaifro.rewinding.save;

import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import io.github.bosaifro.rewinding.Rewinding;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

public final class ManifestIndex {
    private static final Gson GSON = new Gson();

    private final List<SnapshotManifest> manifests = new ArrayList<>();

    private ManifestIndex() {}

    public static ManifestIndex scan(Path manifestsDir) throws IOException {
        Files.createDirectories(manifestsDir);
        ManifestIndex index = new ManifestIndex();
        try (Stream<Path> files = Files.list(manifestsDir)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".json")).toList()) {
                try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    SnapshotManifest manifest = GSON.fromJson(reader, SnapshotManifest.class);

                    if (manifest != null && manifest.id != null && manifest.chunks != null) {

                        if (manifest.name == null) manifest.name = "unnamed";
                        if (manifest.trigger == null) manifest.trigger = "unknown";
                        if (manifest.scope == null) manifest.scope = "full";
                        manifest.filePath = file;
                        index.manifests.add(manifest);
                    } else {
                        Rewinding.LOGGER.warn("[rewinding] ignoring malformed manifest: {}", file);
                    }
                } catch (JsonSyntaxException | IOException e) {
                    Rewinding.LOGGER.warn("[rewinding] ignoring unreadable manifest {}: {}", file, e.getMessage());
                }
            }
        }
        index.manifests.sort(Comparator.comparingLong(m -> m.wallTimeEpochMs));
        return index;
    }

    public void add(SnapshotManifest manifest) {
        manifests.add(manifest);
    }

    public SnapshotManifest remove(String id) {
        for (int i = 0; i < manifests.size(); i++) {
            if (manifests.get(i).id.equals(id)) {
                return manifests.remove(i);
            }
        }
        return null;
    }

    public SnapshotManifest find(String id) {
        for (SnapshotManifest m : manifests) {
            if (m.id.equals(id)) return m;
        }
        return null;
    }

    public int count() {
        return manifests.size();
    }

    public List<SnapshotManifest> all() {
        return List.copyOf(manifests);
    }
}
