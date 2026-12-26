package com.sahilkumar.krikbuzz.websocket;

public enum ConnectionState {
    /** Missed balls are being read from PostgreSQL; live balls are buffered. */
    REPLAYING,
    /** Every ball up to the last one sent has been delivered; live balls go straight out. */
    LIVE,
    CLOSED
}
