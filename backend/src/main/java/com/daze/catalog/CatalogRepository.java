package com.daze.catalog;

import com.daze.catalog.dto.CategoryDto;
import com.daze.catalog.dto.CollectionDto;
import com.daze.catalog.dto.ProductCard;
import com.daze.catalog.dto.ProductDetail;
import com.daze.catalog.dto.ProductDetail.CategoryRef;
import com.daze.catalog.dto.ProductDetail.ImageDto;
import com.daze.catalog.dto.ProductDetail.SizeDto;
import com.daze.inventory.Availability;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Read-side queries for categories, collections and product detail. */
@Repository
public class CatalogRepository {

    private final JdbcClient jdbc;
    private final java.time.Clock clock;

    public CatalogRepository(JdbcClient jdbc, java.time.Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public List<CategoryDto> categories() {
        return jdbc.sql("""
                        select c.slug, c.name, c.image_url,
                               (select count(*) from products p where p.category_id = c.id and p.status = 'ACTIVE') as n
                        from categories c order by c.sort_order, c.slug""")
                .query((rs, i) -> new CategoryDto(rs.getString("slug"), rs.getString("name"), rs.getString("image_url"), rs.getLong("n")))
                .list();
    }

    /** LIVE and COMING_SOON collections in sort order; HIDDEN ones are never shown. */
    public List<CollectionDto> collections() {
        return jdbc.sql("""
                        select slug, name, description, banner_url, is_new, discount_percent, state, teaser
                        from collections where state in ('LIVE', 'COMING_SOON') order by sort_order, slug""")
                .query((rs, i) -> new CollectionDto(rs.getString("slug"), rs.getString("name"), rs.getString("description"),
                        rs.getString("banner_url"), rs.getBoolean("is_new"), rs.getObject("discount_percent", Integer.class),
                        rs.getString("state"), rs.getString("teaser")))
                .list();
    }

    public Optional<ProductDetail> activeProduct(String slug) {
        record Row(UUID id, String slug, String name, String nickname, String colourLabel, long mrp, long sale,
                String description, String fabricCare, String sizeFit, String categorySlug, String categoryName) {}

        Optional<Row> row = jdbc.sql("select p.id, p.slug, p.name, p.nickname, p.colour_label, p.mrp_paise, "
                        + PriceRules.PRICE + " as price_paise, p.description, p.fabric_care, p.size_fit,"
                        + " c.slug as category_slug, c.name as category_name"
                        + " from products p join categories c on c.id = p.category_id" + PriceRules.JOIN
                        + "where p.slug = :slug and p.status = 'ACTIVE'")
                .param("slug", slug)
                .query((rs, i) -> new Row(rs.getObject("id", UUID.class), rs.getString("slug"), rs.getString("name"),
                        rs.getString("nickname"), rs.getString("colour_label"), rs.getLong("mrp_paise"),
                        rs.getLong("price_paise"), rs.getString("description"), rs.getString("fabric_care"),
                        rs.getString("size_fit"), rs.getString("category_slug"), rs.getString("category_name")))
                .optional();

        return row.map(r -> {
            List<ImageDto> images = jdbc.sql("select url, alt, kind, poster_url from product_images where product_id = :id order by sort_order, id")
                    .param("id", r.id()).query((rs, i) -> new ImageDto(rs.getString("url"), rs.getString("alt"), rs.getString("kind"), rs.getString("poster_url"))).list();
            List<SizeDto> sizes = jdbc.sql("""
                            select v.size, """ + Availability.of("v") + """
                             > 0 as in_stock from product_variants v
                            where v.product_id = :id order by array_position(array['XS','S','M','L'], v.size)""")
                    .param("id", r.id()).param("now", java.sql.Timestamp.from(clock.instant())).query((rs, i) -> new SizeDto(rs.getString("size"), rs.getBoolean("in_stock"))).list();
            boolean soldOut = sizes.stream().noneMatch(SizeDto::inStock);
            List<ImageDto> photos = images.stream().filter(m -> "IMAGE".equals(m.kind())).toList();
            String image = photos.isEmpty() ? null : photos.get(0).url();
            String hover = photos.size() < 2 ? null : photos.get(1).url();
            return new ProductDetail(r.slug(), r.name(), r.nickname(), r.colourLabel(), r.mrp(), r.sale(),
                    ProductCard.discountPercent(r.mrp(), r.sale()), image, hover, soldOut, r.description(),
                    r.fabricCare(), r.sizeFit(), new CategoryRef(r.categorySlug(), r.categoryName()), images, sizes);
        });
    }
}
