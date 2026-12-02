package com.daze.admin.content.dto;

import com.daze.settings.BusinessSettings;
import com.daze.settings.SettingsService.Stamped;
import java.time.Instant;

/** The business settings for the admin's form, with the version a save must send back as {@code expectedUpdatedAt}. */
public record AdminBusiness(String legalName, String registeredAddress, boolean gstEnabled, String gstin, String registrationLine,
        Instant updatedAt) {

    public static AdminBusiness of(Stamped<BusinessSettings> s) {
        BusinessSettings v = s.value();
        return new AdminBusiness(v.legalName(), v.registeredAddress(), v.gstEnabled(), v.gstin(), v.registrationLine(), s.updatedAt());
    }
}
