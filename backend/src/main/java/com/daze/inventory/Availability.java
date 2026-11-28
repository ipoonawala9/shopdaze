package com.daze.inventory;

/**
 * SQL for "units of this variant anyone can still buy": stock minus open, unexpired holds.
 * Uses the bound parameter {@code :now} (the app clock) rather than the database clock, so
 * hold expiry agrees with the rest of the app and with tests that move time forward.
 */
public final class Availability {

    private Availability() {}

    /**
     * Availability as one shopper sees it for their own bag: their own unpaid checkout holds don't count
     * against them (a new checkout attempt releases them). Binds {@code :now} and {@code :user}.
     */
    public static String forShopper(String variantAlias) {
        return "(" + variantAlias + ".stock - coalesce((select sum(r.qty) from stock_reservations r where r.variant_id = "
                + variantAlias + ".id and r.released_at is null and r.consumed_at is null and r.expires_at > :now"
                + " and r.order_id not in (select o.id from orders o where o.user_id = :user)), 0))";
    }

    public static String of(String variantAlias) {
        return "(" + variantAlias + ".stock - coalesce((select sum(r.qty) from stock_reservations r where r.variant_id = "
                + variantAlias + ".id and r.released_at is null and r.consumed_at is null and r.expires_at > :now), 0))";
    }
}
