package com.pocketiq.enums;

/**
 * How sure the detector is that a bill is real and still running.
 * HIGH: seen 3 or more times at a steady amount. MEDIUM: seen twice, or the amount varies.
 * LOW: it has not appeared for more than one full period, so it may have stopped.
 */
public enum BillConfidence {
    HIGH,
    MEDIUM,
    LOW
}
