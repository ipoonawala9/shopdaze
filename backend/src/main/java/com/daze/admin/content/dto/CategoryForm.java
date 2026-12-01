package com.daze.admin.content.dto;

/** A category's shop-facing details. {@code imageUrl} is optional: a path on this site or an upload to the shop's Cloudinary. */
public record CategoryForm(String name, String imageUrl, int sortOrder) {}
