package com.daze.content;

import com.daze.common.NotFoundException;
import java.sql.Timestamp;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ContentController {

    private final ContentService content;

    ContentController(ContentService content) {
        this.content = content;
    }

    @GetMapping("/api/content/{key}")
    SiteContentDto get(@PathVariable String key) {
        return content.get(key);
    }
}

/** Policy pages and about text, editable from the admin (Plan 4). Cached; admin edits evict. */
@Service
class ContentService {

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
}
