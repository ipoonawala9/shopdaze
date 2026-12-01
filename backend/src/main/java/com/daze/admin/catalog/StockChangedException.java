package com.daze.admin.catalog;

import com.daze.common.ApiException;
import java.util.Map;
import org.springframework.http.HttpStatus;

/** The stock an admin saw is no longer what's there; carries the current figure as {@code current}. */
final class StockChangedException extends ApiException {

    StockChangedException(int current) {
        super(HttpStatus.CONFLICT, "stock changed to " + current + " since you opened this — check and try again",
                Map.of("current", current));
    }
}
