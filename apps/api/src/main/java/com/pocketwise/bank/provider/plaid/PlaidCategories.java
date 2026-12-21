package com.pocketwise.bank.provider.plaid;

import com.pocketwise.bank.provider.ProviderModels.CategoryHint;

/** Plaid personal_finance_category (primary / detailed) → our provider-neutral hint. */
final class PlaidCategories {

    private PlaidCategories() {}

    static CategoryHint hint(String primary, String detailed) {
        String d = detailed == null ? "" : detailed;
        if (d.equals("FOOD_AND_DRINK_GROCERIES")) return CategoryHint.GROCERIES;
        if (d.equals("RENT_AND_UTILITIES_RENT")) return CategoryHint.HOUSING;
        if (d.equals("RENT_AND_UTILITIES_TELEPHONE") || d.equals("RENT_AND_UTILITIES_INTERNET_AND_CABLE")) {
            return CategoryHint.PHONE_INTERNET;
        }
        if (d.equals("GENERAL_SERVICES_INSURANCE")) return CategoryHint.INSURANCE;
        if (d.equals("GENERAL_SERVICES_CHILDCARE")) return CategoryHint.CHILDCARE;
        if (d.equals("INCOME_WAGES")) return CategoryHint.SALARY;
        if (d.equals("INCOME_TAX_REFUND")) return CategoryHint.GOVERNMENT;
        if (d.equals("GOVERNMENT_AND_NON_PROFIT_DONATIONS")) return CategoryHint.GIFTS;
        if (d.equals("ENTERTAINMENT_TV_AND_MOVIES") || d.equals("ENTERTAINMENT_MUSIC_AND_AUDIO")) {
            return CategoryHint.SUBSCRIPTIONS;
        }
        if (primary == null) return null;
        return switch (primary) {
            case "INCOME" -> CategoryHint.OTHER_INCOME;
            case "TRANSFER_IN", "TRANSFER_OUT" -> CategoryHint.TRANSFER;
            case "LOAN_PAYMENTS" -> CategoryHint.DEBT_PAYMENT;
            case "FOOD_AND_DRINK" -> CategoryHint.DINING;
            case "TRANSPORTATION", "TRAVEL" -> CategoryHint.TRANSPORTATION;
            case "MEDICAL", "PERSONAL_CARE" -> CategoryHint.HEALTH;
            case "GENERAL_MERCHANDISE", "HOME_IMPROVEMENT" -> CategoryHint.SHOPPING;
            case "ENTERTAINMENT" -> CategoryHint.ENTERTAINMENT;
            case "RENT_AND_UTILITIES" -> CategoryHint.UTILITIES;
            case "GOVERNMENT_AND_NON_PROFIT" -> CategoryHint.GOVERNMENT;
            default -> CategoryHint.OTHER;
        };
    }
}
