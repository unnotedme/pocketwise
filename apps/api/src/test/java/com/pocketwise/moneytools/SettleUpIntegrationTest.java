package com.pocketwise.moneytools;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.pocketwise.household.settleup.SettleUpCalculator;
import com.pocketwise.household.settleup.SettleUpCalculator.Member;
import com.pocketwise.household.settleup.SettleUpCalculator.Result;
import com.pocketwise.household.settleup.SettleUpCalculator.Shared;
import com.pocketwise.support.IntegrationTest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

@IntegrationTest
class SettleUpIntegrationTest extends MoneyToolsTestBase {

    static final String SHARED = "\"ownership\":\"SHARED\"";

    void join(Person owner, Person member) throws Exception {
        call(post("/api/v1/household/invitations"), owner, "{\"email\":\"" + member.email() + "\"}")
                .andExpect(status().isCreated());
        String invites = body(call(get("/api/v1/household"), member, null));
        call(post("/api/v1/household-invitations/" + JsonPath.read(invites, "$.invitations[0].id") + "/accept"), member,
                null).andExpect(status().isOk());
    }

    static java.time.Instant at(LocalDate d) {
        return d.atTime(12, 0).toInstant(java.time.ZoneOffset.UTC);
    }

    static Member member(UUID id, LocalDate joined) {
        return new Member(id, joined.atStartOfDay().toInstant(java.time.ZoneOffset.UTC), joined, null, null);
    }

    @Test
    void calculatorSplitsByMembershipAndPennies() {
        UUID a = UUID.fromString("00000000-0000-0000-0000-00000000000a");
        UUID b = UUID.fromString("00000000-0000-0000-0000-00000000000b");
        UUID c = UUID.fromString("00000000-0000-0000-0000-00000000000c");
        LocalDate jan = LocalDate.of(2026, 1, 1);
        List<Member> members = List.of(member(a, jan), member(b, jan), member(c, jan.plusMonths(6))); // C joined in July
        Result r = SettleUpCalculator.calculate(members, List.of(
                new Shared(a, jan.plusDays(10), at(jan.plusDays(10)), new BigDecimal("100.00")),   // A and B
                new Shared(b, jan.plusMonths(7), at(jan.plusMonths(7)), new BigDecimal("10.00"))), // all three
                List.of());
        // A paid 100, share 50 + 3.34 → +46.66; B paid 10, share 50 + 3.33 → −43.33; C share 3.33 → −3.33.
        assertThat(r.balances()).extracting(b2 -> b2.net().toPlainString()).containsExactly("46.66", "-43.33", "-3.33");
        assertThat(r.suggested()).hasSize(2);
        assertThat(r.suggested().get(0).from()).isEqualTo(b);
        assertThat(r.suggested().get(0).amount()).isEqualByComparingTo("43.33");
        // A purchase entered after C joined but dated before is shared with C too.
        Result backdated = SettleUpCalculator.calculate(members, List.of(
                new Shared(a, jan.plusDays(3), at(jan.plusMonths(8)), new BigDecimal("90.00"))), List.of());
        assertThat(backdated.balances()).extracting(b2 -> b2.net().toPlainString()).containsExactly("60.00", "-30.00", "-30.00");
    }

    @Test
    void sharedSpendingSettlementsAndPrivacy() throws Exception {
        Person alex = register("Alex");
        Person blair = register("Blair");
        Person casey = register("Casey");
        call(post("/api/v1/household"), alex, "{\"name\":\"Home\"}").andExpect(status().isCreated());
        join(alex, blair);

        tx(alex, "Groceries", "120.00", "DEBIT", today().minusDays(2), GROCERIES, SHARED);
        tx(blair, "Internet", "60.00", "DEBIT", today().minusDays(1), UTILITIES, SHARED);
        tx(alex, "Grocery refund", "20.00", "CREDIT", today(), GROCERIES, SHARED);
        tx(alex, "Private lunch", "15.00", "DEBIT", today(), DINING, null); // not shared

        String s = body(call(get("/api/v1/household/settle-up"), blair, null).andExpect(status().isOk()));
        assertThat((Integer) JsonPath.read(s, "$.sharedTransactionCount")).isEqualTo(3);
        assertThat((String) JsonPath.read(s, "$.members[0].name")).isEqualTo("Blair"); // you first
        assertThat((String) JsonPath.read(s, "$.members[0].net")).isEqualTo("-20.00"); // paid 60, share 80
        assertThat((String) JsonPath.read(s, "$.members[1].net")).isEqualTo("20.00");
        assertThat((String) JsonPath.read(s, "$.suggested[0].fromName")).isEqualTo("Blair");
        assertThat((String) JsonPath.read(s, "$.suggested[0].toName")).isEqualTo("Alex");
        assertThat((String) JsonPath.read(s, "$.suggested[0].amount")).isEqualTo("20.00");

        String settlement = JsonPath.read(body(call(post("/api/v1/household/settlements"), blair, """
                {"fromUserId":"%s","toUserId":"%s","amount":"20.00","note":"e-Transfer"}"""
                .formatted(blair.id(), alex.id())).andExpect(status().isCreated())), "$.id");
        call(get("/api/v1/household/settle-up"), alex, null)
                .andExpect(jsonPath("$.members[0].net").value("0.00"))
                .andExpect(jsonPath("$.suggested.length()").value(0))
                .andExpect(jsonPath("$.recentSettlements[0].note").value("e-Transfer"))
                .andExpect(jsonPath("$.recentSettlements[0].canDelete").value(true));

        // Rules: two different members, one of them you; positive amount; not in the future.
        call(post("/api/v1/household/settlements"), blair, """
                {"fromUserId":"%s","toUserId":"%s","amount":"5.00"}""".formatted(blair.id(), casey.id()))
                .andExpect(status().isBadRequest());
        call(post("/api/v1/household/settlements"), blair, """
                {"fromUserId":"%s","toUserId":"%s","amount":"5.00"}""".formatted(blair.id(), blair.id()))
                .andExpect(status().isBadRequest());
        call(post("/api/v1/household/settlements"), blair, """
                {"fromUserId":"%s","toUserId":"%s","amount":"0.00"}""".formatted(blair.id(), alex.id()))
                .andExpect(status().isBadRequest());
        call(post("/api/v1/household/settlements"), blair, """
                {"fromUserId":"%s","toUserId":"%s","amount":"5.00","settledOn":"%s"}"""
                .formatted(blair.id(), alex.id(), today().plusDays(1))).andExpect(status().isBadRequest());

        // Someone outside the household sees nothing and can't delete.
        call(get("/api/v1/household/settle-up"), casey, null).andExpect(status().is4xxClientError());
        call(delete("/api/v1/household/settlements/" + settlement), casey, null).andExpect(status().is4xxClientError());

        // A third member joins: they don't owe for spending from before they joined.
        join(alex, casey);
        call(post("/api/v1/household/settlements"), casey, """
                {"fromUserId":"%s","toUserId":"%s","amount":"5.00"}""".formatted(alex.id(), blair.id()))
                .andExpect(status().isForbidden());
        call(get("/api/v1/household/settle-up"), casey, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.members[0].name").value("Casey"))
                .andExpect(jsonPath("$.members[0].net").value("0.00"))
                .andExpect(jsonPath("$.recentSettlements[0].canDelete").value(false));

        call(delete("/api/v1/household/settlements/" + settlement), alex, null).andExpect(status().isNoContent());
        call(get("/api/v1/household/settle-up"), alex, null).andExpect(jsonPath("$.members[0].net").value("20.00"));
    }
}
