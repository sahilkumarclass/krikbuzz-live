package com.sahilkumar.krikbuzz.prediction;

import java.util.Arrays;
import java.util.Optional;

/** Run ranges in ascending order, so distance between ordinals is distance between buckets. */
public enum Bucket {
    LOW("0-5"), MID("6-10"), HIGH("11+");

    public final String label;

    Bucket(String label) {
        this.label = label;
    }

    public static Bucket ofRuns(int runs) {
        return runs <= 5 ? LOW : runs <= 10 ? MID : HIGH;
    }

    public static Optional<Bucket> parse(String label) {
        return Arrays.stream(values()).filter(b -> b.label.equals(label)).findFirst();
    }

    /** 10 for the right bucket, 3 for a neighbour, 0 otherwise. */
    public int pointsFor(Bucket actual) {
        return switch (Math.abs(ordinal() - actual.ordinal())) {
            case 0 -> 10;
            case 1 -> 3;
            default -> 0;
        };
    }
}
