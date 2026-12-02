package com.daze.admin.content.dto;

import com.daze.settings.BusinessSettings;
import java.time.Instant;

/** A business settings edit. {@code expectedUpdatedAt} is the {@code updatedAt} the admin opened. */
public record BusinessForm(String legalName, String registeredAddress, boolean gstEnabled, String gstin, String registrationLine,
        Instant expectedUpdatedAt) {

    public BusinessSettings settings() {
        return new BusinessSettings(legalName, registeredAddress, gstEnabled, gstin, registrationLine);
    }
}
