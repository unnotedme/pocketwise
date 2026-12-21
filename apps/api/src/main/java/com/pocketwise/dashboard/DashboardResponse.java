package com.pocketwise.dashboard;

import com.pocketwise.bill.dto.BillOccurrenceResponse;
import com.pocketwise.income.dto.IncomeOccurrenceResponse;
import com.pocketwise.transaction.dto.TransactionResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Everything on the home screen, in the user's default currency. Every derived figure carries the
 * inputs used to compute it so clients can show "How is this calculated?".
 */
public record DashboardResponse(
        LocalDate today,
        String currency,
        Setup setup,
        Balances balances,
        AvailableToSpend availableToSpend,
        Month month,
        List<CategorySpend> spendingByCategory,
        List<BillOccurrenceResponse> upcomingBills,
        List<IncomeOccurrenceResponse> upcomingIncome,
        List<TransactionResponse> recentTransactions,
        boolean otherCurrenciesExcluded) {

    public record Setup(boolean hasAccounts, boolean hasIncomeSources, boolean hasBills, boolean hasTransactions) {}

    /** Sum of non-archived accounts in the default currency; liabilities count as negative. */
    public record Balances(String total, String includedInAvailable, int accountCount) {}

    /**
     * {@code amount = includedBalance − billsDue − plannedSavings}. Null when no account counts toward it.
     * Bills counted: unpaid amounts due on or before {@code billsThrough} (overdue included). Expected
     * income is never added. {@code plannedSavings}: what's still planned this month for your personal
     * savings goals. Shared bills count only for the member responsible for paying them.
     */
    public record AvailableToSpend(String amount, String includedBalance, String billsDue, String overdueBills,
            String plannedSavings, int billCount, LocalDate billsThrough, Basis basis, NextPayday nextPayday) {}

    public enum Basis {
        NEXT_PAYDAY,
        END_OF_MONTH
    }

    public record NextPayday(LocalDate date, String amount, String sourceName, UUID occurrenceId) {}

    public record Month(LocalDate start, LocalDate end, String spent, String incomeReceived, String incomeScheduled,
            String billsTotal, String billsPaid) {}

    public record CategorySpend(UUID categoryId, String amount) {}
}
