package com.daze.recommendation;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Stores consented browsing events. Callers decide consent; this only stores and forgets. */
@Service
public class EventService {

    /** The same actor viewing or adding the same product again within this window isn't a new signal. */
    static final Duration REPEAT_WINDOW = Duration.ofMinutes(30);

    private final JdbcClient jdbc;
    private final Clock clock;

    EventService(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Records the event for an ACTIVE product; unknown, unpublished and repeated ones are ignored. */
    public void record(String type, String slug, UUID userId, UUID anonId) {
        if (userId == null && anonId == null) {
            return;
        }
        Timestamp now = Timestamp.from(clock.instant());
        jdbc.sql("""
                        insert into events (user_id, anon_id, type, product_id, created_at)
                        select :user, :anon, :type, p.id, :now from products p
                        where p.slug = :slug and p.status = 'ACTIVE'
                          and not exists (
                              select 1 from events e
                              where e.product_id = p.id and e.type = :type and e.created_at > :since
                                and ((:user::uuid is not null and e.user_id = :user) or (:anon::uuid is not null and e.anon_id = :anon)))""")
                .param("user", userId).param("anon", anonId).param("type", type).param("slug", slug)
                .param("now", now).param("since", Timestamp.from(clock.instant().minus(REPEAT_WINDOW)))
                .update();
    }

    /** Deletes everything recorded against this browser's anonymous id. */
    public void forgetBrowser(UUID anonId) {
        jdbc.sql("delete from events where anon_id = :anon").param("anon", anonId).update();
    }

    /** Consent withdrawn while signed in: the account's events from every device go too. */
    public void forgetShopper(UUID userId) {
        jdbc.sql("delete from events where user_id = :u").param("u", userId).update();
    }
}
