package com.pocketwise.bank.provider.plaid;

import com.pocketwise.account.entity.AccountType;
import com.pocketwise.bank.config.BankProperties;
import com.pocketwise.bank.provider.BankDataProvider;
import com.pocketwise.bank.provider.ProviderException;
import com.pocketwise.bank.provider.ProviderException.Code;
import com.pocketwise.bank.provider.ProviderModels.ExchangedItem;
import com.pocketwise.bank.provider.ProviderModels.LinkToken;
import com.pocketwise.bank.provider.ProviderModels.ProviderAccount;
import com.pocketwise.bank.provider.ProviderModels.ProviderTransaction;
import com.pocketwise.bank.provider.ProviderModels.SyncPage;
import com.pocketwise.bank.provider.ProviderModels.WebhookNotice;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Plaid adapter (REST, https://plaid.com/docs/api/). Credentials come from configuration; access tokens are
 * passed in from the caller (decrypted just for the call) and never logged. Error logs carry Plaid's
 * error code and request id only.
 */
public class PlaidBankDataProvider implements BankDataProvider {

    private static final Logger log = LoggerFactory.getLogger(PlaidBankDataProvider.class);
    private static final int SYNC_PAGE_SIZE = 500;

    private final BankProperties.Plaid config;
    private final RestClient http;
    private final ObjectMapper json;
    private final PlaidWebhookVerifier verifier;

    public PlaidBankDataProvider(BankProperties.Plaid config, RestClient.Builder builder, ObjectMapper json,
            PlaidWebhookVerifier verifier) {
        if (blank(config.clientId()) || blank(config.secret())) {
            throw new IllegalStateException("pocketwise.bank.provider=plaid needs PLAID_CLIENT_ID and PLAID_SECRET");
        }
        this.config = config;
        this.json = json;
        this.verifier = verifier;
        this.http = builder.baseUrl(config.baseUrl())
                .defaultHeader("Plaid-Version", "2020-09-14")
                .build();
    }

    @Override
    public String id() {
        return "PLAID";
    }

    @Override
    public String label() {
        return "Plaid";
    }

    @Override
    public boolean isMock() {
        return false;
    }

    @Override
    public LinkToken createLinkToken(UUID userId, String accessToken) {
        Map<String, Object> body = auth();
        body.put("client_name", config.clientName());
        body.put("language", "en");
        body.put("country_codes", config.countryCodes());
        body.put("user", Map.of("client_user_id", userId.toString()));
        if (accessToken != null) {
            body.put("access_token", accessToken); // update mode
        } else {
            body.put("products", List.of("transactions"));
            body.put("transactions", Map.of("days_requested", 90));
        }
        if (!blank(config.webhookUrl())) body.put("webhook", config.webhookUrl());
        if (!blank(config.redirectUri())) body.put("redirect_uri", config.redirectUri());
        JsonNode res = post("/link/token/create", body);
        return new LinkToken(text(res, "link_token"), Instant.parse(text(res, "expiration")));
    }

    @Override
    public ExchangedItem exchange(String publicToken) {
        Map<String, Object> body = auth();
        body.put("public_token", publicToken);
        JsonNode res = post("/item/public_token/exchange", body);
        String accessToken = text(res, "access_token");
        return new ExchangedItem(accessToken, text(res, "item_id"), institutionName(accessToken));
    }

    @Override
    public List<ProviderAccount> accounts(String accessToken) {
        Map<String, Object> body = auth();
        body.put("access_token", accessToken);
        List<ProviderAccount> out = new ArrayList<>();
        for (JsonNode a : post("/accounts/get", body).path("accounts")) {
            ProviderAccount account = toAccount(a);
            if (account != null) out.add(account);
        }
        return out;
    }

    @Override
    public SyncPage sync(String accessToken, String cursor) {
        Map<String, Object> body = auth();
        body.put("access_token", accessToken);
        body.put("count", SYNC_PAGE_SIZE);
        if (!blank(cursor)) body.put("cursor", cursor);
        JsonNode res = post("/transactions/sync", body);
        List<ProviderTransaction> added = new ArrayList<>();
        res.path("added").forEach(t -> added.add(toTransaction(t)));
        List<ProviderTransaction> modified = new ArrayList<>();
        res.path("modified").forEach(t -> modified.add(toTransaction(t)));
        List<String> removed = new ArrayList<>();
        res.path("removed").forEach(t -> removed.add(text(t, "transaction_id")));
        List<ProviderAccount> accounts = new ArrayList<>();
        res.path("accounts").forEach(a -> {
            ProviderAccount account = toAccount(a);
            if (account != null) accounts.add(account);
        });
        return new SyncPage(added, modified, removed, text(res, "next_cursor"), res.path("has_more").asBoolean(false),
                accounts);
    }

    @Override
    public void remove(String accessToken) {
        Map<String, Object> body = auth();
        body.put("access_token", accessToken);
        post("/item/remove", body);
    }

    @Override
    public Optional<WebhookNotice> parseWebhook(String rawBody, Map<String, String> headers) {
        verifier.verify(rawBody, headers.get("plaid-verification"), this::verificationKey);
        JsonNode body = json.readTree(rawBody);
        String type = text(body, "webhook_type");
        String code = text(body, "webhook_code");
        String itemId = text(body, "item_id");
        String errorCode = text(body.path("error"), "error_code");
        WebhookNotice.Action action = switch (type + ":" + code) {
            case "TRANSACTIONS:SYNC_UPDATES_AVAILABLE", "ITEM:NEW_ACCOUNTS_AVAILABLE" -> WebhookNotice.Action.SYNC;
            case "ITEM:ERROR" -> "ITEM_LOGIN_REQUIRED".equals(errorCode) ? WebhookNotice.Action.NEEDS_REAUTH
                    : WebhookNotice.Action.IGNORE;
            case "ITEM:PENDING_EXPIRATION", "ITEM:PENDING_DISCONNECT" -> WebhookNotice.Action.NEEDS_REAUTH;
            case "ITEM:LOGIN_REPAIRED" -> WebhookNotice.Action.REPAIRED;
            case "ITEM:USER_PERMISSION_REVOKED", "ITEM:USER_ACCOUNT_REVOKED" -> WebhookNotice.Action.REVOKED;
            default -> WebhookNotice.Action.IGNORE;
        };
        return Optional.of(new WebhookNotice(type + ":" + code, itemId, action));
    }

    // ---- Mapping --------------------------------------------------------------------------------

    static ProviderAccount toAccount(JsonNode a) {
        JsonNode balances = a.path("balances");
        String currency = text(balances, "iso_currency_code");
        if (currency == null) {
            return null; // unofficial currencies (e.g. crypto) aren't supported
        }
        AccountType type = accountType(text(a, "type"), text(a, "subtype"));
        boolean liability = type.isLiability() || "loan".equals(text(a, "type"));
        BigDecimal current = decimal(balances.path("current"));
        BigDecimal available = decimal(balances.path("available"));
        if (current == null) current = available == null ? BigDecimal.ZERO : available;
        String name = text(a, "name");
        return new ProviderAccount(text(a, "account_id"), name == null ? "Bank account" : name, type, currency,
                text(a, "mask"), liability ? current.negate() : current, liability ? null : available);
    }

    static AccountType accountType(String type, String subtype) {
        String sub = subtype == null ? "" : subtype;
        if (type == null) return AccountType.OTHER;
        return switch (type) {
            case "depository" -> switch (sub) {
                case "savings", "hsa", "cd", "money market" -> AccountType.SAVINGS;
                default -> AccountType.CHEQUING;
            };
            case "credit" -> AccountType.CREDIT_CARD;
            case "loan" -> sub.contains("line of credit") ? AccountType.LINE_OF_CREDIT : AccountType.OTHER;
            case "investment", "brokerage" -> AccountType.INVESTMENT;
            default -> AccountType.OTHER;
        };
    }

    static ProviderTransaction toTransaction(JsonNode t) {
        BigDecimal amount = decimal(t.path("amount"));
        String merchant = text(t, "merchant_name");
        String description = merchant != null ? merchant : text(t, "name");
        JsonNode pfc = t.path("personal_finance_category");
        return new ProviderTransaction(text(t, "transaction_id"), text(t, "account_id"),
                amount == null ? BigDecimal.ZERO : amount.abs(),
                amount != null && amount.signum() > 0, // Plaid: positive = money out of the account
                text(t, "iso_currency_code"), LocalDate.parse(text(t, "date")),
                description == null ? "Bank transaction" : description, t.path("pending").asBoolean(false),
                text(t, "pending_transaction_id"), PlaidCategories.hint(text(pfc, "primary"), text(pfc, "detailed")));
    }

    // ---- HTTP -----------------------------------------------------------------------------------

    private String institutionName(String accessToken) {
        try {
            Map<String, Object> body = auth();
            body.put("access_token", accessToken);
            String institutionId = text(post("/item/get", body).path("item"), "institution_id");
            if (institutionId == null) return "Your bank";
            Map<String, Object> inst = auth();
            inst.put("institution_id", institutionId);
            inst.put("country_codes", config.countryCodes());
            String name = text(post("/institutions/get_by_id", inst).path("institution"), "name");
            return name == null ? "Your bank" : name;
        } catch (ProviderException e) {
            return "Your bank";
        }
    }

    private String verificationKey(String keyId) {
        Map<String, Object> body = auth();
        body.put("key_id", keyId);
        return post("/webhook_verification_key/get", body).path("key").toString();
    }

    private Map<String, Object> auth() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("client_id", config.clientId());
        body.put("secret", config.secret());
        return body;
    }

    private JsonNode post(String path, Map<String, Object> body) {
        try {
            return http.post().uri(path).contentType(MediaType.APPLICATION_JSON).body(body).retrieve()
                    .onStatus(HttpStatusCode::isError, (req, res) -> {
                        JsonNode err;
                        try {
                            err = json.readTree(new String(res.getBody().readAllBytes(), StandardCharsets.UTF_8));
                        } catch (Exception e) {
                            err = json.createObjectNode();
                        }
                        throw toException(path, res.getStatusCode().value(), err);
                    })
                    .body(JsonNode.class);
        } catch (ResourceAccessException e) {
            throw new ProviderException(Code.UNAVAILABLE, "Plaid didn't respond");
        }
    }

    static ProviderException toException(String path, int status, JsonNode err) {
        String type = text(err, "error_type");
        String code = text(err, "error_code");
        log.warn("Plaid {} failed: status={} type={} code={} request_id={}", path, status, type, code,
                text(err, "request_id"));
        Code mapped;
        if ("ITEM_LOGIN_REQUIRED".equals(code) || "PENDING_EXPIRATION".equals(code)) mapped = Code.LOGIN_REQUIRED;
        else if ("TRANSACTIONS_SYNC_MUTATION_DURING_PAGINATION".equals(code)) mapped = Code.SYNC_RESTART;
        else if ("ITEM_NOT_FOUND".equals(code) || "ACCESS_NOT_GRANTED".equals(code)
                || "USER_PERMISSION_REVOKED".equals(code) || "INVALID_ACCESS_TOKEN".equals(code)) mapped = Code.REVOKED;
        else if ("RATE_LIMIT_EXCEEDED".equals(type) || status == 429) mapped = Code.RATE_LIMITED;
        else if (status >= 500 || "INSTITUTION_ERROR".equals(type) || "API_ERROR".equals(type)) mapped = Code.UNAVAILABLE;
        else mapped = Code.INVALID_REQUEST;
        return new ProviderException(mapped, "Plaid error " + (code == null ? status : code));
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node == null ? null : node.get(field);
        return v == null || v.isNull() ? null : v.asString();
    }

    private static BigDecimal decimal(JsonNode v) {
        if (v == null || v.isNull() || v.isMissingNode()) return null;
        BigDecimal d = v.isNumber() ? v.decimalValue() : new BigDecimal(v.asString());
        return d.setScale(2, java.math.RoundingMode.HALF_UP);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
