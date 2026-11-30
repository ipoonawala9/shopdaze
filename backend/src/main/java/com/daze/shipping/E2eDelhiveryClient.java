package com.daze.shipping;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import org.openpdf.text.Document;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** End-to-end tests only (profile "e2e"): stands in for Delhivery so browser tests never call the real API. */
@Profile("e2e")
@Primary
@Component
public class E2eDelhiveryClient implements DelhiveryClient {

    @Override
    public Optional<Serviceability> serviceability(String pincode) {
        return Optional.of(new Serviceability(true, false));
    }

    @Override
    public long chargesPaise(ShippingMethod method, String originPincode, String destPincode, int weightGrams) {
        return method == ShippingMethod.EXPRESS ? 18000 : 9000;
    }

    @Override
    public String createShipment(ShipmentRequest req) {
        return "E2E" + String.format("%010d", ThreadLocalRandom.current().nextLong(10_000_000_000L));
    }

    @Override
    public byte[] label(String waybill) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A6);
        PdfWriter.getInstance(doc, out);
        doc.open();
        doc.add(new Paragraph("e2e label " + waybill));
        doc.close();
        return out.toByteArray();
    }

    @Override
    public String requestPickup(String pickupLocation, LocalDate date, LocalTime time, int expectedCount) {
        return "PU-E2E";
    }

    @Override
    public List<TrackingSnapshot> track(List<String> waybills) {
        return List.of();
    }
}
