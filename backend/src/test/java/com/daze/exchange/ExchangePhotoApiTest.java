package com.daze.exchange;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.email.EmailMessage;
import com.daze.email.LoggingEmailSender;
import com.daze.media.CloudinarySigner;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

class ExchangePhotoApiTest extends ExchangeTestSupport {

    @Autowired CloudinarySigner signer;
    @Autowired LoggingEmailSender emails;

    private String url() {
        return "/api/account/orders/" + number + "/exchanges";
    }

    private UUID owner() {
        return jdbc.sql("select user_id from orders where number = :n").param("n", number).query(UUID.class).single();
    }

    private Map<String, Object> photo(String folder, String name) {
        String publicId = folder + "/" + name;
        return Map.of("publicId", publicId, "version", 3, "format", "jpg",
                "signature", signer.sign(Map.of("public_id", publicId, "version", "3")));
    }

    private Map<String, Object> withPhotos(List<Map<String, Object>> photos) {
        Map<String, Object> b = body(itemId, "L", 1, "a little tight on the waist");
        b.put("photos", photos);
        return b;
    }

    @Test
    void ticketIsForTheCallersFolder() throws Exception {
        customer.post("/api/account/uploads/exchange-photo", Map.of()).andExpect(status().isOk())
                .andExpect(jsonPath("$.folder").value("daze/exchanges/" + owner())).andExpect(jsonPath("$.signature").isNotEmpty());
        client().post("/api/account/uploads/exchange-photo", Map.of()).andExpect(status().isUnauthorized());
    }

    @Test
    void requestWithPhotosStoresUrls() throws Exception {
        String folder = "daze/exchanges/" + owner();
        String resp = customer.post(url(), withPhotos(List.of(photo(folder, "p1"), photo(folder, "p2"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.photoUrls.length()").value(2))
                .andReturn().getResponse().getContentAsString();
        String expected = "https://res.cloudinary.com/daze-test/image/upload/f_auto,q_auto/v3/" + folder + "/p1.jpg";
        assertThat(json.readTree(resp).get("photoUrls").get(0).asString()).isEqualTo(expected);
        String stored = jdbc.sql("select photos::text from exchange_requests r join orders o on o.id = r.order_id where o.number = :n")
                .param("n", number).query(String.class).single();
        JsonNode photos = json.readTree(stored);
        assertThat(photos).hasSize(2);
        assertThat(photos.get(0).get("publicId").asString()).isEqualTo(folder + "/p1");
        assertThat(photos.get(0).get("url").asString()).isEqualTo(expected);
        EmailMessage ops = emails.latestTo("hey.shopdaze@gmail.com").orElseThrow();
        assertThat(ops.text()).contains(expected);
        assertThat(ops.html()).contains(expected);
    }

    @Test
    void requestWithoutPhotosStillWorks() throws Exception {
        customer.post(url(), body(itemId, "L", 1, "too tight")).andExpect(status().isCreated()).andExpect(jsonPath("$.photoUrls.length()").value(0));
    }

    @Test
    void fourPhotosIs400() throws Exception {
        String folder = "daze/exchanges/" + owner();
        List<Map<String, Object>> four = new ArrayList<>();
        for (int i = 0; i < 4; i++) four.add(photo(folder, "p" + i));
        customer.post(url(), withPhotos(four)).andExpect(status().isBadRequest());
        assertThat(count()).isZero();
    }

    @Test
    void anotherCustomersFolderIs400() throws Exception {
        String other = "daze/exchanges/" + UUID.randomUUID();
        customer.post(url(), withPhotos(List.of(photo(other, "p1")))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("that upload couldn't be verified — try again"));
        // a prefix of the caller's own id is not the caller's folder
        String own = owner().toString();
        customer.post(url(), withPhotos(List.of(photo("daze/exchanges/" + own.substring(0, 20), "p1")))).andExpect(status().isBadRequest());
        customer.post(url(), withPhotos(List.of(photo("daze/products", "p1")))).andExpect(status().isBadRequest());
        assertThat(count()).isZero();
    }

    private long count() {
        return jdbc.sql("select count(*) from exchange_requests r join orders o on o.id = r.order_id where o.number = :n")
                .param("n", number).query(Long.class).single();
    }
}
