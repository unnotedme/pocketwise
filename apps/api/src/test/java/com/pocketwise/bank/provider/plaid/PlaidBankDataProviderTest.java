package com.pocketwise.bank.provider.plaid;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.pocketwise.account.entity.AccountType;
import com.pocketwise.bank.config.BankProperties;
import com.pocketwise.bank.provider.ProviderException;
import com.pocketwise.bank.provider.ProviderModels.CategoryHint;
import com.pocketwise.bank.provider.ProviderModels.ProviderTransaction;
import com.pocketwise.bank.provider.ProviderModels.SyncPage;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/** The Plaid adapter against recorded-shape responses; no network, no credentials. */
class PlaidBankDataProviderTest {

    static final String BASE = "https://sandbox.plaid.com";

    MockRestServiceServer server;
    PlaidBankDataProvider plaid;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        var config = new BankProperties.Plaid("client-id", "test-secret", "sandbox", "https://example.test/hook",
                "Pocketwise", List.of("CA"), null);
        plaid = new PlaidBankDataProvider(config, builder, JsonMapper.builder().build(),
                new PlaidWebhookVerifier(Clock.systemUTC()));
    }

    @Test
    void syncMapsSignsBalancesAndCategories() {
        server.expect(requestTo(BASE + "/transactions/sync")).andExpect(method(HttpMethod.POST))
                .andExpect(header("Plaid-Version", "2020-09-14"))
                .andExpect(jsonPath("$.client_id").value("client-id"))
                .andExpect(jsonPath("$.access_token").value("access-sandbox-1"))
                .andExpect(jsonPath("$.cursor").doesNotExist())
                .andRespond(withSuccess("""
                        {"added":[
                          {"transaction_id":"t1","account_id":"a1","amount":12.5,"iso_currency_code":"CAD",
                           "date":"2026-12-18","name":"TIM HORTONS #123","merchant_name":"Tim Hortons","pending":true,
                           "personal_finance_category":{"primary":"FOOD_AND_DRINK","detailed":"FOOD_AND_DRINK_COFFEE"}},
                          {"transaction_id":"t2","account_id":"a1","amount":-2000,"iso_currency_code":"CAD",
                           "date":"2026-12-15","name":"PAYROLL","pending":false,"pending_transaction_id":"p0",
                           "personal_finance_category":{"primary":"INCOME","detailed":"INCOME_WAGES"}}],
                         "modified":[],"removed":[{"transaction_id":"gone"}],
                         "accounts":[
                          {"account_id":"a1","name":"Chequing","mask":"1234","type":"depository","subtype":"checking",
                           "balances":{"current":1500.1,"available":1400,"iso_currency_code":"CAD"}},
                          {"account_id":"a2","name":"Visa","mask":"9876","type":"credit","subtype":"credit card",
                           "balances":{"current":410.25,"available":1589.75,"iso_currency_code":"CAD"}},
                          {"account_id":"a3","name":"Coins","type":"other",
                           "balances":{"current":1,"unofficial_currency_code":"BTC"}}],
                         "next_cursor":"c1","has_more":false,"request_id":"r1"}
                        """, MediaType.APPLICATION_JSON));

        SyncPage page = plaid.sync("access-sandbox-1", null);

        ProviderTransaction coffee = page.added().get(0);
        assertThat(coffee.description()).isEqualTo("Tim Hortons");
        assertThat(coffee.amount()).isEqualByComparingTo("12.50");
        assertThat(coffee.outflow()).isTrue();
        assertThat(coffee.pending()).isTrue();
        assertThat(coffee.category()).isEqualTo(CategoryHint.DINING);
        ProviderTransaction pay = page.added().get(1);
        assertThat(pay.outflow()).isFalse();
        assertThat(pay.amount()).isEqualByComparingTo("2000.00");
        assertThat(pay.pendingTransactionId()).isEqualTo("p0");
        assertThat(pay.category()).isEqualTo(CategoryHint.SALARY);
        assertThat(page.removed()).containsExactly("gone");
        assertThat(page.nextCursor()).isEqualTo("c1");
        assertThat(page.hasMore()).isFalse();

        assertThat(page.accounts()).hasSize(2); // the unofficial-currency account is skipped
        assertThat(page.accounts().get(0).type()).isEqualTo(AccountType.CHEQUING);
        assertThat(page.accounts().get(0).currentBalance()).isEqualByComparingTo("1500.10");
        assertThat(page.accounts().get(0).availableBalance()).isEqualByComparingTo("1400.00");
        assertThat(page.accounts().get(1).type()).isEqualTo(AccountType.CREDIT_CARD);
        assertThat(page.accounts().get(1).currentBalance()).isEqualByComparingTo(new BigDecimal("-410.25"));
        server.verify();
    }

    @Test
    void errorsMapToCalmCodes() {
        expectError("ITEM_ERROR", "ITEM_LOGIN_REQUIRED", HttpStatus.BAD_REQUEST);
        assertThatThrownBy(() -> plaid.sync("t", "c")).isInstanceOf(ProviderException.class)
                .extracting(e -> ((ProviderException) e).code()).isEqualTo(ProviderException.Code.LOGIN_REQUIRED);
        server.reset();
        expectError("TRANSACTIONS_ERROR", "TRANSACTIONS_SYNC_MUTATION_DURING_PAGINATION", HttpStatus.BAD_REQUEST);
        assertThatThrownBy(() -> plaid.sync("t", "c"))
                .extracting(e -> ((ProviderException) e).code()).isEqualTo(ProviderException.Code.SYNC_RESTART);
        server.reset();
        expectError("RATE_LIMIT_EXCEEDED", "TRANSACTIONS_LIMIT", HttpStatus.TOO_MANY_REQUESTS);
        assertThatThrownBy(() -> plaid.sync("t", "c"))
                .extracting(e -> ((ProviderException) e).code()).isEqualTo(ProviderException.Code.RATE_LIMITED);
        server.reset();
        expectError("API_ERROR", "INTERNAL_SERVER_ERROR", HttpStatus.INTERNAL_SERVER_ERROR);
        assertThatThrownBy(() -> plaid.sync("t", "c"))
                .extracting(e -> ((ProviderException) e).code()).isEqualTo(ProviderException.Code.UNAVAILABLE);
        server.reset();
        expectError("INVALID_INPUT", "INVALID_PUBLIC_TOKEN", HttpStatus.BAD_REQUEST);
        assertThatThrownBy(() -> plaid.sync("t", "c"))
                .extracting(e -> ((ProviderException) e).code()).isEqualTo(ProviderException.Code.INVALID_REQUEST);
    }

    @Test
    void exchangeLooksUpTheInstitutionName() {
        server.expect(requestTo(BASE + "/item/public_token/exchange"))
                .andExpect(jsonPath("$.public_token").value("public-sandbox-1"))
                .andRespond(withSuccess("{\"access_token\":\"access-sandbox-9\",\"item_id\":\"item-9\"}",
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE + "/item/get"))
                .andRespond(withSuccess("{\"item\":{\"institution_id\":\"ins_1\"}}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE + "/institutions/get_by_id"))
                .andExpect(jsonPath("$.country_codes[0]").value("CA"))
                .andRespond(withSuccess("{\"institution\":{\"name\":\"Maritime Credit Union\"}}",
                        MediaType.APPLICATION_JSON));

        var item = plaid.exchange("public-sandbox-1");
        assertThat(item.itemId()).isEqualTo("item-9");
        assertThat(item.accessToken()).isEqualTo("access-sandbox-9");
        assertThat(item.institutionName()).isEqualTo("Maritime Credit Union");
        assertThat(item.toString()).doesNotContain("access-sandbox-9");
    }

    @Test
    void linkTokenUsesUpdateModeForRepairs() {
        server.expect(requestTo(BASE + "/link/token/create"))
                .andExpect(jsonPath("$.access_token").value("access-sandbox-1"))
                .andExpect(jsonPath("$.products").doesNotExist())
                .andExpect(jsonPath("$.webhook").value("https://example.test/hook"))
                .andRespond(withSuccess("{\"link_token\":\"link-sandbox-1\",\"expiration\":\"2026-12-20T16:00:00Z\"}",
                        MediaType.APPLICATION_JSON));
        assertThat(plaid.createLinkToken(java.util.UUID.randomUUID(), "access-sandbox-1").token())
                .isEqualTo("link-sandbox-1");
    }

    @Test
    void refusesToStartWithoutCredentials() {
        var config = new BankProperties.Plaid("", "", "sandbox", null, null, null, null);
        assertThatThrownBy(() -> new PlaidBankDataProvider(config, RestClient.builder(), JsonMapper.builder().build(),
                new PlaidWebhookVerifier(Clock.systemUTC()))).hasMessageContaining("PLAID_CLIENT_ID");
    }

    void expectError(String type, String code, HttpStatus status) {
        server.expect(requestTo(BASE + "/transactions/sync")).andRespond(withStatus(status)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"error_type\":\"%s\",\"error_code\":\"%s\",\"request_id\":\"r\"}".formatted(type, code)));
    }
}
