module cr.ac.una.concurrentconcertbookingsystem {
    requires com.google.gson;
    requires javafx.controls;
    requires javafx.fxml;
    requires MaterialFX;

    opens cr.ac.una.concurrentconcertbookingsystem.controller to javafx.fxml;
    opens cr.ac.una.concurrentconcertbookingsystem.model to com.google.gson, javafx.base;

    exports cr.ac.una.concurrentconcertbookingsystem;
    exports cr.ac.una.concurrentconcertbookingsystem.model;
    exports cr.ac.una.concurrentconcertbookingsystem.network;
    exports cr.ac.una.concurrentconcertbookingsystem.service;
    exports cr.ac.una.concurrentconcertbookingsystem.simulation;
    exports cr.ac.una.concurrentconcertbookingsystem.util;
}
