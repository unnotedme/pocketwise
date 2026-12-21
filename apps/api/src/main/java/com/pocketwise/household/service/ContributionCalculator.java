package com.pocketwise.household.service;

import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.error.ErrorCode;
import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.household.dto.HouseholdSummaryDtos.MemberContribution;
import com.pocketwise.household.dto.HouseholdSummaryDtos.SplitMethod;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Pure arithmetic for splitting a monthly amount between members. Money stays in BigDecimal; parts are
 * allocated to the cent and always add up exactly to the total.
 */
public final class ContributionCalculator {

    public record Member(UUID userId, String displayName) {}

    public record Result(BigDecimal total, List<MemberContribution> members, List<String> steps, List<String> notes) {}

    private ContributionCalculator() {}

    /**
     * @param values   PERCENT: percentages; FIXED: amounts; INCOME: monthly incomes (missing = 0). Unused for EQUAL.
     * @param basisLabel words for the income basis, e.g. "net"
     */
    public static Result split(SplitMethod method, BigDecimal total, List<Member> members, Map<UUID, BigDecimal> values,
            String currency, String basisLabel) {
        if (members.isEmpty()) {
            throw new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION, "There's no one to split between");
        }
        List<String> steps = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        BigDecimal[] weights = new BigDecimal[members.size()];
        BigDecimal[] parts;
        String[] percents = new String[members.size()];
        String[] basis = new String[members.size()];
        String[] explanations = new String[members.size()];
        switch (method) {
            case EQUAL -> {
                requireTotal(total);
                parts = MoneyMath.splitEvenly(total, members.size());
                steps.add(money(total, currency) + " ÷ " + members.size() + " members = "
                        + money(total.divide(BigDecimal.valueOf(members.size()), 2, RoundingMode.DOWN), currency)
                        + " each" + (unequal(parts) ? " (leftover cents go to the first members)" : ""));
                for (int i = 0; i < parts.length; i++) {
                    percents[i] = pct(BigDecimal.valueOf(100).divide(BigDecimal.valueOf(members.size()), 2, RoundingMode.HALF_EVEN));
                    explanations[i] = "An equal share of " + money(total, currency);
                }
            }
            case INCOME -> {
                requireTotal(total);
                BigDecimal incomeSum = BigDecimal.ZERO;
                for (int i = 0; i < members.size(); i++) {
                    BigDecimal income = values.getOrDefault(members.get(i).userId(), BigDecimal.ZERO).max(BigDecimal.ZERO);
                    weights[i] = income;
                    incomeSum = incomeSum.add(income);
                    basis[i] = MoneyMath.format(income);
                    if (income.signum() == 0) {
                        notes.add(members.get(i).displayName() + " hasn't shared any " + basisLabel
                                + " income, so their share is 0. They can share an income source from the Income page.");
                    }
                }
                if (incomeSum.signum() == 0) {
                    throw new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION, "No one has shared any " + basisLabel
                            + " income yet. Share an income source from the Income page, or choose another way to split.");
                }
                parts = MoneyMath.allocate(total, weights);
                steps.add("Shared " + basisLabel + " monthly income: " + money(incomeSum, currency));
                for (int i = 0; i < parts.length; i++) {
                    BigDecimal share = weights[i].multiply(BigDecimal.valueOf(100)).divide(incomeSum, 2, RoundingMode.HALF_EVEN);
                    percents[i] = pct(share);
                    explanations[i] = money(weights[i], currency) + " of " + money(incomeSum, currency) + " = "
                            + percents[i] + " of " + money(total, currency);
                    steps.add(members.get(i).displayName() + ": " + explanations[i] + " → " + money(parts[i], currency));
                }
            }
            case PERCENT -> {
                requireTotal(total);
                BigDecimal sum = BigDecimal.ZERO;
                for (int i = 0; i < members.size(); i++) {
                    BigDecimal p = requireValue(values, members.get(i));
                    if (p.signum() < 0 || p.compareTo(BigDecimal.valueOf(100)) > 0) {
                        throw ApiException.validation("Percentages must be between 0 and 100");
                    }
                    weights[i] = p;
                    sum = sum.add(p);
                }
                if (sum.compareTo(BigDecimal.valueOf(100)) != 0) {
                    throw ApiException.validation("Percentages must add up to 100 (they add up to " + sum.stripTrailingZeros().toPlainString() + ")");
                }
                parts = MoneyMath.allocate(total, weights);
                for (int i = 0; i < parts.length; i++) {
                    percents[i] = pct(weights[i]);
                    explanations[i] = percents[i] + " of " + money(total, currency);
                    steps.add(members.get(i).displayName() + ": " + explanations[i] + " → " + money(parts[i], currency));
                }
            }
            case FIXED -> {
                parts = new BigDecimal[members.size()];
                BigDecimal sum = BigDecimal.ZERO;
                for (int i = 0; i < members.size(); i++) {
                    BigDecimal a = requireValue(values, members.get(i));
                    if (a.signum() < 0) {
                        throw ApiException.validation("Amounts can't be negative");
                    }
                    parts[i] = MoneyMath.normalize(a);
                    sum = sum.add(parts[i]);
                }
                if (sum.signum() == 0) {
                    throw ApiException.validation("Enter at least one amount");
                }
                if (total != null && sum.compareTo(total) != 0) {
                    notes.add("These amounts add up to " + money(sum, currency) + ", which is "
                            + money(sum.subtract(total).abs(), currency) + (sum.compareTo(total) > 0 ? " more" : " less")
                            + " than " + money(total, currency) + ".");
                }
                total = sum;
                for (int i = 0; i < parts.length; i++) {
                    percents[i] = pct(parts[i].multiply(BigDecimal.valueOf(100)).divide(sum, 2, RoundingMode.HALF_EVEN));
                    explanations[i] = "A fixed " + money(parts[i], currency);
                }
                steps.add("Fixed amounts add up to " + money(sum, currency));
            }
            default -> throw ApiException.validation("Unknown split method");
        }
        List<MemberContribution> result = new ArrayList<>();
        for (int i = 0; i < members.size(); i++) {
            result.add(new MemberContribution(members.get(i).userId(), members.get(i).displayName(),
                    MoneyMath.format(parts[i]), percents[i], basis[i], explanations[i]));
        }
        return new Result(MoneyMath.normalize(total), result, steps, notes);
    }

    private static void requireTotal(BigDecimal total) {
        if (total == null || total.signum() <= 0) {
            throw ApiException.validation("Enter an amount to split (there are no shared bills to use yet)");
        }
    }

    private static BigDecimal requireValue(Map<UUID, BigDecimal> values, Member m) {
        BigDecimal v = values.get(m.userId());
        if (v == null) {
            throw ApiException.validation("Enter a value for " + m.displayName());
        }
        return v;
    }

    private static boolean unequal(BigDecimal[] parts) {
        for (BigDecimal p : parts) {
            if (p.compareTo(parts[0]) != 0) {
                return true;
            }
        }
        return false;
    }

    private static String pct(BigDecimal p) {
        return p.setScale(2, RoundingMode.HALF_EVEN).stripTrailingZeros().toPlainString() + "%";
    }

    static String money(BigDecimal amount, String currency) {
        NumberFormat f = NumberFormat.getCurrencyInstance(Locale.CANADA);
        f.setCurrency(Currency.getInstance(currency));
        return f.format(amount);
    }
}
