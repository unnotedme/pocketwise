package com.pocketwise.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.pocketwise.support.IntegrationTest;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
class DataExportIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    String register(String email) throws Exception {
        String res = mvc.perform(post("/api/v1/auth/register").header("X-Client-Type", "mobile").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"correct-horse-battery\",\"displayName\":\"Alex\",\"acceptTerms\":true}".formatted(email)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(res, "$.accessToken");
    }

    @Test
    void exportsYourOwnDataWithoutSecretsOrOtherPeoplesRecords() throws Exception {
        String me = register("export-" + UUID.randomUUID() + "@example.com");
        String other = register("export-other-" + UUID.randomUUID() + "@example.com");
        for (String[] t : List.of(new String[] {me, "Groceries at the market", "42.50"}, new String[] {other, "Someone else's lunch", "15.00"})) {
            mvc.perform(post("/api/v1/transactions").header("Authorization", "Bearer " + t[0]).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"description\":\"%s\",\"amount\":\"%s\",\"direction\":\"DEBIT\",\"transactionDate\":\"2026-12-01\"}".formatted(t[1], t[2])))
                    .andExpect(status().isCreated());
        }

        String body = mvc.perform(get("/api/v1/users/me/export").header("Authorization", "Bearer " + me))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"pocketwise-export.json\""))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn().getResponse().getContentAsString();

        assertThat((String) JsonPath.read(body, "$.format")).isEqualTo("pocketwise-export-v1");
        assertThat((String) JsonPath.read(body, "$.profile.display_name")).isEqualTo("Alex");
        List<String> descriptions = JsonPath.read(body, "$.transactions[*].description");
        assertThat(descriptions).containsExactly("Groceries at the market");
        // Exact decimal amounts, not floats.
        assertThat(body).contains("\"amount\": 42.50");
        assertThat((List<?>) JsonPath.read(body, "$.consents")).hasSize(2);
        assertThat(body).doesNotContain("password", "ip_hash", "encrypted_access_token", "owner_user_id", "idempotency_key");

        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_logs WHERE action = 'DATA_EXPORTED'", Integer.class)).isPositive();
        mvc.perform(get("/api/v1/users/me/export")).andExpect(status().isUnauthorized());
    }
}
