package com.daze.admin.overview.dto;

import java.util.List;
import java.util.Map;

/** The dashboard's numbers. Revenue windows are India calendar days: "today" starts at midnight Asia/Kolkata. */
public record Overview(Revenue revenue, Map<String, Integer> ordersByStatus, int toPack, int needsAttention, int exchangesWaiting,
        int pendingRefunds, List<LowStock> lowStock, List<TopProduct> topProducts) {

    public record Window(long grossPaise, long refundedPaise, int orders) {}

    public record Revenue(Window today, Window last7Days, Window last30Days) {}

    public record LowStock(String productName, String slug, String size, int free) {}

    public record TopProduct(String name, String slug, int qty, long revenuePaise) {}
}
