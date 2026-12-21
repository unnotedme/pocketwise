package com.pocketwise.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.pocketwise.support.IntegrationTest;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@IntegrationTest
class ReportIntegrationTest {

    static final String PASSWORD = "correct-horse-battery";
    static final String GROCERIES = "00000000-0000-4000-8000-000000000103";
    static final String DINING = "00000000-0000-4000-8000-000000000104";
    static final String HOUSING = "00000000-0000-4000-8000-000000000101";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    record Person(String token, String id, String email) {}

    Person alex;
    LocalDate today;
    YearMonth thisMonth;

    @BeforeEach
    void setUp() throws Exception {
        alex = register("Alex");
        today = LocalDate.now(ZoneId.of("America/Halifax"));
        thisMonth = YearMonth.from(today);
    }

    Person register(String name) throws Exception {
        String email = name.toLowerCase() + "-" + UUID.randomUUID() + "@example.com";
        String body = mvc.perform(post("/api/v1/auth/register").header("X-Client-Type", "mobile")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"email":"%s","password":"%s","displayName":"%s","acceptTerms":true,"timezone":"America/Halifax"}
                                """.formatted(email, PASSWORD, name)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(body, "$.user.id");
        jdbc.update("UPDATE users SET email_verified_at = now() WHERE id = ?::uuid", id);
        return new Person(JsonPath.read(body, "$.accessToken"), id, email);
    }

    ResultActions call(MockHttpServletRequestBuilder req, Person who, String json) throws Exception {
        if (who != null) req.header("Authorization", "Bearer " + who.token());
        if (json != null) req.contentType(MediaType.APPLICATION_JSON).content(json);
        return mvc.perform(req);
    }

    String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    void tx(Person who, String description, String amount, String direction, LocalDate date, String category,
            String ownership) throws Exception {
        call(post("/api/v1/transactions"), who, """
                {"description":"%s","amount":"%s","direction":"%s","transactionDate":"%s"%s%s}
                """.formatted(description, amount, direction, date,
                category == null ? "" : ",\"categoryId\":\"" + category + "\"",
                ownership == null ? "" : ",\"ownership\":\"" + ownership + "\"")).andExpect(status().isCreated());
    }

    @Test
    void incomeVsExpensesByMonthWithRefundsAndTransfersHandled() throws Exception {
        LocalDate lastMonth = thisMonth.minusMonths(1).atDay(10);
        tx(alex, "Paycheque", "2000.00", "CREDIT", lastMonth, null, null);
        tx(alex, "Rent", "1200.00", "DEBIT", lastMonth, HOUSING, null);
        tx(alex, "Groceries", "150.00", "DEBIT", thisMonth.atDay(1), GROCERIES, null);
        tx(alex, "Grocery refund", "20.00", "CREDIT", thisMonth.atDay(1), GROCERIES, null); // a refund, not income
        tx(alex, "Dinner", "60.00", "DEBIT", thisMonth.atDay(1), DINING, null);
        tx(alex, "Old", "999.00", "DEBIT", thisMonth.minusMonths(7).atDay(1), DINING, null); // outside the window

        String r = body(call(get("/api/v1/reports?months=3"), alex, null).andExpect(status().isOk()));
        assertThat(JsonPath.<String>read(r, "$.currency")).isEqualTo("CAD");
        assertThat(JsonPath.<Boolean>read(r, "$.hasData")).isTrue();
        assertThat(JsonPath.<List<String>>read(r, "$.months[*].month")).containsExactly(
                thisMonth.minusMonths(2).toString(), thisMonth.minusMonths(1).toString(), thisMonth.toString());
        assertThat(JsonPath.<List<String>>read(r, "$.months[*].spent")).containsExactly("0.00", "1200.00", "190.00");
        assertThat(JsonPath.<List<String>>read(r, "$.months[*].income")).containsExactly("0.00", "2000.00", "0.00");
        assertThat(JsonPath.<List<String>>read(r, "$.months[*].net")).containsExactly("0.00", "800.00", "-190.00");
        assertThat(JsonPath.<List<Boolean>>read(r, "$.months[*].partial")).containsExactly(false, false, true);

        // This month's categories: groceries 130 (150 − 20 refund), dining 60.
        assertThat(JsonPath.<List<String>>read(r, "$.categories[*].name")).containsExactly("Groceries", "Dining out");
        assertThat(JsonPath.<List<String>>read(r, "$.categories[*].amount")).containsExactly("130.00", "60.00");
        assertThat(JsonPath.<List<Integer>>read(r, "$.categories[*].percent")).containsExactly(68, 32);

        // Trends: biggest categories over the window, month by month.
        assertThat(JsonPath.<List<String>>read(r, "$.trends[*].name")).containsExactly("Housing", "Groceries", "Dining out");
        assertThat(JsonPath.<List<String>>read(r, "$.trends[0].amounts")).containsExactly("0.00", "1200.00", "0.00");
    }

    @Test
    void earlierMonthAndValidation() throws Exception {
        tx(alex, "Rent", "1200.00", "DEBIT", thisMonth.minusMonths(1).atDay(3), HOUSING, null);
        String r = body(call(get("/api/v1/reports?months=1&month=" + thisMonth.minusMonths(1)), alex, null)
                .andExpect(status().isOk()));
        assertThat(JsonPath.<String>read(r, "$.month")).isEqualTo(thisMonth.minusMonths(1).toString());
        assertThat(JsonPath.<List<String>>read(r, "$.categories[*].name")).containsExactly("Housing");
        assertThat(JsonPath.<List<Boolean>>read(r, "$.months[*].partial")).containsExactly(false);

        call(get("/api/v1/reports?months=0"), alex, null).andExpect(status().isBadRequest());
        call(get("/api/v1/reports?months=25"), alex, null).andExpect(status().isBadRequest());
        call(get("/api/v1/reports?month=" + thisMonth.plusMonths(1)), alex, null).andExpect(status().isBadRequest());
        call(get("/api/v1/reports?month=2026-13"), alex, null).andExpect(status().isBadRequest());
        call(get("/api/v1/reports"), null, null).andExpect(status().isUnauthorized());
    }

    @Test
    void emptyReportSaysSo() throws Exception {
        call(get("/api/v1/reports"), alex, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.hasData").value(false))
                .andExpect(jsonPath("$.months.length()").value(6))
                .andExpect(jsonPath("$.categories.length()").value(0))
                .andExpect(jsonPath("$.ownership.yourPrivate").value("0.00"))
                .andExpect(jsonPath("$.ownership.householdShared").doesNotExist());
    }

    @Test
    void onlyYourOwnDataAndOneCurrency() throws Exception {
        Person blair = register("Blair");
        tx(blair, "Blair's groceries", "500.00", "DEBIT", today, GROCERIES, null);
        call(post("/api/v1/transactions"), alex, """
                {"description":"Trip","amount":"80.00","currency":"USD","transactionDate":"%s"}""".formatted(today))
                .andExpect(status().isCreated());
        String r = body(call(get("/api/v1/reports?months=1"), alex, null));
        assertThat(JsonPath.<List<String>>read(r, "$.months[*].spent")).containsExactly("0.00");
        assertThat(JsonPath.<Boolean>read(r, "$.otherCurrenciesExcluded")).isTrue();
    }

    @Test
    void privateVersusShared() throws Exception {
        Person blair = register("Blair");
        call(post("/api/v1/household"), alex, "{\"name\":\"Home\"}").andExpect(status().isCreated());
        call(post("/api/v1/household/invitations"), alex, "{\"email\":\"" + blair.email() + "\"}")
                .andExpect(status().isCreated());
        String invitationId = JsonPath.read(body(call(get("/api/v1/household"), blair, null)), "$.invitations[0].id");
        call(post("/api/v1/household-invitations/" + invitationId + "/accept"), blair, null).andExpect(status().isOk());

        tx(alex, "Gift", "40.00", "DEBIT", today, null, "PRIVATE");
        tx(alex, "Groceries", "100.00", "DEBIT", today, GROCERIES, "SHARED");
        tx(blair, "Hydro", "90.00", "DEBIT", today, null, "SHARED");
        tx(blair, "Blair's secret", "300.00", "DEBIT", today, null, "PRIVATE");

        String r = body(call(get("/api/v1/reports?months=1"), alex, null));
        assertThat(JsonPath.<String>read(r, "$.ownership.yourPrivate")).isEqualTo("40.00");
        assertThat(JsonPath.<String>read(r, "$.ownership.yourShared")).isEqualTo("100.00");
        assertThat(JsonPath.<String>read(r, "$.ownership.householdShared")).isEqualTo("190.00"); // never Blair's private
        assertThat(JsonPath.<String>read(r, "$.ownership.householdName")).isEqualTo("Home");
        assertThat(JsonPath.<List<String>>read(r, "$.categories[*].name")).containsExactly("Groceries", "Uncategorized");
    }
}
