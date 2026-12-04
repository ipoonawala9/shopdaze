package com.daze.catalog;

import com.daze.catalog.dto.CategoryDto;
import com.daze.catalog.dto.CollectionDto;
import com.daze.catalog.dto.ProductDetail;
import com.daze.catalog.dto.ProductPage;
import java.util.List;
import java.util.Set;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
class CatalogController {

    private final CatalogService catalog;

    CatalogController(CatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/categories")
    List<CategoryDto> categories() {
        return catalog.categories();
    }

    @GetMapping("/collections")
    List<CollectionDto> collections() {
        return catalog.collections();
    }

    @GetMapping("/collections/{slug}")
    CollectionDto collection(@PathVariable String slug) {
        return catalog.collection(slug);
    }

    @GetMapping("/products")
    ProductPage products(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String collection,
            @RequestParam(required = false) Set<String> sizes,
            @RequestParam(required = false) Set<String> colours,
            @RequestParam(required = false) Long minPrice,
            @RequestParam(required = false) Long maxPrice,
            @RequestParam(required = false) Boolean onSale,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + ProductQuery.DEFAULT_PAGE_SIZE) int pageSize,
            @RequestParam(required = false) List<String> slugs) {
        if (slugs != null) {
            return catalog.bySlugs(slugs);
        }
        return catalog.search(new ProductQuery(q, category, collection, sizes, colours, minPrice, maxPrice, onSale,
                ProductSort.fromParam(sort), page, pageSize));
    }

    @GetMapping("/products/{slug}")
    ProductDetail product(@PathVariable String slug) {
        return catalog.product(slug);
    }
}
