package com.pocketwise.household.settleup;

import com.pocketwise.audit.service.AuditAction;
import com.pocketwise.audit.service.AuditService;
import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.error.ErrorCode;
import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.common.time.UserDates;
import com.pocketwise.household.entity.Household;
import com.pocketwise.household.repository.HouseholdRepository;
import com.pocketwise.household.service.HouseholdAccess;
import com.pocketwise.household.service.HouseholdAccess.Membership;
import com.pocketwise.household.settleup.SettleUpCalculator.Balance;
import com.pocketwise.household.settleup.SettleUpCalculator.Member;
import com.pocketwise.household.settleup.SettleUpCalculator.Result;
import com.pocketwise.household.settleup.SettleUpCalculator.Settlement;
import com.pocketwise.household.settleup.SettleUpCalculator.Shared;
import com.pocketwise.household.settleup.SettleUpDtos.MemberBalance;
import com.pocketwise.household.settleup.SettleUpDtos.SettleUpResponse;
import com.pocketwise.household.settleup.SettleUpDtos.SettlementRequest;
import com.pocketwise.household.settleup.SettleUpDtos.SettlementResponse;
import com.pocketwise.household.settleup.SettleUpDtos.SuggestedPayment;
import com.pocketwise.user.entity.User;
import com.pocketwise.user.service.UserService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Shared-spending balances between household members, and the payments they record to settle up. */
@Service
public class SettleUpService {

    static final BigDecimal MAX_SETTLEMENT = new BigDecimal("1000000.00");

    private final HouseholdAccess access;
    private final HouseholdRepository households;
    private final UserService users;
    private final UserDates dates;
    private final AuditService audit;
    private final NamedParameterJdbcTemplate jdbc;
    private final Clock clock;

    public SettleUpService(HouseholdAccess access, HouseholdRepository households, UserService users, UserDates dates,
            AuditService audit, NamedParameterJdbcTemplate jdbc, Clock clock) {
        this.access = access;
        this.households = households;
        this.users = users;
        this.dates = dates;
        this.audit = audit;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    private record Person(UUID id, String name, boolean current) {}

    @Transactional(readOnly = true)
    public SettleUpResponse settleUp(UUID userId) {
        User user = users.requireActive(userId);
        Membership m = access.requireMembership(userId);
        Household h = households.findById(m.householdId()).orElseThrow(ApiException::notFound);
        Map<String, Object> p = Map.of("h", h.getId(), "cur", h.getCurrency(), "tz", user.getTimezone());

        List<Member> members = jdbc.query("""
                SELECT user_id, joined_at, (joined_at AT TIME ZONE :tz)::date, ended_at, (ended_at AT TIME ZONE :tz)::date
                FROM household_members WHERE household_id = :h""", p,
                (rs, i) -> new Member(rs.getObject(1, UUID.class), instant(rs.getTimestamp(2)),
                        rs.getObject(3, LocalDate.class), instant(rs.getTimestamp(4)), rs.getObject(5, LocalDate.class)));
        List<Shared> spending = jdbc.query("""
                SELECT t.owner_user_id, t.transaction_date, t.created_at,
                       CASE WHEN t.direction = 'DEBIT' THEN t.amount ELSE -t.amount END
                FROM transactions t LEFT JOIN categories c ON c.id = t.category_id
                WHERE t.household_id = :h AND t.ownership = 'SHARED' AND t.deleted_at IS NULL AND t.currency = :cur
                  AND (t.direction = 'DEBIT' OR (t.direction = 'CREDIT' AND c.kind = 'EXPENSE'))""", p,
                (rs, i) -> new Shared(rs.getObject(1, UUID.class), rs.getObject(2, LocalDate.class),
                        instant(rs.getTimestamp(3)), rs.getBigDecimal(4)));
        List<Settlement> settlements = jdbc.query("""
                SELECT from_user_id, to_user_id, amount FROM household_settlements
                WHERE household_id = :h AND deleted_at IS NULL AND currency = :cur""", p,
                (rs, i) -> new Settlement(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getBigDecimal(3)));

        Result r = SettleUpCalculator.calculate(members, spending, settlements);
        Map<UUID, Person> people = people(h.getId());
        List<MemberBalance> balances = r.balances().stream()
                .map(b -> balance(b, people))
                // Former members are shown only while something is still owed either way.
                .filter(b -> b.currentMember() || new BigDecimal(b.net()).signum() != 0)
                .sorted(Comparator.comparing((MemberBalance b) -> !b.userId().equals(userId))
                        .thenComparing(MemberBalance::name))
                .toList();
        List<SuggestedPayment> suggested = r.suggested().stream()
                .map(s -> new SuggestedPayment(s.from(), name(people, s.from()), s.to(), name(people, s.to()),
                        MoneyMath.format(s.amount())))
                .toList();
        return new SettleUpResponse(h.getCurrency(), spending.size(), balances, suggested, recent(userId, h.getId(), people));
    }

    @Transactional
    public SettlementResponse record(UUID userId, SettlementRequest r, String ip) {
        User user = users.requireActive(userId);
        Membership m = access.requireMembership(userId);
        Household h = households.findById(m.householdId()).orElseThrow(ApiException::notFound);
        Map<UUID, Person> people = people(h.getId());
        if (!people.containsKey(r.fromUserId()) || !people.containsKey(r.toUserId())) {
            throw ApiException.validation("Both people must be members of your household");
        }
        if (r.fromUserId().equals(r.toUserId())) {
            throw ApiException.validation("Choose two different people");
        }
        if (!userId.equals(r.fromUserId()) && !userId.equals(r.toUserId())) {
            throw new ApiException(ErrorCode.FORBIDDEN, "You can record payments you made or received");
        }
        BigDecimal amount = MoneyMath.parse(r.amount().strip());
        if (amount.signum() <= 0 || amount.compareTo(MAX_SETTLEMENT) > 0) {
            throw ApiException.validation("Enter an amount between 0.01 and 1,000,000.00");
        }
        LocalDate today = dates.today(user.getTimezone());
        LocalDate on = r.settledOn() == null ? today : r.settledOn();
        if (on.isAfter(today) || on.isBefore(today.minusYears(5))) {
            throw ApiException.validation("Choose a date from the last five years, up to today");
        }
        String note = r.note() == null || r.note().isBlank() ? null : r.note().strip();
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO household_settlements (id, household_id, from_user_id, to_user_id, amount, currency, settled_on,
                    note, recorded_by_user_id, created_at)
                VALUES (:id, :h, :from, :to, :amount, :cur, :on, :note, :by, :now)""",
                new org.springframework.jdbc.core.namedparam.MapSqlParameterSource().addValue("id", id)
                        .addValue("h", h.getId()).addValue("from", r.fromUserId()).addValue("to", r.toUserId())
                        .addValue("amount", amount).addValue("cur", h.getCurrency()).addValue("on", on)
                        .addValue("note", note).addValue("by", userId)
                        .addValue("now", java.sql.Timestamp.from(clock.instant())));
        audit.record(AuditAction.HOUSEHOLD_SETTLEMENT_RECORDED, userId, "household_settlement", id, Map.of(), ip);
        return new SettlementResponse(id, r.fromUserId(), name(people, r.fromUserId()), r.toUserId(),
                name(people, r.toUserId()), MoneyMath.format(amount), h.getCurrency(), on, note, userId, true);
    }

    @Transactional
    public void delete(UUID userId, UUID settlementId, String ip) {
        Membership m = access.requireMembership(userId);
        int n = jdbc.update("""
                UPDATE household_settlements SET deleted_at = :now
                WHERE id = :id AND household_id = :h AND deleted_at IS NULL
                  AND :me IN (from_user_id, to_user_id, recorded_by_user_id)""",
                Map.of("now", java.sql.Timestamp.from(clock.instant()), "id", settlementId, "h", m.householdId(),
                        "me", userId));
        if (n == 0) {
            throw ApiException.notFound();
        }
        audit.record(AuditAction.HOUSEHOLD_SETTLEMENT_DELETED, userId, "household_settlement", settlementId, Map.of(), ip);
    }

    private List<SettlementResponse> recent(UUID userId, UUID householdId, Map<UUID, Person> people) {
        return jdbc.query("""
                SELECT id, from_user_id, to_user_id, amount, currency, settled_on, note, recorded_by_user_id
                FROM household_settlements WHERE household_id = :h AND deleted_at IS NULL
                ORDER BY settled_on DESC, created_at DESC LIMIT 20""", Map.of("h", householdId), (rs, i) -> {
            UUID from = rs.getObject(2, UUID.class);
            UUID to = rs.getObject(3, UUID.class);
            UUID by = rs.getObject(8, UUID.class);
            return new SettlementResponse(rs.getObject(1, UUID.class), from, name(people, from), to, name(people, to),
                    MoneyMath.format(rs.getBigDecimal(4)), rs.getString(5), rs.getObject(6, LocalDate.class),
                    rs.getString(7), by, userId.equals(from) || userId.equals(to) || userId.equals(by));
        });
    }

    /** Everyone who has ever been in the household, with whether they still are. */
    private Map<UUID, Person> people(UUID householdId) {
        Map<UUID, Person> out = new HashMap<>();
        Set<UUID> current = new HashSet<>(access.memberIds(householdId));
        jdbc.query("""
                SELECT DISTINCT u.id, CASE WHEN u.deleted_at IS NULL THEN u.display_name END
                FROM household_members hm JOIN users u ON u.id = hm.user_id WHERE hm.household_id = :h""",
                Map.of("h", householdId), rs -> {
                    UUID id = rs.getObject(1, UUID.class);
                    String name = rs.getString(2);
                    out.put(id, new Person(id, name == null ? "Former member" : name, current.contains(id)));
                });
        return out;
    }

    private static java.time.Instant instant(java.sql.Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    private static String name(Map<UUID, Person> people, UUID id) {
        Person p = people.get(id);
        return p == null ? "Former member" : p.name();
    }

    private static MemberBalance balance(Balance b, Map<UUID, Person> people) {
        Person p = people.get(b.userId());
        return new MemberBalance(b.userId(), name(people, b.userId()), p != null && p.current(),
                MoneyMath.format(b.paid()), MoneyMath.format(b.share()), MoneyMath.format(b.settledOut()),
                MoneyMath.format(b.settledIn()), MoneyMath.format(b.net()));
    }
}
