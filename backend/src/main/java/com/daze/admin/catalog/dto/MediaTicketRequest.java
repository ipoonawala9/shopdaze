package com.daze.admin.catalog.dto;

/** Which kind of upload slot to hand out: IMAGE (the default) or VIDEO. */
public record MediaTicketRequest(String kind) {}
