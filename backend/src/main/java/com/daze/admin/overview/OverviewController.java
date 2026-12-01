package com.daze.admin.overview;

import com.daze.admin.overview.dto.Overview;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/overview")
class OverviewController {

    private final OverviewQuery query;

    OverviewController(OverviewQuery query) {
        this.query = query;
    }

    @GetMapping
    Overview overview() {
        return query.overview();
    }
}
