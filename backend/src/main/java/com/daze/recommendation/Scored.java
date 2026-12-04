package com.daze.recommendation;

import java.util.UUID;

/** A product and how strongly it relates to another (higher is closer). */
public record Scored(UUID id, double score) {}
