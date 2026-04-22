package cr.ac.una.concurrentconcertbookingsystem.model;

import java.io.Serializable;

/**
 * Usuario basico del sistema.
 * En este proyecto se guarda usuario y contrasena en JSON para simplificar la
 * simulacion academica.
 */
public class User implements Serializable {

    private static final long serialVersionUID = 1L;

    private final String username;
    private final String password;

    public User(String username, String password) {
        this.username = username;
        this.password = password;
    }

    public String getUsername() {
        return username;
    }

    public String getPassword() {
        return password;
    }
}
