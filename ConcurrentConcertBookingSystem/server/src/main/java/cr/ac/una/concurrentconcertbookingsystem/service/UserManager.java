package cr.ac.una.concurrentconcertbookingsystem.service;

import cr.ac.una.concurrentconcertbookingsystem.model.User;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Administra usuarios desde el archivo JSON.
 * El registro y el login se protegen con un lock de escritura para que dos
 * clientes no creen el mismo usuario al mismo tiempo.
 */
public class UserManager {

    private static final class Holder {

        private static final UserManager INSTANCE = new UserManager(new UserFileService(), ConcurrentLog.getInstance());
    }

    private final UserFileService userFileService;
    private final ConcurrentLog concurrentLog;
    private final ReentrantReadWriteLock userLock = new ReentrantReadWriteLock(true);

    public static UserManager getInstance() {
        return Holder.INSTANCE;
    }

    public UserManager(UserFileService userFileService, ConcurrentLog concurrentLog) {
        this.userFileService = userFileService;
        this.concurrentLog = concurrentLog == null ? ConcurrentLog.inMemory() : concurrentLog;
    }

    public boolean exists(String username) {
        if (username == null || username.isBlank()) {
            return false;
        }

        ReentrantReadWriteLock.ReadLock readLock = userLock.readLock();
        readLock.lock();
        try {
            return userFileService.findByUsername(username.trim()).isPresent();
        } finally {
            readLock.unlock();
        }
    }

    public AuthResult authenticateOrRegister(String username, String password) {
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            return AuthResult.failure("Debe ingresar usuario y contraseña.");
        }

        String normalizedUsername = username.trim();
        String normalizedPassword = password.trim();

        // Se usa escritura porque puede terminar registrando un usuario nuevo.
        ReentrantReadWriteLock.WriteLock writeLock = userLock.writeLock();
        writeLock.lock();
        try {
            Optional<User> existingUser = userFileService.findByUsername(normalizedUsername);

            if (existingUser.isPresent()) {
                if (!existingUser.get().getPassword().equals(normalizedPassword)) {
                    concurrentLog.append("Intento fallido de inicio de sesión para el usuario " + normalizedUsername + ".");
                    return AuthResult.failure("La contraseña no coincide con el usuario ingresado.");
                }

                concurrentLog.append("El usuario " + normalizedUsername + " ingresó al sistema.");
                return AuthResult.success("Inicio de sesión exitoso.", false, existingUser.get());
            }

            User newUser = userFileService.registerUser(normalizedUsername, normalizedPassword);
            concurrentLog.append("Se registró un nuevo usuario: " + normalizedUsername + ".");
            concurrentLog.append("El usuario " + normalizedUsername + " ingresó al sistema.");
            return AuthResult.success("Usuario registrado correctamente.", true, newUser);
        } catch (RuntimeException ex) {
            concurrentLog.append("Ocurrió un error en el acceso al sistema: " + ex.getMessage());
            return AuthResult.failure(ex.getMessage());
        } finally {
            writeLock.unlock();
        }
    }
}
