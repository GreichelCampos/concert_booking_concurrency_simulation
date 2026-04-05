/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package cr.ac.una.concurrentconcertbookingsystem.model;

/**
 *
 * @author USUARIO UNA PZ
 */

public enum ReservationStatus {
    ACTIVE,      // Reserva activa (todavía no comprada)
    PURCHASED,   // Ya fue comprada
    CANCELLED,   // Cancelada por el usuario
    EXPIRED      // Expiró 
}