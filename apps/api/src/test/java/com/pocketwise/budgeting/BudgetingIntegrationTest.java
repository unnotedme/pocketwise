package com.pocketwise.budgeting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@IntegrationTest
class BudgetingIntegrationTest {

    static final String PASSWORD = "correct-horse-battery";
    static final String GROCERIES = "00000000-0000-4000-8000-000000000103";
    static final String HOUSING = "00000000-0000-4000-8000-000000000101";
    static final String SALARY = "00000000-0000-4000-8000-000000000201";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    String token;
    String otherToken;
    LocalDate today;

    @BeforeEach
    void setUp() throws Exception {
        token = register();
        otherToken = register();
        // Same rule as the server: "today" is the user's (default America/Halifax) calendar date.
        today = LocalDate.now(ZoneId.of("America/Halifax"));
    }

    String register() throws Exception {
        String body = mvc.perform(post("/api/v1/auth/register").header("X-Client-Type", "mobile")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"email":"budget-%s@example.com","password":"%s","displayName":"Sam","acceptTerms":true}
                                """.formatted(UUID.randomUUID(), PASSWORD)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.accessToken");
    }

    ResultActions call(MockHttpServletRequestBuilder req, String bearer, String json) throws Exception {
        req.header("Authorization", "Bearer " + bearer);
        if (json != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(req);
    }

    ResultActions call(MockHttpServletRequestBuilder req, String json) throws Exception {
        return call(req, token, json);
    }

    String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    String id(ResultActions r) throws Exception {
        return JsonPath.read(body(r), "$.id");
    }

    String createAccount(String name, String type, String balance) throws Exception {
        return id(call(post("/api/v1/accounts"), """
                {"name":"%s","type":"%s","currentBalance":"%s"}
                """.formatted(name, type, balance)).andExpect(status().isCreated()));
    }

    String balanceOf(String accountId) throws Exception {
        List<String> balances = JsonPath.read(body(call(get("/api/v1/accounts"), null)),
                "$[?(@.id=='" + accountId + "')].currentBalance");
        return balances.getFirst();
    }

    String spend(String amount, String description, String accountId) throws Exception {
        String account = accountId == null ? "" : ",\"accountId\":\"" + accountId + "\"";
        return id(call(post("/api/v1/transactions"), """
                {"amount":"%s","description":"%s"%s}
                """.formatted(amount, description, account)).andExpect(status().isCreated()));
    }

    static String schedule(String frequency, LocalDate start) {
        return "{\"frequency\":\"%s\",\"startDate\":\"%s\"}".formatted(frequency, start);
    }

    String createBill(String name, String amount, String scheduleJson, String accountId) throws Exception {
        String account = accountId == null ? "" : ",\"accountId\":\"" + accountId + "\"";
        return id(call(post("/api/v1/bills"), """
                {"name":"%s","amount":"%s","categoryId":"%s","schedule":%s%s}
                """.formatted(name, amount, HOUSING, scheduleJson, account)).andExpect(status().isCreated()));
    }

    String createIncome(String amount, String scheduleJson, String accountId) throws Exception {
        String account = accountId == null ? "" : ",\"accountId\":\"" + accountId + "\"";
        return id(call(post("/api/v1/income-sources"), """
                {"name":"Paycheque","type":"EMPLOYMENT","amount":"%s","categoryId":"%s","schedule":%s%s}
                """.formatted(amount, SALARY, scheduleJson, account)).andExpect(status().isCreated()));
    }

    String billOccurrences(LocalDate from, LocalDate to) throws Exception {
        return body(call(get("/api/v1/bill-occurrences").param("from", from.toString()).param("to", to.toString()), null)
                .andExpect(status().isOk()));
    }

    String incomeOccurrences(LocalDate from, LocalDate to) throws Exception {
        return body(call(get("/api/v1/income-occurrences").param("from", from.toString()).param("to", to.toString()), null)
                .andExpect(status().isOk()));
    }

    @Nested
    class Categories {

        @Test
        void listsSystemDefaultsFirst() throws Exception {
            String list = body(call(get("/api/v1/categories"), null)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(20))
                    .andExpect(jsonPath("$[0].name").value("Housing")));
            assertThat(JsonPath.<List<String>>read(list, "$[?(@.kind=='EXPENSE' && @.system==true)].id")).hasSize(15);
            assertThat(JsonPath.<List<String>>read(list, "$[?(@.kind=='INCOME')].id")).hasSize(5);
        }

        @Test
        void customCategoriesArePrivateAndUnique() throws Exception {
            String json = "{\"name\":\"Coffee\",\"kind\":\"EXPENSE\",\"color\":\"#aabbcc\"}";
            String id = id(call(post("/api/v1/categories"), json).andExpect(status().isCreated())
                    .andExpect(jsonPath("$.color").value("#AABBCC")).andExpect(jsonPath("$.system").value(false)));
            call(post("/api/v1/categories"), "{\"name\":\"coffee\",\"kind\":\"EXPENSE\"}")
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ALREADY_EXISTS"));

            // Invisible to someone else, and not assignable by them.
            call(get("/api/v1/categories"), otherToken, null).andExpect(jsonPath("$.length()").value(20));
            call(patch("/api/v1/categories/" + id), otherToken, "{\"name\":\"Mine\"}").andExpect(status().isNotFound());
            call(post("/api/v1/transactions"), otherToken, """
                    {"amount":"3.00","description":"Latte","categoryId":"%s"}
                    """.formatted(id)).andExpect(status().isBadRequest());

            // Archived categories are hidden from new records but kept for history.
            call(patch("/api/v1/categories/" + id), "{\"archived\":true}").andExpect(jsonPath("$.archived").value(true));
            call(post("/api/v1/transactions"), "{\"amount\":\"3.00\",\"description\":\"Latte\",\"categoryId\":\"%s\"}"
                    .formatted(id)).andExpect(status().isBadRequest());
        }

        @Test
        void systemCategoriesAreReadOnly() throws Exception {
            call(patch("/api/v1/categories/" + GROCERIES), "{\"name\":\"Food\"}")
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.code").value("BUSINESS_RULE_VIOLATION"));
        }
    }

    @Nested
    class Accounts {

        @Test
        void balanceIsDerivedFromTransactionsEnteredAfterIt() throws Exception {
            String chequing = createAccount("Everyday", "CHEQUING", "1000.00");
            String savings = createAccount("Rainy day", "SAVINGS", "250.50");
            call(get("/api/v1/accounts"), null)
                    .andExpect(jsonPath("$[?(@.id=='" + chequing + "')].includeInAvailable").value(true))
                    .andExpect(jsonPath("$[?(@.id=='" + savings + "')].includeInAvailable").value(false));

            spend("45.10", "Groceries", chequing);
            call(post("/api/v1/transactions"), """
                    {"amount":"100.00","description":"Refund","direction":"CREDIT","accountId":"%s"}
                    """.formatted(chequing)).andExpect(status().isCreated());
            call(post("/api/v1/transactions"), """
                    {"amount":"200.00","description":"To savings","direction":"TRANSFER","accountId":"%s","transferAccountId":"%s"}
                    """.formatted(chequing, savings)).andExpect(status().isCreated());
            // Back-dated before the balance was stated: already reflected in it, so it doesn't count.
            call(post("/api/v1/transactions"), """
                    {"amount":"999.00","description":"Old","accountId":"%s","transactionDate":"%s"}
                    """.formatted(chequing, today.minusDays(3))).andExpect(status().isCreated());

            assertThat(balanceOf(chequing)).isEqualTo("854.90"); // 1000 - 45.10 + 100 - 200
            assertThat(balanceOf(savings)).isEqualTo("450.50");

            call(put("/api/v1/accounts/" + chequing + "/balance"), "{\"currentBalance\":\"812.34\"}")
                    .andExpect(status().isOk()).andExpect(jsonPath("$.currentBalance").value("812.34"));
            spend("12.34", "Lunch", chequing);
            assertThat(balanceOf(chequing)).isEqualTo("800.00");
        }

        @Test
        void creditCardBalancesAreSignedAndExcludedByDefault() throws Exception {
            String card = createAccount("Visa", "CREDIT_CARD", "-300.00");
            spend("20.00", "Gas", card);
            assertThat(balanceOf(card)).isEqualTo("-320.00");
            call(get("/api/v1/accounts"), null)
                    .andExpect(jsonPath("$[0].liability").value(true))
                    .andExpect(jsonPath("$[0].includeInAvailable").value(false));
        }

        @Test
        void rejectsFullAccountNumbersAndForeignAccess() throws Exception {
            call(post("/api/v1/accounts"), """
                    {"name":"Main","type":"CHEQUING","currentBalance":"1.00","mask":"4111111111111111"}
                    """).andExpect(status().isBadRequest());
            String mine = createAccount("Main", "CHEQUING", "10.00");
            call(patch("/api/v1/accounts/" + mine), otherToken, "{\"name\":\"Hacked\"}").andExpect(status().isNotFound());
            call(put("/api/v1/accounts/" + mine + "/balance"), otherToken, "{\"currentBalance\":\"0\"}")
                    .andExpect(status().isNotFound());
            call(post("/api/v1/transactions"), otherToken, """
                    {"amount":"1.00","description":"x","accountId":"%s"}
                    """.formatted(mine)).andExpect(status().isBadRequest());
            call(get("/api/v1/accounts"), otherToken, null).andExpect(jsonPath("$.length()").value(0));
        }
    }

    @Nested
    class Transactions {

        @Test
        void quickAddNeedsOnlyAmountAndDescription() throws Exception {
            call(post("/api/v1/transactions"), "{\"amount\":\"4.5\",\"description\":\" Coffee \"}")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.amount").value("4.50"))
                    .andExpect(jsonPath("$.description").value("Coffee"))
                    .andExpect(jsonPath("$.direction").value("DEBIT"))
                    .andExpect(jsonPath("$.currency").value("CAD"))
                    .andExpect(jsonPath("$.status").value("POSTED"))
                    .andExpect(jsonPath("$.source").value("MANUAL"))
                    .andExpect(jsonPath("$.transactionDate").value(today.toString()));
        }

        @Test
        void rejectsUnsafeAmountsAndMismatchedCategories() throws Exception {
            for (String amount : List.of("0", "-5.00", "1.234", "1e3", "12,50", "99999999999.00")) {
                call(post("/api/v1/transactions"), "{\"amount\":\"%s\",\"description\":\"x\"}".formatted(amount))
                        .andExpect(status().isBadRequest());
            }
            call(post("/api/v1/transactions"), "{\"amount\":\"5.00\",\"description\":\"x\",\"categoryId\":\"%s\"}"
                    .formatted(SALARY)).andExpect(status().isBadRequest());
            call(post("/api/v1/transactions"), "{\"amount\":\"5.00\",\"description\":\"x\",\"direction\":\"TRANSFER\"}")
                    .andExpect(status().isBadRequest());
            String usd = id(call(post("/api/v1/accounts"), "{\"name\":\"US\",\"type\":\"CHEQUING\",\"currency\":\"USD\",\"currentBalance\":\"0\"}"));
            call(post("/api/v1/transactions"), "{\"amount\":\"5.00\",\"description\":\"x\",\"currency\":\"CAD\",\"accountId\":\"%s\"}"
                    .formatted(usd)).andExpect(status().isBadRequest());
            call(post("/api/v1/transactions"), "{\"amount\":\"5.00\",\"description\":\"x\",\"transactionDate\":\"%s\"}"
                    .formatted(today.plusYears(2))).andExpect(status().isBadRequest());
        }

        @Test
        void listFiltersSearchesAndPaginates() throws Exception {
            for (int i = 0; i < 5; i++) {
                call(post("/api/v1/transactions"), """
                        {"amount":"%d.00","description":"Grocery run %d","categoryId":"%s","transactionDate":"%s"}
                        """.formatted(10 + i, i, GROCERIES, today.minusDays(i))).andExpect(status().isCreated());
            }
            spend("3.00", "100%_literal", null);

            call(get("/api/v1/transactions").param("size", "2"), null)
                    .andExpect(jsonPath("$.items.length()").value(2))
                    .andExpect(jsonPath("$.totalItems").value(6))
                    .andExpect(jsonPath("$.totalPages").value(3))
                    .andExpect(jsonPath("$.items[0].transactionDate").value(today.toString()));
            call(get("/api/v1/transactions").param("categoryId", GROCERIES)
                    .param("from", today.minusDays(2).toString()), null)
                    .andExpect(jsonPath("$.totalItems").value(3));
            call(get("/api/v1/transactions").param("q", "RUN 3"), null).andExpect(jsonPath("$.totalItems").value(1));
            call(get("/api/v1/transactions").param("q", "%_"), null).andExpect(jsonPath("$.totalItems").value(1));
            call(get("/api/v1/transactions").param("uncategorized", "true"), null).andExpect(jsonPath("$.totalItems").value(1));
            call(get("/api/v1/transactions").param("size", "101"), null).andExpect(status().isBadRequest());
            call(get("/api/v1/transactions"), otherToken, null).andExpect(jsonPath("$.totalItems").value(0));
        }

        @Test
        void updateAndSoftDeleteAreOwnerOnly() throws Exception {
            String id = spend("8.00", "Taxi", null);
            String replacement = "{\"amount\":\"9.25\",\"description\":\"Taxi home\",\"categoryId\":\"%s\"}"
                    .formatted("00000000-0000-4000-8000-000000000105");
            call(put("/api/v1/transactions/" + id), otherToken, replacement).andExpect(status().isNotFound());
            call(get("/api/v1/transactions/" + id), otherToken, null).andExpect(status().isNotFound());
            call(delete("/api/v1/transactions/" + id), otherToken, null).andExpect(status().isNotFound());

            call(put("/api/v1/transactions/" + id), replacement)
                    .andExpect(jsonPath("$.amount").value("9.25"))
                    .andExpect(jsonPath("$.transactionDate").value(today.toString()));
            call(delete("/api/v1/transactions/" + id), null).andExpect(status().isNoContent());
            call(get("/api/v1/transactions/" + id), null).andExpect(status().isNotFound());
            assertThat(jdbc.queryForObject("SELECT deleted_at IS NOT NULL FROM transactions WHERE id = ?::uuid",
                    Boolean.class, id)).isTrue();
        }
    }

    @Nested
    class Income {

        @Test
        void occurrencesAreGeneratedIdempotently() throws Exception {
            createIncome("2100.00", schedule("BIWEEKLY", today), null);
            String first = incomeOccurrences(today, today.plusDays(41));
            String second = incomeOccurrences(today, today.plusDays(41));
            List<String> ids = JsonPath.read(first, "$[*].id");
            assertThat(ids).hasSize(3);
            assertThat(JsonPath.<List<String>>read(second, "$[*].id")).isEqualTo(ids);
            assertThat(JsonPath.<String>read(first, "$[0].status")).isEqualTo("EXPECTED");
            assertThat(JsonPath.<String>read(first, "$[2].expectedDate")).isEqualTo(today.plusDays(28).toString());
            call(get("/api/v1/income-occurrences").param("from", today.toString())
                    .param("to", today.plusDays(401).toString()), null).andExpect(status().isBadRequest());
        }

        @Test
        void receivingRecordsTransactionAndUndoRemovesIt() throws Exception {
            String account = createAccount("Everyday", "CHEQUING", "100.00");
            createIncome("1500.00", schedule("MONTHLY", today), account);
            String occ = JsonPath.read(incomeOccurrences(today, today), "$[0].id");

            String received = body(call(post("/api/v1/income-occurrences/" + occ + "/receive"), "{\"amount\":\"1480.25\"}")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("RECEIVED"))
                    .andExpect(jsonPath("$.receivedAmount").value("1480.25")));
            String txId = JsonPath.read(received, "$.transactionId");
            assertThat(balanceOf(account)).isEqualTo("1580.25");
            call(get("/api/v1/transactions/" + txId), null)
                    .andExpect(jsonPath("$.direction").value("CREDIT"))
                    .andExpect(jsonPath("$.source").value("RECURRING"))
                    .andExpect(jsonPath("$.categoryId").value(SALARY))
                    .andExpect(jsonPath("$.link.type").value("INCOME"));
            call(post("/api/v1/income-occurrences/" + occ + "/receive"), "{}").andExpect(status().isUnprocessableContent());
            call(put("/api/v1/transactions/" + txId), "{\"amount\":\"1.00\",\"description\":\"Paycheque\",\"direction\":\"CREDIT\"}")
                    .andExpect(status().isUnprocessableContent());

            call(post("/api/v1/income-occurrences/" + occ + "/reset"), null).andExpect(jsonPath("$.status").value("EXPECTED"));
            assertThat(balanceOf(account)).isEqualTo("100.00");
            call(get("/api/v1/transactions/" + txId), null).andExpect(status().isNotFound());

            // Deleting the transaction directly also returns the payday to expected.
            String again = body(call(post("/api/v1/income-occurrences/" + occ + "/receive"), null));
            call(delete("/api/v1/transactions/" + JsonPath.read(again, "$.transactionId")), null)
                    .andExpect(status().isNoContent());
            assertThat(JsonPath.<String>read(incomeOccurrences(today, today), "$[0].status")).isEqualTo("EXPECTED");

            call(post("/api/v1/income-occurrences/" + occ + "/receive"), otherToken, null).andExpect(status().isNotFound());
            call(post("/api/v1/income-occurrences/" + occ + "/receive"), "{\"receivedOn\":\"%s\"}".formatted(today.plusDays(1)))
                    .andExpect(status().isBadRequest());
        }

        @Test
        void scheduleChangesRegenerateOnlyUnsettledFutureOccurrences() throws Exception {
            String source = createIncome("1000.00", schedule("WEEKLY", today), null);
            String occ = JsonPath.read(incomeOccurrences(today, today), "$[0].id");
            call(post("/api/v1/income-occurrences/" + occ + "/miss"), null).andExpect(jsonPath("$.status").value("MISSED"));

            call(put("/api/v1/income-sources/" + source), """
                    {"name":"Paycheque","type":"EMPLOYMENT","amount":"1200.00","schedule":%s}
                    """.formatted(schedule("WEEKLY", today))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.nextExpectedDate").value(today.plusDays(7).toString()));
            String list = incomeOccurrences(today, today.plusDays(14));
            assertThat(JsonPath.<String>read(list, "$[0].status")).isEqualTo("MISSED");
            assertThat(JsonPath.<String>read(list, "$[0].expectedAmount")).isEqualTo("1000.00");
            assertThat(JsonPath.<String>read(list, "$[1].expectedAmount")).isEqualTo("1200.00");

            call(post("/api/v1/income-sources"), """
                    {"name":"Bad","type":"OTHER","amount":"1.00","schedule":{"frequency":"TWICE_MONTHLY","startDate":"%s","dayOfMonth":20,"secondDayOfMonth":10}}
                    """.formatted(today)).andExpect(status().isBadRequest());
        }
    }

    @Nested
    class Bills {

        @Test
        void endOfMonthBillsClampAndOverdueIsDerived() throws Exception {
            LocalDate lastMonthEnd = YearMonth.from(today).minusMonths(1).atEndOfMonth();
            createBill("Rent", "1500.00", "{\"frequency\":\"MONTHLY\",\"startDate\":\"%s\",\"dayOfMonth\":31}"
                    .formatted(lastMonthEnd), null);
            String list = billOccurrences(lastMonthEnd, YearMonth.from(today).plusMonths(1).atEndOfMonth());
            assertThat(JsonPath.<List<String>>read(list, "$[*].dueDate")).containsExactly(lastMonthEnd.toString(),
                    YearMonth.from(today).atEndOfMonth().toString(), YearMonth.from(today).plusMonths(1).atEndOfMonth().toString());
            assertThat(JsonPath.<String>read(list, "$[0].status")).isEqualTo("OVERDUE");
            String thisMonth = JsonPath.read(list, "$[1].status");
            assertThat(thisMonth).isIn("DUE", "UPCOMING");
        }

        @Test
        void partialAndFullPaymentsWithTransactions() throws Exception {
            String account = createAccount("Everyday", "CHEQUING", "2000.00");
            createBill("Hydro", "120.00", schedule("MONTHLY", today), account);
            String occ = JsonPath.read(billOccurrences(today, today), "$[0].id");

            call(post("/api/v1/bill-occurrences/" + occ + "/payments"), "{\"amount\":\"20.00\"}")
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("DUE"))
                    .andExpect(jsonPath("$.paidAmount").value("20.00"))
                    .andExpect(jsonPath("$.remainingAmount").value("100.00"));
            String paid = body(call(post("/api/v1/bill-occurrences/" + occ + "/payments"), null)
                    .andExpect(jsonPath("$.status").value("PAID"))
                    .andExpect(jsonPath("$.remainingAmount").value("0.00"))
                    .andExpect(jsonPath("$.payments.length()").value(2)));
            assertThat(balanceOf(account)).isEqualTo("1880.00");
            call(post("/api/v1/bill-occurrences/" + occ + "/payments"), null).andExpect(status().isUnprocessableContent());
            call(post("/api/v1/bill-occurrences/" + occ + "/skip"), null).andExpect(status().isUnprocessableContent());

            String secondPayment = JsonPath.read(paid, "$.payments[1].id");
            String secondTx = JsonPath.read(paid, "$.payments[1].transactionId");
            call(get("/api/v1/transactions/" + secondTx), null)
                    .andExpect(jsonPath("$.amount").value("100.00"))
                    .andExpect(jsonPath("$.categoryId").value(HOUSING))
                    .andExpect(jsonPath("$.link.type").value("BILL_PAYMENT"));

            call(delete("/api/v1/bill-payments/" + secondPayment), otherToken, null).andExpect(status().isNotFound());
            call(delete("/api/v1/bill-payments/" + secondPayment), null)
                    .andExpect(jsonPath("$.status").value("DUE")).andExpect(jsonPath("$.paidAmount").value("20.00"));
            call(get("/api/v1/transactions/" + secondTx), null).andExpect(status().isNotFound());

            // Deleting the payment's transaction removes the payment too.
            String firstTx = JsonPath.read(billOccurrences(today, today), "$[0].payments[0].transactionId");
            call(delete("/api/v1/transactions/" + firstTx), null).andExpect(status().isNoContent());
            assertThat(JsonPath.<Integer>read(billOccurrences(today, today), "$[0].payments.length()")).isZero();
            assertThat(balanceOf(account)).isEqualTo("2000.00");
        }

        @Test
        void skipVariableAmountsAndCancel() throws Exception {
            String bill = createBill("Gym", "40.00", schedule("MONTHLY", today.plusDays(1)), null);
            String occ = JsonPath.read(billOccurrences(today, today.plusDays(1)), "$[0].id");
            call(patch("/api/v1/bill-occurrences/" + occ), "{\"amount\":\"55.10\"}").andExpect(jsonPath("$.amount").value("55.10"));
            call(post("/api/v1/bill-occurrences/" + occ + "/skip"), null).andExpect(jsonPath("$.status").value("SKIPPED"));
            call(post("/api/v1/bill-occurrences/" + occ + "/payments"), null).andExpect(status().isUnprocessableContent());
            call(post("/api/v1/bill-occurrences/" + occ + "/unskip"), null).andExpect(jsonPath("$.status").value("UPCOMING"));

            call(post("/api/v1/bills/" + bill + "/cancel"), null)
                    .andExpect(jsonPath("$.status").value("CANCELLED")).andExpect(jsonPath("$.nextDueDate").doesNotExist());
            assertThat(JsonPath.<List<?>>read(billOccurrences(today, today.plusDays(90)), "$")).isEmpty();
            call(post("/api/v1/bills/" + bill + "/reactivate"), null).andExpect(jsonPath("$.status").value("ACTIVE"));
            assertThat(JsonPath.<List<?>>read(billOccurrences(today, today.plusDays(40)), "$")).isNotEmpty();
            call(delete("/api/v1/bills/" + bill), otherToken, null).andExpect(status().isNotFound());
            call(delete("/api/v1/bills/" + bill), null).andExpect(status().isNoContent());
            call(get("/api/v1/bills"), null).andExpect(jsonPath("$.length()").value(0));
        }
    }

    @Nested
    class Dashboard {

        @Test
        void availableToSpendSubtractsBillsDueBeforeNextPayday() throws Exception {
            String chequing = createAccount("Everyday", "CHEQUING", "1000.00");
            createAccount("Savings", "SAVINGS", "5000.00");
            createIncome("2000.00", schedule("BIWEEKLY", today.plusDays(7)), chequing);
            createBill("Phone", "300.00", schedule("MONTHLY", today.plusDays(3)), chequing);
            createBill("Insurance", "200.00", schedule("MONTHLY", today.plusDays(7)), chequing);
            createBill("Old", "50.00", "{\"frequency\":\"ONCE\",\"startDate\":\"%s\"}".formatted(today.minusDays(5)), null);
            spend("25.00", "Lunch", chequing);
            call(post("/api/v1/transactions"), """
                    {"amount":"5.00","description":"Refund","direction":"CREDIT","categoryId":"%s","accountId":"%s"}
                    """.formatted(GROCERIES, chequing)).andExpect(status().isCreated());

            String body = body(call(get("/api/v1/dashboard"), null).andExpect(status().isOk()));
            assertThat(JsonPath.<String>read(body, "$.availableToSpend.includedBalance")).isEqualTo("980.00");
            // Phone (3 days) + overdue one-off; insurance is due on payday so it's paid from that pay.
            assertThat(JsonPath.<String>read(body, "$.availableToSpend.billsDue")).isEqualTo("350.00");
            assertThat(JsonPath.<String>read(body, "$.availableToSpend.overdueBills")).isEqualTo("50.00");
            assertThat(JsonPath.<String>read(body, "$.availableToSpend.amount")).isEqualTo("630.00");
            assertThat(JsonPath.<String>read(body, "$.availableToSpend.basis")).isEqualTo("NEXT_PAYDAY");
            assertThat(JsonPath.<String>read(body, "$.availableToSpend.nextPayday.date")).isEqualTo(today.plusDays(7).toString());
            assertThat(JsonPath.<String>read(body, "$.availableToSpend.billsThrough")).isEqualTo(today.plusDays(6).toString());
            assertThat(JsonPath.<String>read(body, "$.balances.total")).isEqualTo("5980.00");
            assertThat(JsonPath.<String>read(body, "$.month.spent")).isEqualTo("20.00");
            assertThat(JsonPath.<String>read(body, "$.month.incomeReceived")).isEqualTo("0.00");
            assertThat(JsonPath.<Boolean>read(body, "$.setup.hasBills")).isTrue();
            assertThat(JsonPath.<Boolean>read(body, "$.otherCurrenciesExcluded")).isFalse();
            assertThat(JsonPath.<Integer>read(body, "$.recentTransactions.length()")).isEqualTo(2);
        }

        @Test
        void emptyAccountShowsNoInventedNumbers() throws Exception {
            String body = body(call(get("/api/v1/dashboard"), null).andExpect(status().isOk()));
            assertThat(JsonPath.<Object>read(body, "$.availableToSpend.amount")).isNull();
            assertThat(JsonPath.<String>read(body, "$.availableToSpend.basis")).isEqualTo("END_OF_MONTH");
            assertThat(JsonPath.<Boolean>read(body, "$.setup.hasAccounts")).isFalse();
            assertThat(JsonPath.<List<?>>read(body, "$.upcomingBills")).isEmpty();
        }

        @Test
        void otherCurrenciesAreFlaggedNotConverted() throws Exception {
            call(post("/api/v1/accounts"), "{\"name\":\"US\",\"type\":\"CHEQUING\",\"currency\":\"USD\",\"currentBalance\":\"500\"}")
                    .andExpect(status().isCreated());
            String body = body(call(get("/api/v1/dashboard"), null));
            assertThat(JsonPath.<Boolean>read(body, "$.otherCurrenciesExcluded")).isTrue();
            assertThat(JsonPath.<String>read(body, "$.balances.total")).isEqualTo("0.00");
        }

        @Test
        void calendarCombinesBillsIncomeAndDailyTotals() throws Exception {
            createBill("Rent", "900.00", schedule("MONTHLY", today), null);
            createIncome("1000.00", schedule("WEEKLY", today), null);
            spend("12.00", "Snack", null);
            call(get("/api/v1/calendar").param("from", today.toString()).param("to", today.plusDays(6).toString()), null)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.bills.length()").value(1))
                    .andExpect(jsonPath("$.income.length()").value(1))
                    .andExpect(jsonPath("$.days[0].spent").value("12.00"));
            call(get("/api/v1/calendar").param("from", today.toString()).param("to", today.plusDays(70).toString()), null)
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void deletingTheAccountErasesFinancialData() throws Exception {
        String account = createAccount("Everyday", "CHEQUING", "10.00");
        spend("1.00", "x", account);
        createBill("Rent", "900.00", schedule("MONTHLY", today), account);
        createIncome("1000.00", schedule("WEEKLY", today), account);
        billOccurrences(today, today.plusDays(30));
        String userId = JsonPath.read(body(call(get("/api/v1/users/me"), null)), "$.id");

        call(delete("/api/v1/users/me"), "{\"password\":\"%s\"}".formatted(PASSWORD)).andExpect(status().isNoContent());
        for (String table : List.of("transactions", "financial_accounts", "bills", "bill_occurrences", "income_sources",
                "income_occurrences")) {
            assertThat(jdbc.queryForObject("SELECT count(*) FROM " + table + " WHERE owner_user_id = ?::uuid",
                    Integer.class, userId)).as(table).isZero();
        }
    }
}
