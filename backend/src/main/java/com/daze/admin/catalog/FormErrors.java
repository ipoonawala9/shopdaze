package com.daze.admin.catalog;

import com.daze.common.ApiException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;

/** A 400 naming every field that needs fixing, in the same {@code errors} shape as bean validation. */
public final class FormErrors extends ApiException {

    private FormErrors(Map<String, String> errors) {
        super(HttpStatus.BAD_REQUEST, "please check the highlighted fields", Map.of("errors", errors));
    }

    /** Collects messages (first one per field wins); {@link #throwIfAny()} raises them together. */
    public static final class Collector {
        private final Map<String, String> errors = new LinkedHashMap<>();

        public void add(String field, String message) {
            errors.putIfAbsent(field, message);
        }

        public void throwIfAny() {
            if (!errors.isEmpty()) {
                throw new FormErrors(errors);
            }
        }
    }
}
