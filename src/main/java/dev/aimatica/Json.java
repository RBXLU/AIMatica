package dev.aimatica;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Supplier;

public final class Json {
    public static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public static <T> T load(Path path, Class<T> type, Supplier<T> fallback) {
        try {
            if (Files.exists(path)) {
                T value = GSON.fromJson(Files.readString(path), type);
                if (value != null) return value;
            }
        } catch (Exception e) {
            AIMatica.LOG.warn("Failed to read {}", path, e);
        }
        T value = fallback.get();
        save(path, value);
        return value;
    }

    public static void save(Path path, Object value) {
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(value));
        } catch (IOException e) {
            AIMatica.LOG.warn("Failed to write {}", path, e);
        }
    }
}
