package com.pocketwise.moneytools;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.pocketwise.support.IntegrationTest;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

@IntegrationTest
class ImportIntegrationTest extends MoneyToolsTestBase {

    static final DateTimeFormatter MDY = DateTimeFormatter.ofPattern("MM/dd/yyyy");

    ResultActions preview(Person who, String accountId, String fileName, String content, String layout) throws Exception {
        var req = multipart("/api/v1/imports/preview");
        req.file(new MockMultipartFile("file", fileName, "text/csv", content.getBytes(StandardCharsets.UTF_8)));
        if (layout != null) req.file(new MockMultipartFile("layout", "", "application/json", layout.getBytes()));
        req.param("accountId", accountId);
        return call(req, who, null);
    }

    /** Sends every NEW row from a preview back as an import. */
    String importNew(Person who, String accountId, String previewJson) throws Exception {
        List<Map<String, Object>> rows = JsonPath.read(previewJson, "$.rows[?(@.status == 'NEW')]");
        StringBuilder sb = new StringBuilder();
        for (Map<String, Object> r : rows) {
            if (!sb.isEmpty()) sb.append(',');
            sb.append("""
                    {"date":"%s","description":"%s","amount":"%s","direction":"%s","fingerprint":"%s"%s}""".formatted(
                    r.get("date"), r.get("description"), r.get("amount"), r.get("direction"), r.get("fingerprint"),
                    r.get("suggestedCategoryId") == null ? "" : ",\"categoryId\":\"" + r.get("suggestedCategoryId") + "\""));
        }
        return body(call(post("/api/v1/imports"), who, """
                {"accountId":"%s","fileName":"statement.csv","format":"CSV","rows":[%s]}""".formatted(accountId, sb))
                .andExpect(status().isCreated()));
    }

    String csv(LocalDate base) {
        return """
                Date,Description,Amount
                %s,SOBEYS #432,-54.10
                %s,TIM HORTONS,-3.45
                %s,TIM HORTONS,-3.45
                %s,PAYROLL ACME,2100.00
                %s,Bad row,oops
                """.formatted(MDY.format(base), MDY.format(base.plusDays(1)), MDY.format(base.plusDays(1)),
                MDY.format(base.plusDays(2)), MDY.format(base.plusDays(3)));
    }

    @Test
    void previewImportReimportAndUndo() throws Exception {
        Person alex = register("Alex");
        String account = account(alex, "Everyday", "1000.00");
        call(post("/api/v1/category-rules"), alex, """
                {"matchText":"sobeys","categoryId":"%s"}""".formatted(GROCERIES)).andExpect(status().isCreated());
        LocalDate base = today().minusDays(40);
        tx(alex, "Coffee", "3.45", "DEBIT", base.plusDays(2), null, "\"accountId\":\"" + account + "\""); // entered by hand

        String p = body(preview(alex, account, "statement.csv", csv(base), null).andExpect(status().isOk()));
        assertThat((Integer) JsonPath.read(p, "$.counts.total")).isEqualTo(5);
        assertThat((Integer) JsonPath.read(p, "$.counts.errors")).isEqualTo(1);
        // One of the two identical coffees matches the hand-entered one; the other is new.
        assertThat((Integer) JsonPath.read(p, "$.counts.possibleDuplicates")).isEqualTo(1);
        assertThat((Integer) JsonPath.read(p, "$.counts.newRows")).isEqualTo(3);
        assertThat((String) JsonPath.read(p, "$.rows[0].suggestedCategoryId")).isEqualTo(GROCERIES);
        assertThat((String) JsonPath.read(p, "$.rows[1].fingerprint")).isNotEqualTo(JsonPath.read(p, "$.rows[2].fingerprint"));
        assertThat((Integer) JsonPath.read(p, "$.layout.amountColumn")).isEqualTo(2);
        // Nothing is saved by a preview.
        assertThat(jdbc.queryForObject("SELECT count(*) FROM transactions WHERE owner_user_id = ?::uuid", Integer.class,
                alex.id())).isEqualTo(1);

        String imported = importNew(alex, account, p);
        assertThat((Integer) JsonPath.read(imported, "$.importedCount")).isEqualTo(3);
        String importId = JsonPath.read(imported, "$.id");
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM transactions WHERE owner_user_id = ?::uuid AND source = 'FILE_IMPORT'
                  AND category_id = ?::uuid""", Integer.class, alex.id(), GROCERIES)).isEqualTo(1);

        // The same file again: the imported lines are recognized; sending them anyway skips them.
        String again = body(preview(alex, account, "statement.csv", csv(base), null).andExpect(status().isOk()));
        assertThat((Integer) JsonPath.read(again, "$.counts.alreadyImported")).isEqualTo(3);
        assertThat((Integer) JsonPath.read(again, "$.counts.newRows")).isEqualTo(0);
        String fp = JsonPath.read(p, "$.rows[0].fingerprint");
        call(post("/api/v1/imports"), alex, """
                {"accountId":"%s","fileName":"x.csv","format":"CSV","rows":[
                 {"date":"%s","description":"SOBEYS #432","amount":"54.10","direction":"DEBIT","fingerprint":"%s"}]}"""
                .formatted(account, base, fp)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.importedCount").value(0)).andExpect(jsonPath("$.skippedCount").value(1));

        call(get("/api/v1/imports"), alex, null).andExpect(status().isOk()).andExpect(jsonPath("$[1].accountName").value("Everyday"));
        call(delete("/api/v1/imports/" + importId), alex, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.undoneAt").isNotEmpty());
        call(delete("/api/v1/imports/" + importId), alex, null).andExpect(status().isUnprocessableContent());
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM transactions WHERE owner_user_id = ?::uuid AND source = 'FILE_IMPORT' AND deleted_at IS NULL""",
                Integer.class, alex.id())).isEqualTo(0);
        // After undoing, the same lines can be imported again.
        String afterUndo = body(preview(alex, account, "statement.csv", csv(base), null).andExpect(status().isOk()));
        assertThat((Integer) JsonPath.read(afterUndo, "$.counts.newRows")).isEqualTo(3);
    }

    @Test
    void handEnteredTransactionsWithoutAnAccountCountAsPossibleDuplicates() throws Exception {
        Person alex = register("Alex");
        String account = account(alex, "Everyday", "100.00");
        LocalDate base = today().minusDays(20);
        tx(alex, "Netflix", "16.99", "DEBIT", base.plusDays(1), null, null); // no account
        String p = body(preview(alex, account, "s.csv", """
                Date,Description,Amount
                %s,NETFLIX.COM,-16.99
                """.formatted(MDY.format(base)), null).andExpect(status().isOk()));
        assertThat((String) JsonPath.read(p, "$.rows[0].status")).isEqualTo("POSSIBLE_DUPLICATE");
        assertThat((String) JsonPath.read(p, "$.rows[0].message")).contains("with no account");
        // Someone else's account-less transaction never matches.
        Person sam = register("Sam");
        String samAccount = account(sam, "Sam's", "0.00");
        String q = body(preview(sam, samAccount, "s.csv", """
                Date,Description,Amount
                %s,NETFLIX.COM,-16.99
                """.formatted(MDY.format(base)), null).andExpect(status().isOk()));
        assertThat((String) JsonPath.read(q, "$.rows[0].status")).isEqualTo("NEW");
    }

    @Test
    void layoutOverridesAndOfx() throws Exception {
        Person alex = register("Alex");
        String account = account(alex, "Card", "0.00");
        String file = """
                Date,Description,Amount
                2026-12-01,Purchase,25.00
                2026-12-02,Payment - thank you,-300.00
                """;
        String flipped = body(preview(alex, account, "card.csv", file, """
                {"hasHeader":true,"dateColumn":0,"descriptionColumns":[1],"amountColumn":2,"dateOrder":"YMD","negativeIsMoneyIn":true}
                """).andExpect(status().isOk()));
        assertThat((String) JsonPath.read(flipped, "$.rows[0].direction")).isEqualTo("DEBIT");
        assertThat((String) JsonPath.read(flipped, "$.rows[1].direction")).isEqualTo("CREDIT");

        String ofx = """
                OFXHEADER:100
                <OFX><CURDEF>CAD<BANKTRANLIST>
                <STMTTRN><TRNTYPE>DEBIT<DTPOSTED>20261203<TRNAMT>-42.17<FITID>A1<NAME>NS POWER
                </BANKTRANLIST></OFX>
                """;
        String p = body(preview(alex, account, "statement.qfx", ofx, null).andExpect(status().isOk()));
        assertThat((String) JsonPath.read(p, "$.format")).isEqualTo("OFX");
        assertThat((String) JsonPath.read(p, "$.rows[0].fingerprint")).isEqualTo("ofx:A1");
        preview(alex, account, "usd.ofx", ofx.replace("CURDEF>CAD", "CURDEF>USD"), null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("in USD")));
    }

    @Test
    void importsAreValidatedAndPrivate() throws Exception {
        Person alex = register("Alex");
        Person sam = register("Sam");
        String account = account(alex, "Everyday", "100.00");
        preview(sam, account, "s.csv", csv(today()), null).andExpect(status().isBadRequest()); // not Sam's account
        preview(alex, account, "s.csv", "", null).andExpect(status().isBadRequest());
        preview(alex, account, "s.csv", "hello\nworld\n", null).andExpect(status().isUnprocessableContent());
        call(post("/api/v1/imports"), alex, """
                {"accountId":"%s","fileName":"x.csv","format":"CSV","rows":[
                 {"date":"%s","description":"X","amount":"5.00","direction":"DEBIT","categoryId":"%s","fingerprint":"csv:abc"}]}"""
                .formatted(account, today(), SALARY)).andExpect(status().isBadRequest()); // income category on money out
        call(post("/api/v1/imports"), alex, """
                {"accountId":"%s","fileName":"x.csv","format":"CSV","rows":[
                 {"date":"%s","description":"X","amount":"5.00","direction":"DEBIT","fingerprint":"not a fingerprint"}]}"""
                .formatted(account, today())).andExpect(status().isBadRequest());

        String id = JsonPath.read(body(call(post("/api/v1/imports"), alex, """
                {"accountId":"%s","fileName":"x.csv","format":"CSV","rows":[
                 {"date":"%s","description":"X","amount":"5.00","direction":"DEBIT","fingerprint":"csv:abc"}]}"""
                .formatted(account, today())).andExpect(status().isCreated())), "$.id");
        call(delete("/api/v1/imports/" + id), sam, null).andExpect(status().isNotFound());
        call(get("/api/v1/imports"), sam, null).andExpect(jsonPath("$.length()").value(0));
        // The imported transaction changes the balance like any other (it's dated after the balance was set).
        call(get("/api/v1/accounts"), alex, null).andExpect(jsonPath("$[0].currentBalance").value("95.00"));
    }
}
