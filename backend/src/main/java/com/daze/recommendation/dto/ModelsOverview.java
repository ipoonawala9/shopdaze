package com.daze.recommendation.dto;

import java.util.List;

/** The last 30 runs, newest first, and how many eligible shoppers a learned model needs before it can be published. */
public record ModelsOverview(int minEligibleActors, List<ModelRunView> runs) {}
