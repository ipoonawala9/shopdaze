package com.daze.order;

import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.stereotype.Component;

/**
 * "Might there be unpaid orders to expire?" Lets the expiry job skip its query when nothing is
 * pending, so an idle shop doesn't keep the free-tier database awake. Starts true after a restart.
 */
@Component
public class OrderExpiryFlag {

    private final AtomicBoolean pending = new AtomicBoolean(true);

    public void markPending() {
        pending.set(true);
    }

    public boolean isPending() {
        return pending.get();
    }

    public void clear() {
        pending.set(false);
    }
}
