package com.daze.admin.content.dto;

import com.daze.settings.BusinessSettings;
import com.daze.settings.ShippingSettings;

public record AdminSettings(ShippingSettings shipping, BusinessSettings business) {}
