package com.sahilkumar.krikbuzz.cricket;

public enum WicketType {
    BOWLED, CAUGHT, LBW, STUMPED, RUN_OUT;

    public boolean creditedToBowler() {
        return this != RUN_OUT;
    }
}
