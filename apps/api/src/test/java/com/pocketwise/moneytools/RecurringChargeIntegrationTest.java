package com.pocketwise.moneytools;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pocketwise.support.IntegrationTest;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

@IntegrationTest
class RecurringChargeIntegrationTest extends MoneyToolsTestBase {

    void monthly(Person who, String description, String amount, String category) throws Exception {
        LocalDate t = today();
        for (int i = 3; i >= 0; i--) {
            LocalDate d = t.minusMonths(i).withDayOfMonth(Math.min(t.getDayOfMonth(), 28));
            tx(who, description, amount, "DEBIT", d, category, null);
        }
    }

    @Test
    void suggestsRepeatingChargesUntilTheyAreBillsOrDismissed() throws Exception {
        Person alex = register("Alex");
        Person sam = register("Sam");
        monthly(alex, "NETFLIX.COM 866", "16.99", SUBSCRIPTIONS);
        monthly(alex, "SPOTIFY P1A2", "11.99", null);
        tx(alex, "Tim Hortons", "3.45", "DEBIT", today(), DINING, null);

        call(get("/api/v1/recurring-suggestions"), alex, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].name").value("Netflix"))
                .andExpect(jsonPath("$[0].frequency").value("MONTHLY"))
                .andExpect(jsonPath("$[0].typicalAmount").value("16.99"))
                .andExpect(jsonPath("$[0].categoryId").value(SUBSCRIPTIONS))
                .andExpect(jsonPath("$[0].count").value(4))
                .andExpect(jsonPath("$[0].currency").value("CAD"));
        call(get("/api/v1/recurring-suggestions"), sam, null).andExpect(jsonPath("$.length()").value(0));

        // Turning it into a bill removes the suggestion.
        call(post("/api/v1/bills"), alex, """
                {"name":"Netflix","amount":"16.99","schedule":{"frequency":"MONTHLY","startDate":"%s"}}
                """.formatted(today().plusDays(5))).andExpect(status().isCreated());
        call(get("/api/v1/recurring-suggestions"), alex, null).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("Spotify"));

        // "Not a bill", and undo.
        call(post("/api/v1/recurring-suggestions/dismissals"), alex, """
                {"merchantKey":"spotify"}""").andExpect(status().isNoContent());
        call(get("/api/v1/recurring-suggestions"), alex, null).andExpect(jsonPath("$.length()").value(0));
        call(delete("/api/v1/recurring-suggestions/dismissals"), alex, """
                {"merchantKey":"spotify"}""").andExpect(status().isNoContent());
        call(get("/api/v1/recurring-suggestions"), alex, null).andExpect(jsonPath("$.length()").value(1));
        call(post("/api/v1/recurring-suggestions/dismissals"), alex, """
                {"merchantKey":" "}""").andExpect(status().isBadRequest());
    }
}
