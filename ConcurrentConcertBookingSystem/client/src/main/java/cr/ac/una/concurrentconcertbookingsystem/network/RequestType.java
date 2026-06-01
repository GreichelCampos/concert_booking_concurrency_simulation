package cr.ac.una.concurrentconcertbookingsystem.network;

/**
 * Operaciones que el cliente puede solicitar al servidor TCP.
 */
public enum RequestType {
    CHECK_USER_EXISTS,
    AUTHENTICATE_OR_REGISTER,
    GET_ZONE_SUMMARIES,
    GET_ZONES,
    GET_ZONE,
    GET_ACTIVE_RESERVATION,
    TOGGLE_SEAT,
    RESERVE_SEATS,
    CONFIRM_PURCHASE,
    CANCEL_RESERVATION,
    RELEASE_ACTIVE_RESERVATION_ON_EXIT,
    GET_LOGS
}
