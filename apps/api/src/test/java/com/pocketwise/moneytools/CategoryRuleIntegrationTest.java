package com.pocketwise.moneytools;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.pocketwise.support.IntegrationTest;
import org.junit.jupiter.api.Test;

@IntegrationTest
class CategoryRuleIntegrationTest extends MoneyToolsTestBase {

    String categoryOf(Person who, String txId) throws Exception {
        return JsonPath.read(body(call(get("/api/v1/transactions/" + txId), who, null).andExpect(status().isOk())),
                "$.categoryId");
    }

    @Test
    void newExpensesAreCategorizedByTheLongestMatchingRule() throws Exception {
        Person alex = register("Alex");
        call(post("/api/v1/category-rules"), alex, """
                {"matchText":"  SOBEYS ","categoryId":"%s"}""".formatted(GROCERIES))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.matchText").value("sobeys"))
                .andExpect(jsonPath("$.categoryName").value("Groceries"));
        call(post("/api/v1/category-rules"), alex, """
                {"matchText":"sobeys fuel","categoryId":"%s"}""".formatted(TRANSPORT)).andExpect(status().isCreated());

        String groceries = tx(alex, "Sobeys #432  Halifax", "54.10", "DEBIT", today(), null, null);
        String fuel = tx(alex, "SOBEYS   FUEL 12", "40.00", "DEBIT", today(), null, null);
        String chosen = tx(alex, "Sobeys", "9.99", "DEBIT", today(), DINING, null); // the user's choice wins
        String refund = tx(alex, "Sobeys refund", "5.00", "CREDIT", today(), null, null); // money in: expense rules skip it

        assertThat(categoryOf(alex, groceries)).isEqualTo(GROCERIES);
        assertThat(categoryOf(alex, fuel)).isEqualTo(TRANSPORT);
        assertThat(categoryOf(alex, chosen)).isEqualTo(DINING);
        assertThat(categoryOf(alex, refund)).isNull();
    }

    @Test
    void applyToExistingOnlyFillsUncategorizedMatchesForTheRightDirection() throws Exception {
        Person alex = register("Alex");
        String netflix = tx(alex, "NETFLIX.COM", "16.99", "DEBIT", today().minusDays(30), null, null);
        String older = tx(alex, "Netflix.com 866", "16.99", "DEBIT", today().minusDays(60), null, null);
        String kept = tx(alex, "Netflix gift", "16.99", "DEBIT", today(), DINING, null);
        String credit = tx(alex, "Netflix refund", "16.99", "CREDIT", today(), null, null);
        String percent = tx(alex, "100% juice", "3.00", "DEBIT", today(), null, null);

        call(post("/api/v1/category-rules"), alex, """
                {"matchText":"netflix","categoryId":"%s","applyToExisting":true}""".formatted(SUBSCRIPTIONS))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.appliedCount").value(2));
        assertThat(categoryOf(alex, netflix)).isEqualTo(SUBSCRIPTIONS);
        assertThat(categoryOf(alex, older)).isEqualTo(SUBSCRIPTIONS);
        assertThat(categoryOf(alex, kept)).isEqualTo(DINING);
        assertThat(categoryOf(alex, credit)).isNull();

        // LIKE wildcards in the match text are literal.
        call(post("/api/v1/category-rules"), alex, """
                {"matchText":"0%% j","categoryId":"%s","applyToExisting":true}""".formatted(GROCERIES))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.appliedCount").value(1));
        assertThat(categoryOf(alex, percent)).isEqualTo(GROCERIES);
        call(post("/api/v1/category-rules"), alex, """
                {"matchText":"%%_","categoryId":"%s","applyToExisting":true}""".formatted(GROCERIES))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.appliedCount").value(0));
    }

    @Test
    void incomeRulesApplyToMoneyIn() throws Exception {
        Person alex = register("Alex");
        call(post("/api/v1/category-rules"), alex, """
                {"matchText":"payroll","categoryId":"%s"}""".formatted(SALARY)).andExpect(status().isCreated());
        String pay = tx(alex, "ACME PAYROLL", "2100.00", "CREDIT", today(), null, null);
        String odd = tx(alex, "Payroll fee", "3.00", "DEBIT", today(), null, null);
        assertThat(categoryOf(alex, pay)).isEqualTo(SALARY);
        assertThat(categoryOf(alex, odd)).isNull();
    }

    @Test
    void rulesAreValidatedAndPrivate() throws Exception {
        Person alex = register("Alex");
        Person sam = register("Sam");
        String id = JsonPath.read(body(call(post("/api/v1/category-rules"), alex, """
                {"matchText":"tim hortons","categoryId":"%s"}""".formatted(DINING)).andExpect(status().isCreated())), "$.id");

        call(post("/api/v1/category-rules"), alex, """
                {"matchText":"TIM  HORTONS","categoryId":"%s"}""".formatted(GROCERIES)).andExpect(status().isConflict());
        call(post("/api/v1/category-rules"), alex, """
                {"matchText":" a ","categoryId":"%s"}""".formatted(GROCERIES)).andExpect(status().isBadRequest());
        call(post("/api/v1/category-rules"), alex, """
                {"matchText":"x1","categoryId":"00000000-0000-4000-8000-999999999999"}""").andExpect(status().isBadRequest());

        call(get("/api/v1/category-rules"), sam, null).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        call(put("/api/v1/category-rules/" + id), sam, """
                {"matchText":"tims","categoryId":"%s"}""".formatted(DINING)).andExpect(status().isNotFound());
        call(delete("/api/v1/category-rules/" + id), sam, null).andExpect(status().isNotFound());
        String samTx = tx(sam, "Tim Hortons", "3.50", "DEBIT", today(), null, null);
        assertThat(categoryOf(sam, samTx)).isNull();

        call(put("/api/v1/category-rules/" + id), alex, """
                {"matchText":"tims","categoryId":"%s"}""".formatted(GROCERIES))
                .andExpect(status().isOk()).andExpect(jsonPath("$.matchText").value("tims"));
        call(delete("/api/v1/category-rules/" + id), alex, null).andExpect(status().isNoContent());
        call(get("/api/v1/category-rules"), alex, null).andExpect(jsonPath("$.length()").value(0));
    }
}
