package com.daze.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Background jobs. Off in tests (daze.scheduling.enabled=false), which call jobs directly. */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "daze.scheduling.enabled", havingValue = "true", matchIfMissing = true)
class SchedulingConfig {}
