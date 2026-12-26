package com.sahilkumar.krikbuzz.cricket;

/** Strategy for choosing what happens next; tests script it, production draws weighted random outcomes. */
@FunctionalInterface
public interface DeliveryGenerator {

    DeliveryOutcome next();
}
