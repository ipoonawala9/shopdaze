package com.daze.order;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Human-friendly order numbers: DZ-10001, DZ-10002, … (gaps are fine). */
@Component
public class OrderNumbers {

    private final JdbcClient jdbc;

    public OrderNumbers(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public String next() {
        return "DZ-" + jdbc.sql("select nextval('order_number_seq')").query(Long.class).single();
    }
}
