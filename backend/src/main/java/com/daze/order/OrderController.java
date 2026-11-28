package com.daze.order;

import com.daze.common.NotFoundException;
import com.daze.order.dto.OrderDetail;
import com.daze.order.dto.OrderSummary;
import com.daze.security.AuthenticatedUser;
import com.daze.settings.SettingsService;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/account/orders")
class OrderController {

    private final OrderQueryService orders;
    private final ReceiptRenderer receipts;
    private final SettingsService settings;

    OrderController(OrderQueryService orders, ReceiptRenderer receipts, SettingsService settings) {
        this.orders = orders;
        this.receipts = receipts;
        this.settings = settings;
    }

    @GetMapping
    List<OrderSummary> list(@AuthenticationPrincipal AuthenticatedUser me) {
        return orders.list(me.id());
    }

    @GetMapping("/{number}")
    OrderDetail detail(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable String number) {
        return orders.detail(me.id(), number);
    }

    @GetMapping("/{number}/receipt.pdf")
    ResponseEntity<byte[]> receipt(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable String number) {
        OrderDetail order = orders.detail(me.id(), number);
        if (!order.receiptAvailable()) {
            throw new NotFoundException();
        }
        byte[] pdf = receipts.render(order, settings.business(), orders.contactEmail(me.id(), number));
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("daze-receipt-" + order.number() + ".pdf").build().toString())
                .cacheControl(CacheControl.noStore().cachePrivate())
                .body(pdf);
    }
}
