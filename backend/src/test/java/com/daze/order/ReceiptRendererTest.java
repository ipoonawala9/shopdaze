package com.daze.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.daze.order.dto.OrderDetail;
import com.daze.settings.BusinessSettings;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

class ReceiptRendererTest {

    private static OrderDetail order() {
        return new OrderDetail("DZ-10001", "PAID", "confirmed", Instant.parse("2026-11-27T10:00:00Z"), Instant.parse("2026-11-27T10:05:00Z"),
                List.of(new OrderDetail.Item(java.util.UUID.randomUUID(), "avocado-set", "Avocado Set", "M", "/products/avocado-set/1.webp", 2, 127400, 254800, null)),
                254800, 9900, 264700, "STANDARD", "Riya", new OrderDetail.Address("Riya Sharma", "9284830809", "12, Rose Villa", "Bandra West",
                "Mumbai", "Maharashtra", "400050"), true, false, "pay_ABC123", null, "SALE");
    }

    @Test
    void containsOrderNumberRupeeAmountsAndNoTaxLine() throws Exception {
        byte[] pdf = new ReceiptRenderer().render(order(), new BusinessSettings("Dazé", null, false, null, null), "riya@example.com");
        String text = new PdfTextExtractor(new PdfReader(pdf)).getTextFromPage(1);
        assertThat(text).contains("DZ-10001", "₹2,647", "₹2,548", "Avocado Set", "receipt", "27 Nov 2026", "Riya", "Mumbai", "pay_ABC123");
        assertThat(text.toLowerCase()).doesNotContain("gst", "tax invoice");
    }

    @Test
    void gstEnabledIsRefused() {
        assertThatThrownBy(() -> new ReceiptRenderer().render(order(), new BusinessSettings("Dazé", null, true, "27ABCDE1234F1Z5", null), "x@y.z"))
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessage("GST invoices arrive with GST registration");
    }
}
