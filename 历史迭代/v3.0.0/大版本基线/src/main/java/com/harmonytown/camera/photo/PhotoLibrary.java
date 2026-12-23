package com.harmonytown.camera.photo;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Thread-safe photo index backed by {@code library.json} in the photo directory.
 * All public methods synchronize on this instance because the local web server
 * handles requests on worker threads.
 */
public final class PhotoLibrary {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String INDEX_FILE = "library.json";

    private final Path root;
    private final Path indexPath;
    private final Map<String, PhotoRecord> records = new LinkedHashMap<>();

    public PhotoLibrary(Path root) throws IOException {
        this.root = root.toAbsolutePath().normalize();
        this.indexPath = this.root.resolve(INDEX_FILE);
        Files.createDirectories(this.root);
        refresh();
    }

    public Path root() {
        return root;
    }

    /** Reloads metadata and rescans the directory. */
    public synchronized void refresh() throws IOException {
        Map<String, PhotoRecord> indexed = readIndex();
        Map<String, PhotoRecord> next = new LinkedHashMap<>();

        if (Files.isDirectory(root)) {
            try (var stream = Files.list(root)) {
                List<Path> files = stream
                        .filter(Files::isRegularFile)
                        .filter(this::isImageFile)
                        .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                        .toList();
                for (Path file : files) {
                    String id = file.getFileName().toString();
                    if (!isValidId(id)) {
                        continue;
                    }
                    PhotoRecord record = indexed.get(id);
                    if (record == null) {
                        record = new PhotoRecord();
                        record.id = id;
                    }
                    record.id = id;
                    long mtime = Files.getLastModifiedTime(file).toMillis();
                    long size = Files.size(file);
                    boolean changed = record.fileMtime != mtime || record.sizeBytes != size;
                    record.sizeBytes = size;
                    record.fileMtime = mtime;
                    record.createdAt = record.createdAt > 0 ? record.createdAt : record.fileMtime;
                    record.caption = record.caption == null ? "" : record.caption;
                    if (changed || record.width <= 0 || record.height <= 0) {
                        int[] dimensions = readDimensions(file);
                        record.width = dimensions[0];
                        record.height = dimensions[1];
                    }
                    record.metadata = PhotoMetadataIO.read(file);
                    next.put(id, record);
                }
            }
        }

        records.clear();
        records.putAll(next);
        writeIndex();
    }

    public synchronized List<PhotoRecord> list() {
        List<PhotoRecord> out = new ArrayList<>();
        for (PhotoRecord record : records.values()) {
            out.add(record.copy());
        }
        out.sort(Comparator
                .comparingLong((PhotoRecord r) -> r.createdAt).reversed()
                .thenComparing(r -> r.id));
        return out;
    }

    public synchronized PhotoRecord find(String id) {
        if (!isValidId(id)) {
            return null;
        }
        PhotoRecord record = records.get(id);
        return record == null ? null : record.copy();
    }

    public synchronized PhotoRecord update(String id, Consumer<PhotoRecord> mutator) throws IOException {
        PhotoRecord record = require(id);
        mutator.accept(record);
        record.caption = record.caption == null ? "" : record.caption;
        writeIndex();
        return record.copy();
    }

    public synchronized List<String> deleteToTrash(List<String> ids) throws IOException {
        List<String> changed = new ArrayList<>();
        for (String id : safeIds(ids)) {
            PhotoRecord record = records.get(id);
            if (record != null && !record.trashed) {
                record.trashed = true;
                changed.add(id);
            }
        }
        if (!changed.isEmpty()) {
            writeIndex();
        }
        return changed;
    }

    public synchronized List<String> restore(List<String> ids) throws IOException {
        List<String> changed = new ArrayList<>();
        for (String id : safeIds(ids)) {
            PhotoRecord record = records.get(id);
            if (record != null && record.trashed) {
                record.trashed = false;
                changed.add(id);
            }
        }
        if (!changed.isEmpty()) {
            writeIndex();
        }
        return changed;
    }

    public synchronized int permanentDelete(List<String> ids) throws IOException {
        int removed = 0;
        for (String id : safeIds(ids)) {
            PhotoRecord record = records.remove(id);
            if (record == null) {
                continue;
            }
            Files.deleteIfExists(root.resolve(id));
            Files.deleteIfExists(PhotoMetadataIO.sidecarOf(root.resolve(id)));
            removed++;
        }
        if (removed > 0) {
            writeIndex();
        }
        return removed;
    }

    public synchronized int emptyTrash() throws IOException {
        List<String> trash = new ArrayList<>();
        for (PhotoRecord record : records.values()) {
            if (record.trashed) {
                trash.add(record.id);
            }
        }
        return permanentDelete(trash);
    }

    /** Returns the absolute file path, or throws if the photo is not in the index. */
    public synchronized Path fileOf(String id) throws IOException {
        PhotoRecord record = require(id);
        Path file = root.resolve(record.id).normalize();
        if (!file.getParent().equals(root) || !Files.isRegularFile(file)) {
            throw new IOException("Photo file is missing: " + id);
        }
        return file;
    }

    public static boolean isValidId(String id) {
        if (id == null || id.isBlank() || id.equals(".") || id.equals("..")) {
            return false;
        }
        return !id.contains("/") && !id.contains("\\")
                && id.equals(Path.of(id).getFileName().toString())
                && id.chars().noneMatch(ch -> ch < 0x20);
    }

    private PhotoRecord require(String id) throws IOException {
        if (!isValidId(id)) {
            throw new IOException("Invalid photo id");
        }
        PhotoRecord record = records.get(id);
        if (record == null) {
            throw new IOException("Unknown photo: " + id);
        }
        return record;
    }

    private List<String> safeIds(List<String> ids) {
        List<String> out = new ArrayList<>();
        if (ids == null) {
            return out;
        }
        for (String id : ids) {
            if (isValidId(id)) {
                out.add(id);
            }
        }
        return out;
    }

    private boolean isImageFile(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg");
    }

    private Map<String, PhotoRecord> readIndex() throws IOException {
        if (!Files.isRegularFile(indexPath)) {
            return new LinkedHashMap<>();
        }
        try {
            String json = Files.readString(indexPath, StandardCharsets.UTF_8);
            IndexData data = GSON.fromJson(json, IndexData.class);
            Map<String, PhotoRecord> out = new LinkedHashMap<>();
            if (data != null && data.photos != null) {
                for (PhotoRecord record : data.photos) {
                    if (record != null && isValidId(record.id)) {
                        out.put(record.id, record);
                    }
                }
            }
            return out;
        } catch (RuntimeException e) {
            // A truncated or otherwise corrupt index should not hide the image
            // files from the manager. Preserve it for manual recovery and let
            // refresh() rebuild the index from the files on disk.
            try {
                Files.move(indexPath, root.resolve(INDEX_FILE + ".corrupt"),
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
            }
            return new LinkedHashMap<>();
        }
    }

    private void writeIndex() throws IOException {
        IndexData data = new IndexData();
        data.photos = new ArrayList<>();
        for (PhotoRecord record : records.values()) {
            PhotoRecord indexed = record.copy();
            // Sidecars are authoritative; never duplicate metadata in the index.
            indexed.metadata = null;
            data.photos.add(indexed);
        }
        Path temp = root.resolve(INDEX_FILE + "." + UUID.randomUUID() + ".tmp");
        try {
            Files.writeString(temp, GSON.toJson(data), StandardCharsets.UTF_8);
            try {
                Files.move(temp, indexPath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, indexPath, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static int[] readDimensions(Path file) {
        try (ImageInputStream input = ImageIO.createImageInputStream(file.toFile())) {
            if (input == null) {
                return new int[]{0, 0};
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                return new int[]{0, 0};
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                return new int[]{reader.getWidth(0), reader.getHeight(0)};
            } finally {
                reader.dispose();
            }
        } catch (Exception ignored) {
            return new int[]{0, 0};
        }
    }

    private static final class IndexData {
        List<PhotoRecord> photos;
    }
}
