/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/javafx/FXMLController.java to edit this template
 */
package cr.ac.una.concurrentconcertbookingsystem.controller;

import java.net.URL;
import java.util.ResourceBundle;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;

/**
 * FXML Controller class
 *
 * @author Massi
 */
public class ReservationController implements Initializable {

    @FXML
    private Label userLabel;
    @FXML
    private Label eventStatusLabel;
    @FXML
    private ComboBox<?> zoneComboBox;
    @FXML
    private TextField selectedSeatsField;
    @FXML
    private Label reservationStatusLabel;
    @FXML
    private Button selectSeatsButton;
    @FXML
    private Button reserveButton;
    @FXML
    private Button buyButton;
    @FXML
    private Button cancelReservationButton;
    @FXML
    private Button backButton;
    @FXML
    private Label systemMessageLabel;

    /**
     * Initializes the controller class.
     */
    @Override
    public void initialize(URL url, ResourceBundle rb) {
        // TODO
    }    

    @FXML
    private void handleSelectSeats(ActionEvent event) {
    }

    @FXML
    private void handleReserve(ActionEvent event) {
    }

    @FXML
    private void handleBuy(ActionEvent event) {
    }

    @FXML
    private void handleCancelReservation(ActionEvent event) {
    }

    @FXML
    private void handleBack(ActionEvent event) {
    }
    
}
