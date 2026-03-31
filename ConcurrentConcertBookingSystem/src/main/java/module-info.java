module cr.ac.una.concurrentconcertbookingsystem {
    requires javafx.controls;
    requires javafx.fxml;
    requires java.base;

    opens cr.ac.una.concurrentconcertbookingsystem to javafx.fxml;
    exports cr.ac.una.concurrentconcertbookingsystem;
    requires MaterialFX;
}
