package com.daze.shipment;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TrackingStatusMapperTest {

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            "RT, Returned, RTO",
            "DL, RTO, RTO",
            "UD, RTO In Transit, RTO",
            "CN, Canceled, CANCELLED",
            "UD, Cancelled, CANCELLED",
            "UD, Lost, LOST",
            "DL, Delivered, DELIVERED",
            "UD, Dispatched, OUT_FOR_DELIVERY",
            "UD, Manifested, MANIFESTED",
            "UD, Not Picked, MANIFESTED",
            "UD, Open, MANIFESTED",
            "UD, In Transit, IN_TRANSIT",
            "UD, Pending, IN_TRANSIT",
            "ud, in transit, IN_TRANSIT",
            "PP, Pickup, -",
            "-, -, -"
    })
    void maps(String type, String status, String expected) {
        Optional<ShipmentStatus> got = TrackingStatusMapper.map(type, status);
        if (expected == null) {
            assertThat(got).isEmpty();
        } else {
            assertThat(got).contains(ShipmentStatus.valueOf(expected));
        }
    }
}
