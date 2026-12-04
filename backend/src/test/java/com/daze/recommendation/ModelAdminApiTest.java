package com.daze.recommendation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.daze.support.AdminTestSupport;
import com.daze.support.TestClient;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ModelAdminApiTest extends AdminTestSupport {

    TestClient admin;
    java.util.UUID actor;

    @BeforeEach
    void signIn() throws Exception {
        clock.reset();
        String email = uniqueAdminEmail();
        String secret = createAdmin(email, ADMIN_PASSWORD);
        actor = adminId(email);
        admin = signInAdmin(email, ADMIN_PASSWORD, secret);
    }

    @Test
    void listsRunsNewestFirst() throws Exception {
        jdbc.sql("""
                insert into model_runs (started_at, finished_at, status, eligible_actors, precision_learned, precision_baseline, note)
                values (now() + interval '1 day', now() + interval '1 day', 'KEPT', 12, 0.1, 0.2, 'needs 200 shoppers with 3+ pieces; has 12')""").update();
        admin.get("/api/admin/models").andExpect(status().isOk())
                .andExpect(jsonPath("$.minEligibleActors").value(200))
                .andExpect(jsonPath("$.runs[0].status").value("KEPT"))
                .andExpect(jsonPath("$.runs[0].eligibleActors").value(12))
                .andExpect(jsonPath("$.runs[0].precisionBaseline").value(0.2))
                .andExpect(jsonPath("$.runs[0].note").value("needs 200 shoppers with 3+ pieces; has 12"))
                .andExpect(jsonPath("$.runs.length()").value(org.hamcrest.Matchers.lessThanOrEqualTo(30)));
        jdbc.sql("delete from model_runs where started_at > now() + interval '12 hours'").update();
    }

    @Test
    void runNowNeedsStepUpAndStartsARun() throws Exception {
        admin.post("/api/admin/models/run", null).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("STEP_UP_REQUIRED"));
        long before = jdbc.sql("select count(*) from model_runs").query(Long.class).single();
        stepUp(admin, ADMIN_PASSWORD);
        admin.post("/api/admin/models/run", null).andExpect(status().isAccepted());
        // wait for the background run to finish, so it can't overlap a later test's run
        for (int i = 0; i < 200 && (jdbc.sql("select count(*) from model_runs").query(Long.class).single() == before
                || jdbc.sql("select count(*) from model_runs where status = 'RUNNING'").query(Long.class).single() > 0); i++) {
            Thread.sleep(50);
        }
        assertThat(jdbc.sql("select count(*) from model_runs").query(Long.class).single()).isGreaterThan(before);
        assertThat(jdbc.sql("select count(*) from audit_log where admin_user_id = ? and action = 'MODEL_RUN_REQUESTED'")
                .param(actor).query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void customerCannotReach() throws Exception {
        signedIn().get("/api/admin/models").andExpect(status().isForbidden());
        signedIn().post("/api/admin/models/run", Map.of()).andExpect(status().isForbidden());
    }
}
