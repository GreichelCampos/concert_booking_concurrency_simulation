package cr.ac.una.concurrentconcertbookingsystem.util;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Contexto compartido de la aplicacion.
 * Sirve para pasar datos pequenos entre pantallas, como el usuario actual.
 */
public class AppContext {

    private static AppContext INSTANCE = null;
    private static final Map<String, Object> context = new ConcurrentHashMap<>();

    private AppContext() {
    }

    private static void createInstance() {
        if (INSTANCE == null) {
            synchronized (AppContext.class) {
                if (INSTANCE == null) {
                    INSTANCE = new AppContext();
                }
            }
        }
    }

    public static AppContext getInstance() {
        if (INSTANCE == null) {
            createInstance();
        }
        return INSTANCE;
    }

    @SuppressWarnings("unused")
    private void cargarPropiedades() {
        try {
            FileInputStream configFile;
            configFile = new FileInputStream("config/properties.ini");
            Properties appProperties = new Properties();
            appProperties.load(configFile);
            configFile.close();
        } catch (IOException io) {
            System.out.println("Archivo de configuracion no encontrado.");
        }
    }

    @Override
    public Object clone() throws CloneNotSupportedException {
        throw new CloneNotSupportedException();
    }

    public Object get(String parameter) {
        return context.get(parameter);
    }

    public void set(String nombre, Object valor) {
        context.put(nombre, valor);
    }

    public void delete(String parameter) {
        context.remove(parameter);
    }
}
