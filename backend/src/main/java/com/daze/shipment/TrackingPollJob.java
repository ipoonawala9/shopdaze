package com.daze.shipment;

import com.daze.shipping.DelhiveryClient;
import com.daze.shipping.DelhiveryProperties;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Asks Delhivery about every shipment still moving, every 2 hours. Skips the database entirely when
 * nothing is with Delhivery, so an idle shop lets the free-tier database sleep.
 */
@Component
public class TrackingPollJob {

    public enum Result { RAN, SKIPPED }

    private static final Logger log = LoggerFactory.getLogger(TrackingPollJob.class);
    private static final int BATCH = 25;

    private final JdbcClient jdbc;
    private final DelhiveryClient delhivery;
    private final ShipmentTracker tracker;
    private final ActiveShipmentsFlag flag;
    private final DelhiveryProperties props;

    public TrackingPollJob(JdbcClient jdbc, DelhiveryClient delhivery, ShipmentTracker tracker, ActiveShipmentsFlag flag,
            DelhiveryProperties props) {
        this.jdbc = jdbc;
        this.delhivery = delhivery;
        this.tracker = tracker;
        this.flag = flag;
        this.props = props;
    }

    @Scheduled(fixedDelay = 7_200_000, initialDelay = 300_000)
    public Result run() {
        if (!props.configured() || !flag.isActive()) {
            return Result.SKIPPED;
        }
        List<String> waybills = jdbc.sql("""
                        select waybill from shipments
                        where status in ('MANIFESTED', 'IN_TRANSIT', 'OUT_FOR_DELIVERY') and waybill is not null
                        order by waybill""")
                .query(String.class).list();
        int updated = 0;
        for (int i = 0; i < waybills.size(); i += BATCH) {
            List<String> batch = waybills.subList(i, Math.min(i + BATCH, waybills.size()));
            try {
                for (var snap : delhivery.track(batch)) {
                    if (tracker.apply(snap)) updated++;
                }
            } catch (RuntimeException e) {
                log.warn("tracking poll batch failed: {}", e.getClass().getSimpleName());
            }
        }
        if (updated > 0) {
            log.info("tracking poll updated {} shipment(s)", updated);
        }
        boolean stillActive = jdbc.sql("select exists (select 1 from shipments where status in ('MANIFESTED', 'IN_TRANSIT', 'OUT_FOR_DELIVERY'))")
                .query(Boolean.class).single();
        if (!stillActive) {
            flag.clear();
        }
        return Result.RAN;
    }
}
