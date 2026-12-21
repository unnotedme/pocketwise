package com.pocketwise.bank;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.pocketwise.bank.config.BankIntegration;
import com.pocketwise.bank.crypto.TokenCipher;
import com.pocketwise.bank.provider.ProviderModels.ProviderAccount;
import com.pocketwise.support.IntegrationTest;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Bank connectivity end to end against the development mock provider. */
@IntegrationTest
class BankIntegrationTest {

    static final String PASSWORD = "correct-horse-battery";
    static final String GROCERIES = "00000000-0000-4000-8000-000000000103";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired BankIntegration bank;

    record Person(String token, String id, String email) {}

    Person alex;
    LocalDate today;

    @BeforeEach
    void setUp() throws Exception {
        alex = register("Alex", true);
        today = LocalDate.now(ZoneId.of("America/Halifax"));
    }

    // ---- helpers ------------------------------------------------------------------------------

    Person register(String name, boolean verified) throws Exception {
        String email = name.toLowerCase() + "-" + UUID.randomUUID() + "@example.com";
        String body = mvc.perform(post("/api/v1/auth/register").header("X-Client-Type", "mobile")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"email":"%s","password":"%s","displayName":"%s","acceptTerms":true,"timezone":"America/Halifax"}
                                """.formatted(email, PASSWORD, name)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(body, "$.user.id");
        if (verified) {
            jdbc.update("UPDATE users SET email_verified_at = now() WHERE id = ?::uuid", id);
        }
        return new Person(JsonPath.read(body, "$.accessToken"), id, email);
    }

    ResultActions call(MockHttpServletRequestBuilder req, Person who, String json) throws Exception {
        if (who != null) {
            req.header("Authorization", "Bearer " + who.token());
        }
        if (json != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(req);
    }

    String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    String connect(Person who) throws Exception {
        String token = JsonPath.read(body(call(post("/api/v1/bank/link-token"), who, "{}").andExpect(status().isOk())),
                "$.linkToken");
        assertThat(token).startsWith("mock-link-");
        return body(call(post("/api/v1/bank/connections"), who,
                "{\"publicToken\":\"mock-public-test\",\"consent\":true}").andExpect(status().isCreated()));
    }

    String accountId(String connection, String name) {
        List<String> ids = JsonPath.read(connection, "$.accounts[?(@.name == '" + name + "')].id");
        return ids.getFirst();
    }

    List<Map<String, Object>> transactions(Person who, String accountId) throws Exception {
        return JsonPath.read(body(call(get("/api/v1/transactions?size=100&from=" + today.minusDays(60) + "&accountId="
                + accountId), who, null).andExpect(status().isOk())), "$.items");
    }

    String accessToken(String connectionId) {
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT encrypted_access_token, token_key_id FROM financial_connections WHERE id = ?::uuid", connectionId);
        return bank.cipher().open(new TokenCipher.Sealed((String) row.get("token_key_id"),
                (byte[]) row.get("encrypted_access_token")), UUID.fromString(connectionId));
    }

    static String field(String accounts, String accountId, String name) {
        List<Object> values = JsonPath.read(accounts, "$[?(@.id == '" + accountId + "')]." + name);
        return values.getFirst() == null ? null : values.getFirst().toString();
    }

    ProviderAccount bankAccount(String connectionId, String providerAccountId) {
        return bank.provider().accounts(accessToken(connectionId)).stream()
                .filter(a -> a.providerAccountId().equals(providerAccountId)).findFirst().orElseThrow();
    }

    // ---- tests ----------------------------------------------------------------------------------

    @Test
    void statusSaysItIsTheDevelopmentMock() throws Exception {
        call(get("/api/v1/bank/status"), alex, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.mock").value(true))
                .andExpect(jsonPath("$.providerLabel").value("Development Mock Bank"))
                .andExpect(jsonPath("$.connectionCount").value(0));
    }

    @Test
    void connectingNeedsAVerifiedEmailAndConsent() throws Exception {
        Person dana = register("Dana", false);
        call(post("/api/v1/bank/link-token"), dana, "{}").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Please confirm your email address before connecting a bank."));
        call(post("/api/v1/bank/connections"), dana, "{\"publicToken\":\"mock-public-x\",\"consent\":true}")
                .andExpect(status().isUnprocessableContent());
        call(post("/api/v1/bank/connections"), alex, "{\"publicToken\":\"mock-public-x\",\"consent\":false}")
                .andExpect(status().isBadRequest());
        call(post("/api/v1/bank/connections"), alex, "{\"publicToken\":\"not-a-real-token\",\"consent\":true}")
                .andExpect(status().isUnprocessableContent());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM financial_connections WHERE owner_user_id = ?::uuid",
                Integer.class, alex.id())).isZero();
    }

    @Test
    void connectImportsAccountsAndTransactionsWithTheTokenOnlyEncrypted() throws Exception {
        String connection = connect(alex);
        String id = JsonPath.read(connection, "$.id");
        assertThat(connection).doesNotContain("mock-access").doesNotContain("mock-item");
        assertThat((String) JsonPath.read(connection, "$.status")).isEqualTo("ACTIVE");
        assertThat((Boolean) JsonPath.read(connection, "$.mock")).isTrue();
        assertThat(JsonPath.<List<?>>read(connection, "$.accounts")).hasSize(2);

        // The token is stored encrypted (AES-GCM), never in plaintext.
        byte[] stored = jdbc.queryForObject(
                "SELECT encrypted_access_token FROM financial_connections WHERE id = ?::uuid", byte[].class, id);
        assertThat(new String(stored, StandardCharsets.ISO_8859_1)).doesNotContain("mock-access");
        assertThat(accessToken(id)).startsWith("mock-access-");
        assertThat(jdbc.queryForObject("""
                SELECT granted FROM user_consents WHERE user_id = ?::uuid AND consent_type = 'BANK_DATA_ACCESS'
                ORDER BY recorded_at DESC LIMIT 1""", Boolean.class, alex.id())).isTrue();

        // Balances are the bank's; a card balance owed is negative.
        String chequing = accountId(connection, "Mock Chequing");
        String visa = accountId(connection, "Mock Visa");
        String accounts = body(call(get("/api/v1/accounts"), alex, null));
        BigDecimal chequingBank = bankAccount(id, "mock-acct-chequing").currentBalance();
        BigDecimal visaBank = bankAccount(id, "mock-acct-visa").currentBalance();
        assertThat(new BigDecimal(field(accounts, chequing, "currentBalance"))).isEqualByComparingTo(chequingBank);
        assertThat(new BigDecimal(field(accounts, visa, "currentBalance"))).isEqualByComparingTo(visaBank)
                .isNegative();
        assertThat(field(accounts, chequing, "connectionId")).isEqualTo(id);

        // Transactions arrive categorized, with pending ones marked.
        List<Map<String, Object>> txs = transactions(alex, chequing);
        assertThat(txs).isNotEmpty().allMatch(t -> Boolean.TRUE.equals(t.get("fromBank")))
                .allMatch(t -> "BANK_IMPORT".equals(t.get("source")));
        assertThat(txs).anyMatch(t -> "Gas Station 24".equals(t.get("description")) && "PENDING".equals(t.get("status")));
        assertThat(txs).anyMatch(t -> "FreshMart Groceries".equals(t.get("description"))
                && GROCERIES.equals(t.get("categoryId")));
        assertThat(txs).anyMatch(t -> "Payroll deposit ACME Corp".equals(t.get("description"))
                && "CREDIT".equals(t.get("direction")));
        // Imports never adjust the bank's balance a second time, so the dashboard shows the bank's figure.
        String dashboard = body(call(get("/api/v1/dashboard"), alex, null).andExpect(status().isOk()));
        assertThat(new BigDecimal(JsonPath.<String>read(dashboard, "$.balances.total")))
                .isEqualByComparingTo(chequingBank.add(visaBank));
    }

    @Test
    void syncIsIdempotentAndPendingTransactionsPostInPlace() throws Exception {
        String connection = connect(alex);
        String id = JsonPath.read(connection, "$.id");
        String chequing = accountId(connection, "Mock Chequing");
        String visa = accountId(connection, "Mock Visa");
        int before = transactions(alex, chequing).size() + transactions(alex, visa).size();

        call(post("/api/v1/bank/connections/" + id + "/sync"), alex, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.added").value(0)).andExpect(jsonPath("$.updated").value(0));
        assertThat(transactions(alex, chequing).size() + transactions(alex, visa).size()).isEqualTo(before);

        // The user recategorizes the pending café purchase before it posts.
        Map<String, Object> cafe = transactions(alex, visa).stream()
                .filter(t -> "PENDING".equals(t.get("status")) && "Bean There Café".equals(t.get("description")))
                .findFirst().orElseThrow();
        call(put("/api/v1/transactions/" + cafe.get("id")), alex, """
                {"description":"Coffee with Sam","amount":"%s","direction":"DEBIT","transactionDate":"%s",
                 "accountId":"%s","categoryId":"%s","notes":"birthday"}
                """.formatted(cafe.get("amount"), cafe.get("transactionDate"), visa, GROCERIES))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));

        call(post("/api/v1/bank/connections/" + id + "/mock/new-activity"), alex, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.added").value(2)).andExpect(jsonPath("$.updated").value(2))
                .andExpect(jsonPath("$.removed").value(0));

        Map<String, Object> posted = transactions(alex, visa).stream()
                .filter(t -> t.get("id").equals(cafe.get("id"))).findFirst().orElseThrow();
        assertThat(posted.get("status")).isEqualTo("POSTED");
        assertThat(posted.get("description")).isEqualTo("Coffee with Sam");
        assertThat(posted.get("categoryId")).isEqualTo(GROCERIES);
        assertThat(posted.get("notes")).isEqualTo("birthday");
        assertThat(posted.get("amount")).isEqualTo("7.19"); // 6.25 + 15% tip, as the bank posted it
        assertThat(transactions(alex, chequing).size() + transactions(alex, visa).size()).isEqualTo(before + 2);
    }

    @Test
    void aTransactionTheUserEnteredIsMatchedInsteadOfDuplicated() throws Exception {
        String connection = connect(alex);
        String id = JsonPath.read(connection, "$.id");
        String chequing = accountId(connection, "Mock Chequing");
        String manual = JsonPath.read(body(call(post("/api/v1/transactions"), alex, """
                {"description":"Groceries","amount":"64.12","accountId":"%s","categoryId":"%s"}
                """.formatted(chequing, GROCERIES)).andExpect(status().isCreated())), "$.id");

        call(post("/api/v1/bank/connections/" + id + "/mock/new-activity"), alex, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.matched").value(1)).andExpect(jsonPath("$.added").value(1));

        List<Map<String, Object>> txs = transactions(alex, chequing);
        assertThat(txs.stream().filter(t -> "64.12".equals(t.get("amount"))).toList()).singleElement()
                .satisfies(t -> {
                    assertThat(t.get("id")).isEqualTo(manual);
                    assertThat(t.get("description")).isEqualTo("Groceries");
                    assertThat(t.get("bankMatched")).isEqualTo(true);
                    assertThat(t.get("source")).isEqualTo("MANUAL");
                });
    }

    @Test
    void bankFieldsAreLockedAndDeletedImportsStayDeleted() throws Exception {
        String connection = connect(alex);
        String id = JsonPath.read(connection, "$.id");
        String chequing = accountId(connection, "Mock Chequing");
        Map<String, Object> groceries = transactions(alex, chequing).stream()
                .filter(t -> "FreshMart Groceries".equals(t.get("description"))).findFirst().orElseThrow();

        call(put("/api/v1/transactions/" + groceries.get("id")), alex, """
                {"description":"x","amount":"1.00","direction":"DEBIT","transactionDate":"%s","accountId":"%s"}
                """.formatted(groceries.get("transactionDate"), chequing))
                .andExpect(status().isUnprocessableContent());
        call(put("/api/v1/accounts/" + chequing + "/balance"), alex, "{\"currentBalance\":\"5.00\"}")
                .andExpect(status().isUnprocessableContent());

        call(delete("/api/v1/transactions/" + groceries.get("id")), alex, null).andExpect(status().isNoContent());
        jdbc.update("UPDATE financial_connections SET sync_cursor = NULL WHERE id = ?::uuid", id); // replay everything
        call(post("/api/v1/bank/connections/" + id + "/sync"), alex, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.added").value(0));
        assertThat(transactions(alex, chequing)).noneMatch(t -> t.get("id").equals(groceries.get("id")));
    }

    @Test
    void aBankThatWantsASignInAgainIsRepairedThroughReconnect() throws Exception {
        String id = JsonPath.read(connect(alex), "$.id");
        call(post("/api/v1/bank/connections/" + id + "/mock/require-login"), alex, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.connection.status").value("NEEDS_REAUTH"))
                .andExpect(jsonPath("$.connection.message").value(org.hamcrest.Matchers.containsString("sign in again")));

        call(post("/api/v1/bank/link-token"), alex, "{\"connectionId\":\"" + id + "\"}").andExpect(status().isOk());
        call(post("/api/v1/bank/connections/" + id + "/reconnect"), alex, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.message").doesNotExist());
    }

    @Test
    void disconnectingForgetsTheTokenAndKeepsAccountsAsManual() throws Exception {
        String connection = connect(alex);
        String id = JsonPath.read(connection, "$.id");
        String chequing = accountId(connection, "Mock Chequing");
        BigDecimal balance = bankAccount(id, "mock-acct-chequing").currentBalance();
        int imported = transactions(alex, chequing).size();

        call(delete("/api/v1/bank/connections/" + id), alex, null).andExpect(status().isNoContent());

        call(get("/api/v1/bank/connections"), alex, null).andExpect(jsonPath("$.length()").value(0));
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT status, encrypted_access_token, token_key_id FROM financial_connections WHERE id = ?::uuid", id);
        assertThat(row.get("status")).isEqualTo("REVOKED");
        assertThat(row.get("encrypted_access_token")).isNull();
        String accounts = body(call(get("/api/v1/accounts"), alex, null));
        assertThat(field(accounts, chequing, "connectionId")).isNull();
        assertThat(new BigDecimal(field(accounts, chequing, "currentBalance"))).isEqualByComparingTo(balance);
        assertThat(transactions(alex, chequing)).hasSize(imported);
        assertThat(jdbc.queryForObject("""
                SELECT granted FROM user_consents WHERE user_id = ?::uuid AND consent_type = 'BANK_DATA_ACCESS'
                ORDER BY recorded_at DESC LIMIT 1""", Boolean.class, alex.id())).isFalse();
        // Now an ordinary manual account.
        call(put("/api/v1/accounts/" + chequing + "/balance"), alex, "{\"currentBalance\":\"5.00\"}")
                .andExpect(status().isOk());
    }

    @Test
    void disconnectingCanAlsoRemoveImportedData() throws Exception {
        String connection = connect(alex);
        String id = JsonPath.read(connection, "$.id");
        String chequing = accountId(connection, "Mock Chequing");
        call(post("/api/v1/transactions"), alex, """
                {"description":"Cash from a friend","amount":"20.00","direction":"CREDIT","accountId":"%s"}
                """.formatted(chequing)).andExpect(status().isCreated());

        call(delete("/api/v1/bank/connections/" + id + "?deleteImported=true"), alex, null).andExpect(status().isNoContent());

        assertThat(transactions(alex, chequing)).singleElement()
                .satisfies(t -> assertThat(t.get("description")).isEqualTo("Cash from a friend"));
        String accounts = body(call(get("/api/v1/accounts"), alex, null));
        assertThat(field(accounts, chequing, "archived")).isEqualTo("true");
    }

    @Test
    void connectionsArePrivateToTheirOwner() throws Exception {
        String id = JsonPath.read(connect(alex), "$.id");
        Person blair = register("Blair", true);
        call(get("/api/v1/bank/connections"), blair, null).andExpect(jsonPath("$.length()").value(0));
        call(post("/api/v1/bank/connections/" + id + "/sync"), blair, null).andExpect(status().isNotFound());
        call(post("/api/v1/bank/link-token"), blair, "{\"connectionId\":\"" + id + "\"}").andExpect(status().isNotFound());
        call(delete("/api/v1/bank/connections/" + id), blair, null).andExpect(status().isNotFound());
        call(get("/api/v1/bank/connections"), alex, null).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void webhooksAreNotAcceptedForAProviderThatIsNotConfigured() throws Exception {
        mvc.perform(post("/api/v1/webhooks/plaid").contentType(MediaType.APPLICATION_JSON)
                .content("{\"webhook_type\":\"TRANSACTIONS\"}")).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/webhooks/mock").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void deletingTheAccountRevokesAndRemovesConnections() throws Exception {
        String id = JsonPath.read(connect(alex), "$.id");
        String token = accessToken(id);
        call(delete("/api/v1/users/me"), alex, "{\"password\":\"" + PASSWORD + "\"}").andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM financial_connections WHERE owner_user_id = ?::uuid",
                Integer.class, alex.id())).isZero();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> bank.provider().accounts(token))
                .hasMessageContaining("removed");
    }
}
