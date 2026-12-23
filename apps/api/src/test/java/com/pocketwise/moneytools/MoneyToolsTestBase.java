package com.pocketwise.moneytools;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

/** Shared helpers for the phase 8 integration tests. */
abstract class MoneyToolsTestBase {

    static final String PASSWORD = "correct-horse-battery";
    static final String HOUSING = "00000000-0000-4000-8000-000000000101";
    static final String UTILITIES = "00000000-0000-4000-8000-000000000102";
    static final String GROCERIES = "00000000-0000-4000-8000-000000000103";
    static final String DINING = "00000000-0000-4000-8000-000000000104";
    static final String TRANSPORT = "00000000-0000-4000-8000-000000000105";
    static final String SUBSCRIPTIONS = "00000000-0000-4000-8000-000000000109";
    static final String SALARY = "00000000-0000-4000-8000-000000000201";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    record Person(String token, String id, String email) {}

    static LocalDate today() {
        return LocalDate.now(ZoneId.of("America/Halifax"));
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

    ResultActions call(AbstractMockHttpServletRequestBuilder<?> req, Person who, String json) throws Exception {
        if (who != null) req.header("Authorization", "Bearer " + who.token());
        if (json != null) req.contentType(MediaType.APPLICATION_JSON).content(json);
        return mvc.perform(req);
    }

    String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    String account(Person who, String name, String balance) throws Exception {
        return JsonPath.read(body(call(post("/api/v1/accounts"), who, """
                {"name":"%s","type":"CHEQUING","currentBalance":"%s"}
                """.formatted(name, balance)).andExpect(status().isCreated())), "$.id");
    }

    String tx(Person who, String description, String amount, String direction, LocalDate date, String category,
            String extra) throws Exception {
        return JsonPath.read(body(call(post("/api/v1/transactions"), who, """
                {"description":"%s","amount":"%s","direction":"%s","transactionDate":"%s"%s%s}
                """.formatted(description, amount, direction, date,
                category == null ? "" : ",\"categoryId\":\"" + category + "\"",
                extra == null ? "" : "," + extra)).andExpect(status().isCreated())), "$.id");
    }
}
