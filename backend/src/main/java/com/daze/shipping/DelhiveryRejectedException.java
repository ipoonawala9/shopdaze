package com.daze.shipping;

import com.daze.common.ApiException;
import com.daze.common.TextSanitizer;
import org.springframework.http.HttpStatus;

/** Delhivery refused a shipment; the detail is Delhivery's own remark (cleaned and shortened). */
public class DelhiveryRejectedException extends ApiException {

    public DelhiveryRejectedException(String remark) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, clean(remark));
    }

    private static String clean(String remark) {
        String s = remark == null || remark.isBlank() ? "delhivery rejected the shipment" : TextSanitizer.stripControl(remark).strip();
        return s.length() > 200 ? s.substring(0, 200) : s;
    }
}
