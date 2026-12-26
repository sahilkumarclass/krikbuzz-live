package com.sahilkumar.krikbuzz.cricket;

/** Rejects combinations the engine deliberately does not model (see docs/LLD.md, "Supported outcomes"). */
public final class DeliveryValidator {

    private DeliveryValidator() {
    }

    public static void validate(DeliveryOutcome o) {
        require(o.batRuns() >= 0 && o.batRuns() <= 6 && o.batRuns() != 5, "bat runs must be 0-4 or 6");
        require(o.extraRuns() >= 0, "extra runs cannot be negative");
        if (o.extraType() == null) {
            require(o.extraRuns() == 0, "extra runs need an extra type");
        } else {
            require(o.extraRuns() >= 1 && o.extraRuns() <= 5, "extras must be 1-5");
            require(o.extraType() != ExtraType.NO_BALL || o.extraRuns() == 1, "a no-ball carries only its penalty run");
            require(o.extraType() == ExtraType.NO_BALL || o.batRuns() == 0, "only a no-ball can also score off the bat");
            require(!o.extraType().isLegal() || o.extraRuns() <= 4, "byes and leg byes are 1-4");
        }
        if (o.isWicket()) {
            require(o.extraType() == null && o.totalRuns() == 0, "wickets are modelled only on legal scoreless balls");
        }
    }

    private static void require(boolean ok, String message) {
        if (!ok) {
            throw new IllegalArgumentException("Impossible delivery: " + message);
        }
    }
}
