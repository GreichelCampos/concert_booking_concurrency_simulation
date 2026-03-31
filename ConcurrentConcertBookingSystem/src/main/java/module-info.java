module cr.ac.una.concurrentconcertbookingsystem {
    requires javafx.controls;
    requires javafx.fxml;

    opens cr.ac.una.concurrentconcertbookingsystem to javafx.fxml;
    exports cr.ac.una.concurrentconcertbookingsystem;
}
