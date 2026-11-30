package com.daze.shipment;

import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.stereotype.Component;

/**
 * "Might any shipment still be moving?" Lets the tracking poll skip the database when nothing is with
 * Delhivery, so an idle shop lets the free-tier database sleep. Starts true after a restart.
 */
@Component
public class ActiveShipmentsFlag {

    private final AtomicBoolean active = new AtomicBoolean(true);

    public void markActive() {
        active.set(true);
    }

    public boolean isActive() {
        return active.get();
    }

    public void clear() {
        active.set(false);
    }
}
