package com.pocketwise.report;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Reports (Phase 6). Money is a decimal string in {@code currency}; other currencies are left out and flagged. */
public final class ReportDtos {

    private ReportDtos() {}

    /** {@code partial}: the month isn't over yet (the current month). */
    public record MonthTotals(String month, String income, String spent, String net, boolean partial) {}

    /** {@code categoryId} null: spending without a category. {@code percent}: share of the month's spending, 0–100. */
    public record CategorySpend(UUID categoryId, String name, String color, String amount, int percent) {}

    /** Monthly spending in one of the biggest categories over the whole window, oldest month first. */
    public record CategoryTrend(UUID categoryId, String name, String color, List<String> amounts) {}

    /**
     * Your own spending this month split by who it's for. {@code householdShared}: every member's shared spending
     * (null without a household, or when the household uses another currency).
     */
    public record OwnershipSplit(String yourPrivate, String yourShared, String householdShared, String householdName) {}

    public record ReportResponse(
            String currency,
            LocalDate from,
            LocalDate to,
            String month,
            boolean otherCurrenciesExcluded,
            boolean hasData,
            List<MonthTotals> months,
            List<CategorySpend> categories,
            List<CategoryTrend> trends,
            OwnershipSplit ownership) {}
}
