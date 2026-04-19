package cr.ac.una.concurrentconcertbookingsystem.network;

public enum RequestType {
    CHECK_USER_EXISTS,
    AUTHENTICATE_OR_REGISTER,
    GET_ZONES,
    GET_ZONE,
    GET_ACTIVE_RESERVATION,
    RESERVE_SEATS,
    CONFIRM_PURCHASE,
    CANCEL_RESERVATION,
    GET_LOGS
}
