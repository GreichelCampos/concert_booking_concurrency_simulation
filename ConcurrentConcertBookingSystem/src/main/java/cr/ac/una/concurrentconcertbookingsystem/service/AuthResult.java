package cr.ac.una.concurrentconcertbookingsystem.service;

import cr.ac.una.concurrentconcertbookingsystem.model.User;

public record AuthResult(boolean successful, String message, boolean newlyRegistered, User user) {

    public static AuthResult success(String message, boolean newlyRegistered, User user) {
        return new AuthResult(true, message, newlyRegistered, user);
    }

    public static AuthResult failure(String message) {
        return new AuthResult(false, message, false, null);
    }
}
