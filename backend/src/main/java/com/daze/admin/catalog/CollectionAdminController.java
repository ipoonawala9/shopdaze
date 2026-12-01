package com.daze.admin.catalog;

import com.daze.admin.catalog.dto.AdminCollectionView;
import com.daze.admin.catalog.dto.CollectionForm;
import com.daze.security.AuthenticatedUser;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/collections")
class CollectionAdminController {

    private final CollectionAdminService collections;

    CollectionAdminController(CollectionAdminService collections) {
        this.collections = collections;
    }

    @GetMapping
    List<AdminCollectionView> list() {
        return collections.list();
    }

    @PostMapping
    ResponseEntity<AdminCollectionView> create(@AuthenticationPrincipal AuthenticatedUser me, @RequestBody CollectionForm form) {
        return ResponseEntity.status(HttpStatus.CREATED).body(collections.create(me.id(), form));
    }

    @PutMapping("/{id}")
    AdminCollectionView update(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable UUID id, @RequestBody CollectionForm form) {
        return collections.update(me.id(), id, form);
    }

    @DeleteMapping("/{id}")
    ResponseEntity<Void> delete(@AuthenticationPrincipal AuthenticatedUser me, @PathVariable UUID id) {
        collections.delete(me.id(), id);
        return ResponseEntity.noContent().build();
    }
}
