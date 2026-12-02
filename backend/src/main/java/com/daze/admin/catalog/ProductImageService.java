package com.daze.admin.catalog;

import com.daze.admin.catalog.dto.ImageView;
import com.daze.audit.AuditService;
import com.daze.common.BadRequestException;
import com.daze.common.ConflictException;
import com.daze.common.NotFoundException;
import com.daze.media.CloudinaryClient;
import com.daze.media.MediaKind;
import com.daze.media.MediaService;
import com.daze.media.UploadedImage;
import com.daze.media.VerifiedMedia;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Product photos. Each write and its audit row commit together; the catalogue cache and the storefront are told after
 * the commit, and a deleted photo is removed from Cloudinary after that, never inside the transaction, and only when
 * nothing else shows it: past orders keep the photo they were bought with.
 */
@Service
public class ProductImageService {

    static final int MAX_IMAGES = 12;
    static final int MAX_VIDEOS = 3;
    static final String REORDER_STALE = "refresh and try reordering again";
    static final String LAST_PHOTO = "a published product needs at least one photo";
    private static final String NOT_FOUND = "product not found";

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final AuditService audit;
    private final MediaService media;
    private final CloudinaryClient cloudinary;
    private final ProductAdminService products;

    ProductImageService(JdbcClient jdbc, TransactionTemplate tx, AuditService audit, MediaService media, CloudinaryClient cloudinary,
            ProductAdminService products) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.audit = audit;
        this.media = media;
        this.cloudinary = cloudinary;
        this.products = products;
    }

    /** Reads a requested kind; blank means IMAGE. */
    public static MediaKind kind(String requested) {
        if (requested == null || requested.isBlank()) {
            return MediaKind.IMAGE;
        }
        try {
            return MediaKind.valueOf(requested.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("kind must be IMAGE or VIDEO");
        }
    }

    public List<ImageView> add(UUID actor, UUID productId, UploadedImage image, String alt, String requestedKind) {
        MediaKind kind = kind(requestedKind);
        FormErrors.Collector errors = new FormErrors.Collector();
        String cleanAlt = Fields.line(errors, "alt", alt, 1, 200);
        errors.throwIfAny();
        VerifiedMedia verified = media.verify(image, MediaService.PRODUCTS_FOLDER, kind);
        List<ImageView> views = tx.execute(status -> {
            lock(productId);
            long count = jdbc.sql("select count(*) from product_images where product_id = :p").param("p", productId).query(Long.class).single();
            if (count >= MAX_IMAGES) {
                throw new ConflictException("a product can have at most " + MAX_IMAGES + " photos and videos");
            }
            if (kind == MediaKind.VIDEO) {
                long videos = jdbc.sql("select count(*) from product_images where product_id = :p and kind = 'VIDEO'").param("p", productId)
                        .query(Long.class).single();
                if (videos >= MAX_VIDEOS) {
                    throw new ConflictException("a product can have up to " + MAX_VIDEOS + " videos");
                }
            }
            boolean duplicate = jdbc.sql("select exists (select 1 from product_images where product_id = :p and cloudinary_public_id = :id)")
                    .param("p", productId).param("id", image.publicId()).query(Boolean.class).single();
            if (duplicate) {
                throw new ConflictException("that photo is already on this product");
            }
            UUID id = jdbc.sql("""
                            insert into product_images (product_id, url, cloudinary_public_id, alt, sort_order, kind, poster_url)
                            values (:p, :url, :pid, :alt, coalesce((select max(sort_order) + 1 from product_images where product_id = :p), 0),
                              :kind, :poster)
                            returning id""")
                    .param("p", productId).param("url", verified.url()).param("kind", kind.name()).param("poster", verified.posterUrl()).param("pid", image.publicId()).param("alt", cleanAlt)
                    .query(UUID.class).single();
            Map<String, Object> after = new LinkedHashMap<>();
            after.put("imageId", id);
            after.put("publicId", image.publicId());
            after.put("kind", kind.name());
            after.put("alt", cleanAlt);
            audit.record(actor, AuditService.Actions.IMAGE_ADDED, "product", productId.toString(), null, after);
            return images(productId);
        });
        products.published();
        return views;
    }

    public List<ImageView> setAlt(UUID actor, UUID productId, UUID imageId, String alt) {
        FormErrors.Collector errors = new FormErrors.Collector();
        String cleanAlt = Fields.line(errors, "alt", alt, 1, 200);
        errors.throwIfAny();
        List<ImageView> views = tx.execute(status -> {
            lock(productId);
            String before = jdbc.sql("select alt from product_images where id = :i and product_id = :p").param("i", imageId).param("p", productId)
                    .query(String.class).optional().orElseThrow(() -> new NotFoundException("photo not found"));
            jdbc.sql("update product_images set alt = :alt where id = :i").param("alt", cleanAlt).param("i", imageId).update();
            audit.record(actor, AuditService.Actions.IMAGE_UPDATED, "product", productId.toString(),
                    Map.of("imageId", imageId, "alt", before), Map.of("imageId", imageId, "alt", cleanAlt));
            return images(productId);
        });
        products.published();
        return views;
    }

    public List<ImageView> reorder(UUID actor, UUID productId, List<UUID> imageIds) {
        List<ImageView> views = tx.execute(status -> {
            lock(productId);
            List<UUID> current = images(productId).stream().map(ImageView::id).toList();
            if (imageIds == null || imageIds.size() != current.size() || new HashSet<>(imageIds).size() != imageIds.size()
                    || !new HashSet<>(current).equals(new HashSet<>(imageIds))) {
                throw new BadRequestException(REORDER_STALE);
            }
            for (int i = 0; i < imageIds.size(); i++) {
                jdbc.sql("update product_images set sort_order = :o where id = :i and product_id = :p")
                        .param("o", i).param("i", imageIds.get(i)).param("p", productId).update();
            }
            audit.record(actor, AuditService.Actions.IMAGES_REORDERED, "product", productId.toString(),
                    Map.of("imageIds", current), Map.of("imageIds", imageIds));
            return images(productId);
        });
        products.published();
        return views;
    }

    public List<ImageView> remove(UUID actor, UUID productId, UUID imageId) {
        record Removed(List<ImageView> views, String publicId, String kind, String url) {}
        Removed removed = tx.execute(status -> {
            String productStatus = lock(productId);
            record Row(String publicId, String alt, String kind, String url) {}
            Row row = jdbc.sql("select cloudinary_public_id, alt, kind, url from product_images where id = :i and product_id = :p")
                    .param("i", imageId).param("p", productId)
                    .query((rs, n) -> new Row(rs.getString("cloudinary_public_id"), rs.getString("alt"), rs.getString("kind"), rs.getString("url")))
                    .optional().orElseThrow(() -> new NotFoundException("photo not found"));
            long photos = jdbc.sql("select count(*) from product_images where product_id = :p and kind = 'IMAGE'").param("p", productId)
                    .query(Long.class).single();
            if ("ACTIVE".equals(productStatus) && "IMAGE".equals(row.kind()) && photos <= 1) {
                throw new ConflictException(LAST_PHOTO);
            }
            jdbc.sql("delete from product_images where id = :i").param("i", imageId).update();
            Map<String, Object> before = new LinkedHashMap<>();
            before.put("imageId", imageId);
            before.put("publicId", row.publicId());
            before.put("alt", row.alt());
            before.put("kind", row.kind());
            audit.record(actor, AuditService.Actions.IMAGE_REMOVED, "product", productId.toString(), before, null);
            return new Removed(images(productId), row.publicId(), row.kind(), row.url());
        });
        products.published();
        if (removed.publicId() != null && !removed.publicId().isBlank() && !stillUsed(removed.publicId(), removed.url())) {
            if ("VIDEO".equals(removed.kind())) {
                cloudinary.destroyVideo(removed.publicId());
            } else {
                cloudinary.destroy(removed.publicId());
            }
        }
        return removed.views();
    }

    /** A past order or another product's photo shows this asset, under this URL or another one of the same public id. */
    private boolean stillUsed(String publicId, String url) {
        return jdbc.sql("""
                        select exists (select 1 from product_images where cloudinary_public_id = :pid or url = :url)
                            or exists (select 1 from order_items where image_url = :url or position('/' || cast(:pid as text) || '.' in image_url) > 0)""")
                .param("pid", publicId).param("url", url).query(Boolean.class).single();
    }

    /** Locks the product row (so concurrent photo edits queue up) and returns its status. */
    private String lock(UUID productId) {
        return jdbc.sql("select status from products where id = :id for update").param("id", productId).query(String.class).optional()
                .orElseThrow(() -> new NotFoundException(NOT_FOUND));
    }

    private List<ImageView> images(UUID productId) {
        return jdbc.sql("select id, url, alt, sort_order, kind, poster_url from product_images where product_id = :id order by sort_order, id")
                .param("id", productId)
                .query((rs, i) -> new ImageView(rs.getObject("id", UUID.class), rs.getString("url"), rs.getString("alt"), rs.getInt("sort_order"),
                        rs.getString("kind"), rs.getString("poster_url")))
                .list();
    }
}
