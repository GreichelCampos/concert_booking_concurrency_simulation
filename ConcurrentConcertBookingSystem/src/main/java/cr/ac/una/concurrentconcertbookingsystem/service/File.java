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

public class File {

    private final Gson GSON = new GsonBuilder()
        .setPrettyPrinting()
        .serializeNulls()
        .create();

    public boolean exists(Path path) {
        return Files.exists(path);
    }

    public <T> List<T> readList(Path path, Type type) {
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
        }
    }

    public <T> void saveList(Path path, List<T> data, Type type) {
        try {
            String json = GSON.toJson(data, type);
            Files.writeString(path, json, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new IllegalStateException("No se pudo guardar el archivo.", ex);
        }
    }

    public <T> T read(Path path, Type type) {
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
        }
    }

    public <T> void save(Path path, T data, Type type) {
        try {
            String json = GSON.toJson(data, type);
            Files.writeString(path, json, StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new IllegalStateException("No se pudo guardar el archivo.", ex);
        }
    }
}
