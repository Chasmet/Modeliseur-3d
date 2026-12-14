package com.chasmet.modeliseur3d.billing;

/** Pure local policy for reconciling fresh Play Billing queries. No network or purchase I/O. */
final class PurchaseReconciliation {
    enum Outcome {
        ERROR, CONFIRMED, PENDING, INVALID, ABSENT;

        boolean ownedAfter(boolean previous) {
            return this == ERROR ? previous : this == CONFIRMED;
        }
        boolean pendingAfter(boolean previous) {
            return this == ERROR ? previous : this == PENDING;
        }
        boolean mustClearReceipt() {
            return this == PENDING || this == INVALID || this == ABSENT;
        }
    }
    private long newestRequest;

    /** Accessed on Android's main thread. A response to an older query must not undo new state. */
    long begin() { return ++newestRequest; }
    boolean accepts(long generation) { return generation == newestRequest && generation > 0; }

    static Outcome evaluate(boolean validQuery, boolean confirmed, boolean pending, boolean invalid) {
        if (!validQuery) return Outcome.ERROR;
        if (confirmed) return Outcome.CONFIRMED;
        if (pending) return Outcome.PENDING;
        if (invalid) return Outcome.INVALID;
        return Outcome.ABSENT;
    }
}
