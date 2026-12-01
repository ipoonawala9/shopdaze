package com.daze.content;

import com.daze.common.NotFoundException;
import java.sql.Timestamp;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Policy pages and about text, editable from the admin. Cached; admin edits call {@link #evict()} after the commit. */
@Service
public class ContentService {

    private final JdbcClient jdbc;

    ContentService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Cacheable("content")
    public SiteContentDto get(String key) {
        if (!key.matches("^[a-z0-9-]{1,40}$")) {
            throw new NotFoundException();
        }
        return jdbc.sql("select key, title, body_markdown, updated_at from site_content where key = :key")
                .param("key", key)
                .query((rs, i) -> new SiteContentDto(rs.getString("key"), rs.getString("title"),
                        rs.getString("body_markdown"), rs.getObject("updated_at", Timestamp.class).toInstant()))
                .optional()
                .orElseThrow(NotFoundException::new);
    }

    @CacheEvict(value = "content", allEntries = true)
    public void evict() {}
}
