package com.daze.admin.content.dto;

/** Each document carries its own {@code updatedAt}, so saving one never clashes with the other. */
public record AdminSettings(AdminShipping shipping, AdminBusiness business) {}
