package com.sahilkumar.krikbuzz.cricket;

public enum ExtraType {
    WIDE, NO_BALL, BYE, LEG_BYE;

    /** Wides and no-balls must be re-bowled. */
    public boolean isLegal() {
        return this == BYE || this == LEG_BYE;
    }

    public boolean chargedToBowler() {
        return !isLegal();
    }
}
