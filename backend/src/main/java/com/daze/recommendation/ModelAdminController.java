package com.daze.recommendation;

import com.daze.admin.auth.StepUp;
import com.daze.audit.AuditService;
import com.daze.recommendation.dto.ModelRunView;
import com.daze.recommendation.dto.ModelsOverview;
import com.daze.security.AuthenticatedUser;
import jakarta.servlet.http.HttpServletRequest;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The console's view of the learning runs, and "run now". */
@RestController
@RequestMapping("/api/admin/models")
class ModelAdminController {

    private final JdbcClient jdbc;
    private final TrainingJob job;
    private final StepUp stepUp;
    private final AuditService audit;

    ModelAdminController(JdbcClient jdbc, TrainingJob job, StepUp stepUp, AuditService audit) {
        this.jdbc = jdbc;
        this.job = job;
        this.stepUp = stepUp;
        this.audit = audit;
    }

    @GetMapping
    ModelsOverview runs() {
        return new ModelsOverview(TrainingJob.MIN_ELIGIBLE_ACTORS, jdbc.sql("""
                        select * from model_runs order by started_at desc, id desc limit 30""")
                .query((rs, i) -> view(rs)).list());
    }

    /** Starts a run in the background (even if nothing changed); the page polls the list for its result. */
    @PostMapping("/run")
    ResponseEntity<Void> runNow(@AuthenticationPrincipal AuthenticatedUser me, HttpServletRequest request) {
        stepUp.require(request.getSession(false));
        audit.recordNow(me.id(), AuditService.Actions.MODEL_RUN_REQUESTED, "model", null, null, null);
        Thread.ofVirtual().name("recommendations-training").start(() -> job.run(true));
        return ResponseEntity.accepted().build();
    }

    private static ModelRunView view(ResultSet rs) throws SQLException {
        Timestamp finished = rs.getTimestamp("finished_at");
        return new ModelRunView(rs.getLong("id"), rs.getTimestamp("started_at").toInstant(),
                finished == null ? null : finished.toInstant(), rs.getString("status"),
                rs.getObject("actors", Integer.class), rs.getObject("eligible_actors", Integer.class),
                rs.getObject("interactions", Integer.class), rs.getObject("baskets", Integer.class),
                rs.getObject("precision_learned", Double.class), rs.getObject("recall_learned", Double.class),
                rs.getObject("precision_baseline", Double.class), rs.getObject("recall_baseline", Double.class),
                rs.getString("note"));
    }
}
