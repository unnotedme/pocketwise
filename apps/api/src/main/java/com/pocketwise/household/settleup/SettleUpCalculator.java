package com.pocketwise.household.settleup;

import com.pocketwise.common.money.MoneyMath;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Who owes whom for shared spending. Each shared purchase is split equally between the people who were in
 * the household then (see {@link Member#shares}; the payer always counts); a shared refund is split the same way in reverse.
 * Recorded settle-up payments move money between two people. Pure: no database.
 */
public final class SettleUpCalculator {

    /**
     * A membership: when it started and ended ({@code endedAt} null while still a member), with the local dates
     * of both. A member shares a purchase dated after the day they joined (up to the day they left), or one
     * entered while they were a member - so purchases already entered on the day someone joins aren't theirs.
     */
    public record Member(UUID userId, Instant joinedAt, LocalDate joinedOn, Instant endedAt, LocalDate endedOn) {
        boolean shares(LocalDate date, Instant recordedAt) {
            boolean onDate = date.isAfter(joinedOn) && (endedOn == null || !date.isAfter(endedOn));
            boolean whenRecorded = recordedAt != null && !recordedAt.isBefore(joinedAt)
                    && (endedAt == null || recordedAt.isBefore(endedAt));
            return onDate || whenRecorded;
        }
    }

    /**
     * {@code amount} positive for spending, negative for a refund. {@code recordedAt}: when it was entered.
     */
    public record Shared(UUID paidBy, LocalDate date, Instant recordedAt, BigDecimal amount) {}

    public record Settlement(UUID from, UUID to, BigDecimal amount) {}

    /** {@code net}: positive means the others owe this person; negative means this person owes. */
    public record Balance(UUID userId, BigDecimal paid, BigDecimal share, BigDecimal settledOut, BigDecimal settledIn,
            BigDecimal net) {}

    public record Payment(UUID from, UUID to, BigDecimal amount) {}

    public record Result(List<Balance> balances, List<Payment> suggested) {}

    private SettleUpCalculator() {}

    public static Result calculate(List<Member> members, List<Shared> spending, List<Settlement> settlements) {
        Map<UUID, BigDecimal[]> t = new LinkedHashMap<>(); // paid, share, settledOut, settledIn
        List<Member> ordered = members.stream().sorted(Comparator.comparing(Member::userId)).toList();
        ordered.forEach(m -> t.putIfAbsent(m.userId(), zeros()));
        for (Shared s : spending) {
            t.computeIfAbsent(s.paidBy(), k -> zeros())[0] = t.get(s.paidBy())[0].add(s.amount());
            List<UUID> sharers = new ArrayList<>(ordered.stream()
                    .filter(m -> m.shares(s.date(), s.recordedAt()))
                    .map(Member::userId).distinct().toList());
            if (!sharers.contains(s.paidBy())) {
                sharers.add(s.paidBy());
            }
            BigDecimal[] parts = MoneyMath.splitEvenly(s.amount().abs(), sharers.size());
            for (int i = 0; i < sharers.size(); i++) {
                BigDecimal part = s.amount().signum() < 0 ? parts[i].negate() : parts[i];
                BigDecimal[] row = t.computeIfAbsent(sharers.get(i), k -> zeros());
                row[1] = row[1].add(part);
            }
        }
        for (Settlement s : settlements) {
            t.computeIfAbsent(s.from(), k -> zeros())[2] = t.get(s.from())[2].add(s.amount());
            t.computeIfAbsent(s.to(), k -> zeros())[3] = t.get(s.to())[3].add(s.amount());
        }
        List<Balance> balances = new ArrayList<>();
        t.forEach((id, r) -> balances.add(new Balance(id, r[0], r[1], r[2], r[3], r[0].subtract(r[1]).add(r[2]).subtract(r[3]))));
        return new Result(balances, suggest(balances));
    }

    /** The fewest simple payments that settle everyone: the largest debt pays the largest credit first. */
    static List<Payment> suggest(List<Balance> balances) {
        List<UUID> ids = new ArrayList<>();
        List<BigDecimal> nets = new ArrayList<>();
        balances.forEach(b -> {
            ids.add(b.userId());
            nets.add(b.net());
        });
        List<Payment> out = new ArrayList<>();
        for (int guard = 0; guard < balances.size() * 2; guard++) {
            int debtor = -1;
            int creditor = -1;
            for (int i = 0; i < nets.size(); i++) {
                if (nets.get(i).signum() < 0 && (debtor < 0 || nets.get(i).compareTo(nets.get(debtor)) < 0)) debtor = i;
                if (nets.get(i).signum() > 0 && (creditor < 0 || nets.get(i).compareTo(nets.get(creditor)) > 0)) creditor = i;
            }
            if (debtor < 0 || creditor < 0) {
                break;
            }
            BigDecimal amount = nets.get(debtor).negate().min(nets.get(creditor));
            out.add(new Payment(ids.get(debtor), ids.get(creditor), amount));
            nets.set(debtor, nets.get(debtor).add(amount));
            nets.set(creditor, nets.get(creditor).subtract(amount));
        }
        return out;
    }

    private static BigDecimal[] zeros() {
        return new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};
    }
}
