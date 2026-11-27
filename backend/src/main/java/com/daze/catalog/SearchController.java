package com.daze.catalog;

import com.daze.catalog.dto.Suggestion;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class SearchController {

    private final CatalogService catalog;

    SearchController(CatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/api/search/suggest")
    List<Suggestion> suggest(@RequestParam(defaultValue = "") String q) {
        return catalog.suggest(q);
    }
}
