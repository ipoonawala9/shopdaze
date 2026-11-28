package com.daze.user;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.ApiTestSupport;
import com.daze.support.TestClient;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AddressOwnershipTest extends ApiTestSupport {

    static Map<String, Object> address(boolean isDefault) {
        Map<String, Object> m = new HashMap<>();
        m.put("name", "Disha Jain");
        m.put("phone", "9284830809");
        m.put("line1", "12, Rose Villa, Hill Road");
        m.put("line2", "Bandra West");
        m.put("city", "Mumbai");
        m.put("state", "Maharashtra");
        m.put("pincode", "400050");
        m.put("isDefault", isDefault);
        return m;
    }

    private TestClient loggedIn() throws Exception {
        TestClient c = client();
        c.post("/api/auth/signup", Map.of("email", uniqueEmail(), "password", "summer-in-goa-2026", "fullName", "D"))
                .andExpect(status().isCreated());
        return c;
    }

    private String create(TestClient c, Map<String, Object> body) throws Exception {
        String json = c.post("/api/account/addresses", body).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return this.json.readTree(json).get("id").asString();
    }

    @Test
    void crudOwnAddresses() throws Exception {
        TestClient a = loggedIn();
        String id = create(a, address(true));
        a.get("/api/account/addresses").andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].city").value("Mumbai"));
        Map<String, Object> changed = address(true);
        changed.put("city", "Pune");
        a.put("/api/account/addresses/" + id, changed).andExpect(status().isOk()).andExpect(jsonPath("$.city").value("Pune"));
        a.delete("/api/account/addresses/" + id, null).andExpect(status().isNoContent());
        a.get("/api/account/addresses").andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void cannotReadUpdateOrDeleteOthersAddress() throws Exception {
        TestClient a = loggedIn();
        TestClient b = loggedIn();
        String id = create(a, address(false));
        b.get("/api/account/addresses/" + id).andExpect(status().isNotFound());
        b.put("/api/account/addresses/" + id, address(false)).andExpect(status().isNotFound());
        b.delete("/api/account/addresses/" + id, null).andExpect(status().isNotFound());
        a.get("/api/account/addresses/" + id).andExpect(status().isOk()).andExpect(jsonPath("$.city").value("Mumbai"));
        b.get("/api/account/addresses/not-a-uuid").andExpect(status().isNotFound());
    }

    @Test
    void isDefaultIsOptional() throws Exception {
        TestClient a = loggedIn();
        Map<String, Object> body = address(false);
        body.remove("isDefault");
        a.post("/api/account/addresses", body).andExpect(status().isCreated()).andExpect(jsonPath("$.isDefault").value(false));
    }

    @Test
    void invalidPincode400() throws Exception {
        TestClient a = loggedIn();
        for (String pin : new String[] {"012345", "12345", "4000501", "40005a"}) {
            Map<String, Object> body = address(false);
            body.put("pincode", pin);
            a.post("/api/account/addresses", body).andExpect(status().isBadRequest());
        }
    }

    @Test
    void unknownState400() throws Exception {
        TestClient a = loggedIn();
        Map<String, Object> body = address(false);
        body.put("state", "Atlantis");
        a.post("/api/account/addresses", body).andExpect(status().isBadRequest());
    }

    @Test
    void defaultIsExclusive() throws Exception {
        TestClient a = loggedIn();
        String first = create(a, address(true));
        String second = create(a, address(true));
        a.get("/api/account/addresses/" + first).andExpect(jsonPath("$.isDefault").value(false));
        a.get("/api/account/addresses/" + second).andExpect(jsonPath("$.isDefault").value(true));
    }

    @Test
    void maxTenAddresses() throws Exception {
        TestClient a = loggedIn();
        for (int i = 0; i < 10; i++) {
            create(a, address(false));
        }
        a.post("/api/account/addresses", address(false)).andExpect(status().isBadRequest());
    }
}
