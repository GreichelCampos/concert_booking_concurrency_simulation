package cr.ac.una.concurrentconcertbookingsystem.model;

import java.io.Serializable;

/**
 * Registro individual de la bitacora.
 * Se serializa para poder enviarlo por TCP y guardarlo en JSON.
 */
public class LogEntry implements Serializable {

    private static final long serialVersionUID = 1L;

    private String date;
    private String time;
    private String timestamp;
    private String threadName;
    private String client;
    private String operation;
    private String zone;
    private String seatId;
    private Integer row;
    private Integer column;
    private String previousStatus;
    private String newStatus;
    private String result;
    private String message;
    private String action;

    public LogEntry() {
    }

    public LogEntry(String date, String time, String action) {
        this.date = date;
        this.time = time;
        this.action = action;
        this.message = action;
    }

    public LogEntry(String timestamp, String date, String time, String threadName, String client,
            String operation, String zone, String seatId, Integer row, Integer column,
            String previousStatus, String newStatus, String result, String message) {
        this.timestamp = timestamp;
        this.date = date;
        this.time = time;
        this.threadName = threadName;
        this.client = client;
        this.operation = operation;
        this.zone = zone;
        this.seatId = seatId;
        this.row = row;
        this.column = column;
        this.previousStatus = previousStatus;
        this.newStatus = newStatus;
        this.result = result;
        this.message = message;
        this.action = message;
    }

    public String getDate() {
        return date;
    }

    public String getTime() {
        return time;
    }

    public String getAction() {
        if (action != null && !action.isBlank()) {
            return action;
        }
        return message == null ? "" : message;
    }

    public String getTimestamp() {
        if (timestamp != null && !timestamp.isBlank()) {
            return timestamp;
        }
        if (date != null && !date.isBlank() && time != null && !time.isBlank()) {
            return date + " " + time;
        }
        return "";
    }

    public String getThreadName() {
        return threadName == null ? "" : threadName;
    }

    public String getClient() {
        return client == null ? "" : client;
    }

    public String getOperation() {
        return operation == null ? "" : operation;
    }

    public String getZone() {
        return zone == null ? "" : zone;
    }

    public String getSeatId() {
        return seatId == null ? "" : seatId;
    }

    public Integer getRow() {
        return row;
    }

    public Integer getColumn() {
        return column;
    }

    public String getPreviousStatus() {
        return previousStatus == null ? "" : previousStatus;
    }

    public String getNewStatus() {
        return newStatus == null ? "" : newStatus;
    }

    public String getResult() {
        return result == null ? "" : result;
    }

    public String getMessage() {
        if (message != null && !message.isBlank()) {
            return message;
        }
        return action == null ? "" : action;
    }
}
