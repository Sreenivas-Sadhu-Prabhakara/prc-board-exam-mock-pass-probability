package openmsme.prc.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Map;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * One plain JSON file kept in memory and on disk. Writes go to a temporary file
 * in the same directory with owner-only permissions and are renamed over the old
 * one, so an interrupted save leaves the previous good file intact. If a change
 * is refused or the save fails, memory is rolled back to what is on disk.
 *
 * <p>Two of these are used: one for the rule profiles and one for the
 * candidates and their sittings, which is personal data.
 */
final class Store<T> {

    private final Path path;
    private final Function<Map<String, Object>, T> reader;
    private final Function<T, Map<String, Object>> writer;
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    private T value;

    private Store(Path path, Function<Map<String, Object>, T> reader,
                  Function<T, Map<String, Object>> writer, T value) {
        this.path = path;
        this.reader = reader;
        this.writer = writer;
        this.value = value;
    }

    /** Loads the file, or starts from {@code empty}. Nothing is created until the first save. */
    static <T> Store<T> open(Path file, Function<Map<String, Object>, T> reader,
                             Function<T, Map<String, Object>> writer, T empty) throws IOException {
        Path abs = file.toAbsolutePath().normalize();
        if (!Files.exists(abs) || Files.size(abs) == 0) {
            return new Store<>(abs, reader, writer, empty);
        }
        String raw = Files.readString(abs, StandardCharsets.UTF_8);
        try {
            return new Store<>(abs, reader, writer, reader.apply(Json.parseObject(raw)));
        } catch (IllegalArgumentException e) {
            throw new IOException("the file " + abs + " could not be read: " + e.getMessage(), e);
        }
    }

    Path path() {
        return path;
    }

    <R> R read(Function<T, R> fn) {
        lock.readLock().lock();
        try {
            return fn.apply(value);
        } finally {
            lock.readLock().unlock();
        }
    }

    /** Applies a change and saves it; on any failure the change is undone and the error rethrown. */
    <R> R write(Function<T, R> fn) throws IOException {
        lock.writeLock().lock();
        try {
            String before = Json.write(writer.apply(value));
            try {
                R out = fn.apply(value);
                save(Json.pretty(writer.apply(value)));
                return out;
            } catch (RuntimeException | IOException e) {
                value = reader.apply(Json.parseObject(before));
                throw e;
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    void update(Consumer<T> fn) throws IOException {
        write(v -> {
            fn.accept(v);
            return null;
        });
    }

    private void save(String content) throws IOException {
        Path dir = path.getParent();
        if (dir != null) {
            Files.createDirectories(dir);
        }
        Path tmp = Files.createTempFile(dir, ".prc-", ".tmp");
        try {
            try {
                Files.setPosixFilePermissions(tmp, PosixFilePermissions.fromString("rw-------"));
            } catch (UnsupportedOperationException e) {
                // Not a POSIX file system (Windows): the default permissions stand.
            }
            Files.writeString(tmp, content, StandardCharsets.UTF_8);
            try {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
}
