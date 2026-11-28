package com.daze.inventory;

/**
 * SQL for "units of this variant anyone can still buy": stock minus open, unexpired holds.
 * Uses the bound parameter {@code :now} (the app clock) rather than the database clock, so
 * hold expiry agrees with the rest of the app and with tests that move time forward.
 */
public final class Availability {

    private Availability() {}

    public static String of(String variantAlias) {
        return "(" + variantAlias + ".stock - coalesce((select sum(r.qty) from stock_reservations r where r.variant_id = "
                + variantAlias + ".id and r.released_at is null and r.consumed_at is null and r.expires_at > :now), 0))";
    }
}
