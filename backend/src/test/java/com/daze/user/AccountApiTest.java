package com.daze.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.ApiTestSupport;
import com.daze.support.TestClient;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AccountApiTest extends ApiTestSupport {

    static final String PASSWORD = "summer-in-goa-2026";

    private String signup(TestClient c) throws Exception {
        String email = uniqueEmail();
        c.post("/api/auth/signup", Map.of("email", email, "password", PASSWORD, "fullName", "Disha Jain")).andExpect(status().isCreated());
        return email;
    }

    private static Map<String, Object> profile(String name, String phone) {
        Map<String, Object> m = new HashMap<>();
        m.put("fullName", name);
        m.put("phone", phone);
        return m;
    }

    @Test
    void updatesProfile() throws Exception {
        TestClient c = client();
        signup(c);
        c.put("/api/account/profile", profile("Disha J", "9284830809")).andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Disha J"))
                .andExpect(jsonPath("$.phone").value("+919284830809"));
        c.get("/api/account/me").andExpect(jsonPath("$.phone").value("+919284830809"));
        c.put("/api/account/profile", profile("Disha J", null)).andExpect(status().isOk()).andExpect(jsonPath("$.phone").doesNotExist());
    }

    @Test
    void rejectsBadPhone() throws Exception {
        TestClient c = client();
        signup(c);
        c.put("/api/account/profile", profile("Disha", "12345")).andExpect(status().isBadRequest());
        c.put("/api/account/profile", profile("Disha", "5876543210")).andExpect(status().isBadRequest());
        c.put("/api/account/profile", profile("Disha", "+91 98765 43210")).andExpect(status().isOk())
                .andExpect(jsonPath("$.phone").value("+919876543210"));
        c.put("/api/account/profile", profile("Disha", "098765-43210")).andExpect(jsonPath("$.phone").value("+919876543210"));
    }

    @Test
    void keepsAnotherCountrysNumber() throws Exception {
        TestClient c = client();
        signup(c);
        c.put("/api/account/profile", profile("Disha", "+971 50 123 4567")).andExpect(status().isOk())
                .andExpect(jsonPath("$.phone").value("+971501234567"));
    }

    @Test
    void existingNumbersBecomeE164() throws Exception {
        String old = signup(client());
        String foreign = signup(client());
        jdbc.sql("update users set phone = '9284830809' where email = :e").param("e", old).update();
        jdbc.sql("update users set phone = '+971501234567' where email = :e").param("e", foreign).update();
        jdbc.sql(new org.springframework.core.io.ClassPathResource("db/migration/V28__phone_e164.sql")
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8)).update();
        assertThat(jdbc.sql("select phone from users where email = :e").param("e", old).query(String.class).single()).isEqualTo("+919284830809");
        assertThat(jdbc.sql("select phone from users where email = :e").param("e", foreign).query(String.class).single()).isEqualTo("+971501234567");
    }

    @Test
    void profileRequiresLogin() throws Exception {
        client().put("/api/account/profile", profile("X", null)).andExpect(status().isUnauthorized());
    }

    @Test
    void deleteRequiresPassword() throws Exception {
        TestClient c = client();
        signup(c);
        c.delete("/api/account", Map.of("password", "not-my-password")).andExpect(status().isUnauthorized());
        c.get("/api/account/me").andExpect(status().isOk());
    }

    @Test
    void deleteAnonymisesAndBlocksLogin() throws Exception {
        TestClient c = client();
        String email = signup(c);
        c.post("/api/account/addresses", AddressOwnershipTest.address(false)).andExpect(status().isCreated());
        c.post("/api/newsletter", Map.of("email", email)).andExpect(status().isAccepted());
        c.delete("/api/account", Map.of("password", PASSWORD)).andExpect(status().isNoContent());

        c.get("/api/account/me").andExpect(status().isUnauthorized());
        client().post("/api/auth/login", Map.of("email", email, "password", PASSWORD)).andExpect(status().isUnauthorized());
        var row = jdbc.sql("select id, email, full_name, phone, status, deleted_at from users where email like 'deleted-%' and id in (select id from users where deleted_at is not null) order by deleted_at desc limit 1")
                .query().singleRow();
        assertThat(row.get("status")).isEqualTo("DISABLED");
        assertThat((String) row.get("email")).endsWith("@deleted.invalid");
        assertThat(row.get("full_name")).isEqualTo("Deleted user");
        assertThat(row.get("phone")).isNull();
        assertThat(jdbc.sql("select count(*) from addresses where user_id = ?").param(row.get("id")).query(Long.class).single()).isZero();
        assertThat(jdbc.sql("select count(*) from users where email = ?").param(email).query(Long.class).single()).isZero();
        assertThat(jdbc.sql("select count(*) from newsletter_subscribers where email = ?").param(email).query(Long.class).single()).isZero();
        assertThat(jdbc.sql("select count(*) from auth_tokens where user_id = ?").param(row.get("id")).query(Long.class).single()).isZero();
    }

    @Test
    void unicodeNamesRoundTrip() throws Exception {
        TestClient c = client();
        signup(c);
        c.put("/api/account/profile", profile("Dazé दिशा 🌸", null)).andExpect(jsonPath("$.fullName").value("Dazé दिशा 🌸"));
        c.put("/api/account/profile", profile("Disha\u0000\u0007", null)).andExpect(jsonPath("$.fullName").value("Disha"));
        c.put("/api/account/profile", profile("Disha‮ Jain", null)).andExpect(jsonPath("$.fullName").value("Disha Jain"));
        c.put("/api/account/profile", profile("क्‍ष", null)).andExpect(jsonPath("$.fullName").value("क्‍ष"));
        c.put("/api/account/profile", profile("  lots   of   space  ", null)).andExpect(jsonPath("$.fullName").value("lots of space"));
        c.put("/api/account/profile", profile("a".repeat(81), null)).andExpect(status().isBadRequest());
        c.put("/api/account/profile", profile("\u0007", null)).andExpect(status().isBadRequest());
    }
}
