package com.daze.catalog;

import com.daze.catalog.dto.CategoryDto;
import com.daze.catalog.dto.CollectionDto;
import com.daze.catalog.dto.ProductDetail;
import com.daze.catalog.dto.ProductPage;
import com.daze.catalog.dto.Suggestion;
import com.daze.common.NotFoundException;
import java.util.List;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

/** Public catalogue reads, cached in memory (5 min). Admin edits call {@link #evictAll()}. */
@Service
public class CatalogService {

    static final int SUGGEST_LIMIT = 6;

    private final CatalogRepository catalog;
    private final ProductSearchRepository search;
    private final CacheManager caches;

    public CatalogService(CatalogRepository catalog, ProductSearchRepository search, CacheManager caches) {
        this.catalog = catalog;
        this.search = search;
        this.caches = caches;
    }

    @Cacheable("categories")
    public List<CategoryDto> categories() {
        return catalog.categories();
    }

    @Cacheable("collections")
    public List<CollectionDto> collections() {
        return catalog.collections();
    }

    public CollectionDto collection(String slug) {
        return collections().stream().filter(c -> c.slug().equals(slug)).findFirst().orElseThrow(NotFoundException::new);
    }

    @Cacheable("productDetail")
    public ProductDetail product(String slug) {
        return catalog.activeProduct(slug).orElseThrow(NotFoundException::new);
    }

    @Cacheable("productSearch")
    public ProductPage search(ProductQuery query) {
        return search.search(query);
    }

    @Cacheable("suggest")
    public List<Suggestion> suggest(String q) {
        return search.suggest(q, SUGGEST_LIMIT);
    }

    public void evictAll() {
        caches.getCacheNames().forEach(name -> {
            var cache = caches.getCache(name);
            if (cache != null) {
                cache.clear();
            }
        });
    }
}
