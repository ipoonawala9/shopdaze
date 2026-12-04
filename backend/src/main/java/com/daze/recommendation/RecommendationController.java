package com.daze.recommendation;

import com.daze.recommendation.dto.ForYou;
import com.daze.recommendation.dto.ProductRecommendations;
import com.daze.security.AuthenticatedUser;
import com.daze.user.Role;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Arrays;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class RecommendationController {

    private final RecommendationService recommendations;

    RecommendationController(RecommendationService recommendations) {
        this.recommendations = recommendations;
    }

    @GetMapping("/api/products/{slug}/recommendations")
    ProductRecommendations forProduct(@PathVariable String slug) {
        return recommendations.forProduct(slug);
    }

    /** {@code recent}: the browser's recently viewed slugs, newest first, comma-separated (at most 12 are read). */
    @GetMapping("/api/recommendations/for-you")
    ForYou forYou(@RequestParam(required = false, defaultValue = "") String recent, @AuthenticationPrincipal AuthenticatedUser me,
            HttpServletRequest request) {
        List<String> slugs = recent.length() > 2_000 ? List.of()
                : Arrays.stream(recent.split(",")).map(String::strip).filter(s -> !s.isEmpty()).toList();
        // the account's stored history is an analytics signal: only with consent; otherwise just what this tab sent
        boolean history = me != null && me.role() == Role.CUSTOMER && EventController.consented(request);
        return recommendations.forYou(slugs, history ? me.id() : null);
    }
}
