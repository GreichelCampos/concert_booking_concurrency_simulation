package cr.ac.una.concurrentconcertbookingsystem.service;

import cr.ac.una.concurrentconcertbookingsystem.model.User;

/**
 * Resultado interno del proceso de autenticacion o registro.
 */
public class AuthResult {

    private final boolean successful;
    private final String message;
    private final boolean newlyRegistered;
    private final User user;

    public AuthResult(boolean successful, String message, boolean newlyRegistered, User user) {
        this.successful = successful;
        this.message = message;
        this.newlyRegistered = newlyRegistered;
        this.user = user;
    }

    public static AuthResult success(String message, boolean newlyRegistered, User user) {
        return new AuthResult(true, message, newlyRegistered, user);
    }

    public static AuthResult failure(String message) {
        return new AuthResult(false, message, false, null);
    }

    public boolean successful() {
        return successful;
    }

    public String message() {
        return message;
    }

    public boolean newlyRegistered() {
        return newlyRegistered;
    }

    public User user() {
        return user;
    }
}
