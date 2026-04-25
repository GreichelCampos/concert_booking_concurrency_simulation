package cr.ac.una.concurrentconcertbookingsystem.service;

import com.google.gson.reflect.TypeToken;
import cr.ac.una.concurrentconcertbookingsystem.model.User;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * Servicio de archivo para usuarios.
 * Se encarga de mantener usuarios.json disponible y de guardar nuevos registros.
 */
public class UserFileService {

    private static final Path USERS_FILE = AppDataPaths.dataFile("usuarios.json");
    private static final Type USER_LIST_TYPE = new TypeToken<List<User>>() {
    }.getType();
    private final File file = new File();

    public UserFileService() {
        ensureFileExists();
    }

    public Optional<User> findByUsername(String username) {
        return readUsers().stream()
                .filter(user -> user.getUsername().equalsIgnoreCase(username))
                .findFirst();
    }

    public User registerUser(String username, String password) {
        List<User> users = readUsers();
        User user = new User(username, password);
        users.add(user);
        writeUsers(users);
        return user;
    }

    private void ensureFileExists() {
        try {
            Files.createDirectories(USERS_FILE.getParent());
        } catch (java.io.IOException ex) {
            throw new IllegalStateException("No se pudo preparar el archivo de usuarios.", ex);
        }

        if (!file.exists(USERS_FILE)) {
            file.saveList(USERS_FILE, List.of(), USER_LIST_TYPE);
        }
    }

    private List<User> readUsers() {
        ensureFileExists();
        return file.readList(USERS_FILE, USER_LIST_TYPE);
    }

    private void writeUsers(List<User> users) {
        file.saveList(USERS_FILE, users, USER_LIST_TYPE);
    }
}
