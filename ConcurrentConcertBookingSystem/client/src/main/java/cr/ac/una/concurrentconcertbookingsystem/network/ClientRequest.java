package cr.ac.una.concurrentconcertbookingsystem.network;

import java.io.Serializable;
import java.util.HashMap;
import java.util.Map;

/**
 * Mensaje enviado por el cliente TCP al servidor.
 * Incluye el tipo de operacion y un mapa simple con los datos necesarios.
 */
public class ClientRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    private RequestType type;
    private Map<String, Object> payload;

    public ClientRequest() {
        this.payload = new HashMap<>();
    }

    public ClientRequest(RequestType type) {
        this();
        this.type = type;
    }

    public ClientRequest add(String key, Object value) {
        payload.put(key, value);
        return this;
    }

    public RequestType getType() {
        return type;
    }

    public void setType(RequestType type) {
        this.type = type;
    }

    public Object get(String key) {
        return payload.get(key);
    }

    public String getString(String key) {
        Object value = payload.get(key);
        return value == null ? null : value.toString();
    }

    @SuppressWarnings("unchecked")
    public <T> T getAs(String key, Class<T> type) {
        Object value = payload.get(key);
        if (value == null) {
            return null;
        }
        if (!type.isInstance(value)) {
            throw new IllegalArgumentException("El valor de " + key + " no corresponde al tipo esperado.");
        }
        return (T) value;
    }

    public Map<String, Object> getPayload() {
        return payload;
    }

    public void setPayload(Map<String, Object> payload) {
        this.payload = payload == null ? new HashMap<>() : new HashMap<>(payload);
    }
}
