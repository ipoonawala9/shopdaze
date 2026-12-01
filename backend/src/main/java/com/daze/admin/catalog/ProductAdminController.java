package com.daze.admin.catalog;

import com.daze.admin.catalog.dto.AdminProductRow;
import com.daze.admin.catalog.dto.AdminProductView;
import com.daze.admin.catalog.dto.CatalogOptions;
import com.daze.admin.catalog.dto.ProductForm;
import com.daze.admin.catalog.dto.StatusChange;
import com.daze.admin.catalog.dto.StockChange;
import com.daze.admin.catalog.dto.VariantView;
import com.daze.common.PageResult;
import com.daze.security.AuthenticatedUser;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
class ProductAdminController {

    private final ProductAdminService products;

    ProductAdminController(ProductAdminService products) {
        this.products = products;
    }

    @GetMapping("/products")
    PageResult<AdminProductRow> list(@RequestParam(required = false) String q, @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page) {
        return products.list(q, status, page);
    }

    @GetMapping("/products/{id}")
    AdminProductView get(@PathVariable UUID id) {
        return products.get(id);
    }

    @PostMapping("/products")
    ResponseEntity<AdminProductView> create(@AuthenticationPrincipal AuthenticatedUser me, @RequestBody ProductForm form) {
        return ResponseEntity.status(HttpStatus.CREATED).body(products.create(me.id(), form));
    }

    @PutMapping("/products/{id}")
    AdminProductView update(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable UUID id, @RequestBody ProductForm form) {
        return products.update(me.id(), id, form);
    }

    @PostMapping("/products/{id}/status")
    AdminProductView setStatus(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable UUID id, @RequestBody StatusChange change) {
        return products.setStatus(me.id(), id, change.status());
    }

    @PutMapping("/variants/{id}/stock")
    VariantView setStock(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable UUID id, @RequestBody StockChange change) {
        return products.setStock(me.id(), id, change.expected(), change.stock());
    }

    @GetMapping("/catalog/options")
    CatalogOptions options() {
        return products.options();
    }
}
