package cr.ac.una.concurrentconcertbookingsystem.model;

public class LogEntry {

    private String date;
    private String time;
    private String action;

    public LogEntry() {
    }

    public LogEntry(String date, String time, String action) {
        this.date = date;
        this.time = time;
        this.action = action;
    }

    public String getDate() {
        return date;
    }

    public String getTime() {
        return time;
    }

    public String getAction() {
        return action;
    }
}
