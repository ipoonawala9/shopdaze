package com.daze.admin.exchanges.dto;

/** Body of approve, reject and cancel: an optional note (approve), or the reason. */
public record ExchangeNote(String note, String reason) {}
