package com.pocketwise.recurringcharge;

import com.pocketwise.bill.dto.BillResponse;
import com.pocketwise.bill.service.BillService;
import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.common.time.UserDates;
import com.pocketwise.recurringcharge.RecurringDetector.Charge;
import com.pocketwise.recurringcharge.RecurringDetector.Suggestion;
import com.pocketwise.user.entity.User;
import com.pocketwise.user.service.UserService;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Suggests bills from repeating charges the person hasn't set up as bills yet. */
@Service
public class RecurringChargeService {

    static final int LOOKBACK_DAYS = 400;

    private final UserService users;
    private final UserDates dates;
    private final BillService bills;
    private final NamedParameterJdbcTemplate jdbc;

    public RecurringChargeService(UserService users, UserDates dates, BillService bills, NamedParameterJdbcTemplate jdbc) {
        this.users = users;
        this.dates = dates;
        this.bills = bills;
        this.jdbc = jdbc;
    }

    public record SuggestionResponse(String merchantKey, String name, String frequency, String typicalAmount,
            boolean amountVaries, LocalDate lastDate, LocalDate nextDate, int count, UUID categoryId,
            String monthlyEstimate, String currency, List<UUID> transactionIds) {}

    @Transactional(readOnly = true)
    public List<SuggestionResponse> suggestions(UUID userId) {
        User user = users.requireActive(userId);
        LocalDate today = dates.today(user.getTimezone());
        return detect(userId, user.getDefaultCurrency(), today).stream()
                .map(s -> new SuggestionResponse(s.merchantKey(), s.name(), s.frequency().name(),
                        MoneyMath.format(s.typicalAmount()), s.amountVaries(), s.lastDate(), s.nextDate(), s.count(),
                        s.categoryId(), MoneyMath.format(s.monthlyEstimate()), user.getDefaultCurrency(),
                        s.transactionIds().subList(0, Math.min(12, s.transactionIds().size()))))
                .toList();
    }

    /** Also used by the forecast, which counts likely bills that aren't set up yet. */
    @Transactional(readOnly = true)
    public List<Suggestion> detect(UUID userId, String currency, LocalDate today) {
        // Bill payments recorded by Pocketwise (source RECURRING) are already covered by their bill.
        List<Charge> charges = jdbc.query("""
                SELECT id, transaction_date, amount, description, category_id FROM transactions
                WHERE owner_user_id = :userId AND deleted_at IS NULL AND direction = 'DEBIT' AND currency = :currency
                  AND source <> 'RECURRING' AND transaction_date BETWEEN :from AND :today
                """, Map.of("userId", userId, "currency", currency, "from", today.minusDays(LOOKBACK_DAYS), "today", today),
                (rs, i) -> new Charge(rs.getObject(1, UUID.class), rs.getObject(2, LocalDate.class), rs.getBigDecimal(3),
                        rs.getString(4), rs.getObject(5, UUID.class)));
        Set<String> dismissed = new HashSet<>(jdbc.queryForList(
                "SELECT merchant_key FROM recurring_dismissals WHERE owner_user_id = :userId", Map.of("userId", userId),
                String.class));
        List<String> billNames = bills.list(userId).stream().map(BillResponse::name).toList();
        return RecurringDetector.detect(charges, today, dismissed, billNames);
    }

    @Transactional
    public void dismiss(UUID userId, String merchantKey) {
        String key = merchantKey == null ? "" : merchantKey.strip();
        if (key.isEmpty() || key.length() > 100) {
            throw ApiException.validation("Unknown suggestion");
        }
        jdbc.update("""
                INSERT INTO recurring_dismissals (owner_user_id, merchant_key) VALUES (:userId, :key)
                ON CONFLICT DO NOTHING""", Map.of("userId", userId, "key", key));
    }

    @Transactional
    public void restore(UUID userId, String merchantKey) {
        jdbc.update("DELETE FROM recurring_dismissals WHERE owner_user_id = :userId AND merchant_key = :key",
                Map.of("userId", userId, "key", merchantKey == null ? "" : merchantKey.strip()));
    }
}
