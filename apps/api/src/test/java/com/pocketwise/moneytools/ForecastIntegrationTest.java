package com.pocketwise.moneytools;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.pocketwise.forecast.ForecastEngine;
import com.pocketwise.forecast.ForecastEngine.Event;
import com.pocketwise.forecast.ForecastEngine.EventType;
import com.pocketwise.forecast.ForecastEngine.Projection;
import com.pocketwise.support.IntegrationTest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

@IntegrationTest
class ForecastIntegrationTest extends MoneyToolsTestBase {

    @Test
    void engineCountsOverdueItemsTodayAndEverydaySpendingFromTomorrow() {
        LocalDate t = LocalDate.of(2026, 12, 21);
        Projection p = ForecastEngine.project(new BigDecimal("500.00"), t, t.plusDays(4), List.of(
                new Event(t.minusDays(3), EventType.BILL, "Water", new BigDecimal("-40.00"), true),
                new Event(t.plusDays(2), EventType.BILL, "Phone", new BigDecimal("-55.00"), false),
                new Event(t.plusDays(3), EventType.INCOME, "Pay", new BigDecimal("1000.00"), false),
                new Event(t.plusDays(30), EventType.BILL, "Beyond the horizon", new BigDecimal("-999.00"), false)),
                new BigDecimal("10.00"));
        assertThat(p.days()).hasSize(5);
        assertThat(p.days().get(0).balance()).isEqualByComparingTo("460.00"); // overdue water today, no everyday yet
        assertThat(p.days().get(1).balance()).isEqualByComparingTo("450.00");
        assertThat(p.days().get(2).balance()).isEqualByComparingTo("385.00");
        assertThat(p.lowestBalance()).isEqualByComparingTo("385.00");
        assertThat(p.lowestDate()).isEqualTo(t.plusDays(2));
        assertThat(p.days().get(3).balance()).isEqualByComparingTo("1375.00");
        assertThat(p.firstBelowZero()).isNull();
    }

    /** $1,000 in the bank, a $300 bill in 5 days, $2,000 pay in 10 days, $200 still to save this month. */
    Person setUp() throws Exception {
        Person alex = register("Alex");
        account(alex, "Everyday", "1000.00");
        call(post("/api/v1/bills"), alex, """
                {"name":"Rent share","amount":"300.00","schedule":{"frequency":"MONTHLY","startDate":"%s"}}
                """.formatted(today().plusDays(5))).andExpect(status().isCreated());
        call(post("/api/v1/income-sources"), alex, """
                {"name":"Paycheque","type":"EMPLOYMENT","amount":"2000.00","categoryId":"%s",
                 "schedule":{"frequency":"BIWEEKLY","startDate":"%s"}}
                """.formatted(SALARY, today().plusDays(10))).andExpect(status().isCreated());
        call(post("/api/v1/savings-goals"), alex, """
                {"name":"Cushion","targetAmount":"200.00","plannedMonthlyContribution":"200.00"}
                """).andExpect(status().isCreated());
        return alex;
    }

    @Test
    void forecastShowsTheLowestPointBeforePayday() throws Exception {
        Person alex = setUp();
        String f = body(call(get("/api/v1/forecast?days=30"), alex, null).andExpect(status().isOk()));
        assertThat((Boolean) JsonPath.read(f, "$.available")).isTrue();
        assertThat((String) JsonPath.read(f, "$.startingBalance")).isEqualTo("1000.00");
        assertThat((Object) JsonPath.read(f, "$.everydayPerDay")).isNull(); // no history yet
        assertThat((List<?>) JsonPath.read(f, "$.days")).hasSize(31);
        assertThat((String) JsonPath.read(f, "$.days[0].balance")).isEqualTo("800.00"); // planned savings come out today
        assertThat((String) JsonPath.read(f, "$.days[5].balance")).isEqualTo("500.00");
        assertThat((String) JsonPath.read(f, "$.days[5].events[0].label")).isEqualTo("Rent share");
        assertThat((String) JsonPath.read(f, "$.days[10].balance")).isEqualTo("2500.00");
        assertThat((String) JsonPath.read(f, "$.lowestBeforePayday")).isEqualTo("500.00");
        assertThat((String) JsonPath.read(f, "$.lowestBeforePaydayDate")).isEqualTo(today().plusDays(5).toString());
        assertThat((String) JsonPath.read(f, "$.nextPayday")).isEqualTo(today().plusDays(10).toString());
        assertThat((Object) JsonPath.read(f, "$.firstBelowZero")).isNull();

        call(get("/api/v1/forecast?days=3"), alex, null).andExpect(status().isBadRequest());
        Person sam = register("Sam");
        call(get("/api/v1/forecast"), sam, null).andExpect(status().isOk()).andExpect(jsonPath("$.available").value(false));
    }

    @Test
    void everydaySpendingIsEstimatedFromHistoryLeavingOutBills() throws Exception {
        Person alex = setUp();
        // 30 days of history: $300 of everyday spending, a $50 refund, and a monthly subscription that's scheduled.
        tx(alex, "Groceries", "200.00", "DEBIT", today().minusDays(29), GROCERIES, null);
        tx(alex, "Dinner", "150.00", "DEBIT", today().minusDays(10), DINING, null);
        tx(alex, "Grocery refund", "50.00", "CREDIT", today().minusDays(9), GROCERIES, null);
        tx(alex, "A paycheque", "900.00", "CREDIT", today().minusDays(8), SALARY, null); // income isn't spending
        String f = body(call(get("/api/v1/forecast?days=14"), alex, null).andExpect(status().isOk()));
        assertThat((String) JsonPath.read(f, "$.everydayPerDay")).isEqualTo("10.00"); // $300 over 30 days
        assertThat((String) JsonPath.read(f, "$.days[1].everyday")).isEqualTo("10.00");

        String without = body(call(get("/api/v1/forecast?days=14&everyday=false"), alex, null).andExpect(status().isOk()));
        assertThat((Object) JsonPath.read(without, "$.everydayPerDay")).isNull();
        assertThat((Boolean) JsonPath.read(without, "$.includesEveryday")).isFalse();
    }

    @Test
    void canIAffordThis() throws Exception {
        Person alex = setUp();
        String ok = body(call(post("/api/v1/forecast/afford"), alex, """
                {"amount":"400.00","description":"New tires","includeEveryday":false}""").andExpect(status().isOk()));
        assertThat((String) JsonPath.read(ok, "$.verdict")).isEqualTo("COMFORTABLE");
        assertThat((String) JsonPath.read(ok, "$.lowestWith")).isEqualTo("100.00");
        assertThat((String) JsonPath.read(ok, "$.availableToSpend")).isEqualTo("500.00");
        assertThat((String) JsonPath.read(ok, "$.availableAfter")).isEqualTo("100.00");

        String tight = body(call(post("/api/v1/forecast/afford"), alex, """
                {"amount":"450.00","includeEveryday":false}""").andExpect(status().isOk()));
        assertThat((String) JsonPath.read(tight, "$.verdict")).isEqualTo("TIGHT");
        assertThat((String) JsonPath.read(tight, "$.betterDate")).isEqualTo(today().plusDays(10).toString());

        String savings = body(call(post("/api/v1/forecast/afford"), alex, """
                {"amount":"600.00","includeEveryday":false}""").andExpect(status().isOk()));
        assertThat((String) JsonPath.read(savings, "$.verdict")).isEqualTo("ONLY_BY_PAUSING_SAVINGS");

        String shortOf = body(call(post("/api/v1/forecast/afford"), alex, """
                {"amount":"1000.00","includeEveryday":false}""").andExpect(status().isOk()));
        assertThat((String) JsonPath.read(shortOf, "$.verdict")).isEqualTo("SHORT");
        assertThat((String) JsonPath.read(shortOf, "$.shortfall")).isEqualTo("500.00");
        assertThat((String) JsonPath.read(shortOf, "$.firstBelowZero")).isEqualTo(today().toString());
        assertThat((String) JsonPath.read(shortOf, "$.betterDate")).isEqualTo(today().plusDays(10).toString());

        // After payday the same purchase is fine, and it no longer comes out of this pay period's available amount.
        String later = body(call(post("/api/v1/forecast/afford"), alex, """
                {"amount":"1000.00","date":"%s","includeEveryday":false}""".formatted(today().plusDays(10)))
                .andExpect(status().isOk()));
        assertThat((String) JsonPath.read(later, "$.verdict")).isEqualTo("COMFORTABLE");
        assertThat((Object) JsonPath.read(later, "$.availableAfter")).isNull();

        call(post("/api/v1/forecast/afford"), alex, """
                {"amount":"10.00","date":"%s"}""".formatted(today().minusDays(1))).andExpect(status().isBadRequest());
        call(post("/api/v1/forecast/afford"), alex, """
                {"amount":"-5"}""").andExpect(status().isBadRequest());
    }
}
