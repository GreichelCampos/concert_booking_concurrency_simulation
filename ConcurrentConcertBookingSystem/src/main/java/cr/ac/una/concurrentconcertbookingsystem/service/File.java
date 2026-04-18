package cr.ac.una.concurrentconcertbookingsystem.service;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

public class File {

    private static final ConcurrentMap<Path, ReentrantReadWriteLock> FILE_LOCKS = new ConcurrentHashMap<>();

    private final Gson GSON = new GsonBuilder()
        .setPrettyPrinting()
        .serializeNulls()
        .create();

    public boolean exists(Path path) {
        return Files.exists(path);
    }

    public <T> List<T> readList(Path path, Type type) {
        Lock readLock = resolveLock(path).readLock();
        readLock.lock();
        try {
            if (!exists(path)) {
                return new ArrayList<>();
            }

            String json = Files.readString(path, StandardCharsets.UTF_8);
            if (json == null || json.isBlank()) {
                return new ArrayList<>();
            }

            List<T> data = GSON.fromJson(json, type);
            return data == null ? new ArrayList<>() : data;
        } catch (IOException ex) {
            throw new IllegalStateException("No se pudo leer el archivo.", ex);
        } finally {
            readLock.unlock();
        }
    }

    public <T> void saveList(Path path, List<T> data, Type type) {
        Lock writeLock = resolveLock(path).writeLock();
        writeLock.lock();
        try {
            String json = GSON.toJson(data, type);
            Files.writeString(path, json, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new IllegalStateException("No se pudo guardar el archivo.", ex);
        } finally {
            writeLock.unlock();
        }
    }

    public <T> T read(Path path, Type type) {
        Lock readLock = resolveLock(path).readLock();
        readLock.lock();
        try {
            if (!exists(path)) {
                return null;
            }

            String json = Files.readString(path, StandardCharsets.UTF_8);
            if (json == null || json.isBlank()) {
                return null;
            }

            return GSON.fromJson(json, type);
        } catch (IOException ex) {
            throw new IllegalStateException("No se pudo leer el archivo.", ex);
        } finally {
            readLock.unlock();
        }
    }

    public <T> void save(Path path, T data, Type type) {
        Lock writeLock = resolveLock(path).writeLock();
        writeLock.lock();
        try {
            String json = GSON.toJson(data, type);
            Files.writeString(path, json, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new IllegalStateException("No se pudo guardar el archivo.", ex);
        } finally {
            writeLock.unlock();
        }
    }

    private ReentrantReadWriteLock resolveLock(Path path) {
        Path normalizedPath = path.toAbsolutePath().normalize();
        return FILE_LOCKS.computeIfAbsent(normalizedPath, key -> new ReentrantReadWriteLock(true));
    }
}
