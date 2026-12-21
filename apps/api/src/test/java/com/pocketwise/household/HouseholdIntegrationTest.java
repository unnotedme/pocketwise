package com.pocketwise.household;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.pocketwise.notification.email.EmailMessage;
import com.pocketwise.support.CapturingEmailSender;
import com.pocketwise.support.IntegrationTest;
import java.time.LocalDate;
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

/**
 * Households, sharing and the privacy rule: PRIVATE records are never visible to another member,
 * through any endpoint; SHARED records are read-only to the rest of the household.
 */
@IntegrationTest
class HouseholdIntegrationTest {

    static final String PASSWORD = "correct-horse-battery";
    static final String GROCERIES = "00000000-0000-4000-8000-000000000103";
    static final String DINING = "00000000-0000-4000-8000-000000000104";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired CapturingEmailSender emails;

    record Person(String token, String id, String email) {}

    Person alex;
    Person blair;
    Person casey;
    LocalDate today;

    @BeforeEach
    void setUp() throws Exception {
        alex = register("Alex", true);
        blair = register("Blair", true);
        casey = register("Casey", true);
        today = LocalDate.now(ZoneId.of("America/Halifax"));
    }

    // ---- helpers ------------------------------------------------------------------------------

    Person register(String name, boolean verified) throws Exception {
        String email = name.toLowerCase() + "-" + UUID.randomUUID() + "@example.com";
        String body = mvc.perform(post("/api/v1/auth/register").header("X-Client-Type", "mobile")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"email":"%s","password":"%s","displayName":"%s","acceptTerms":true}
                                """.formatted(email, PASSWORD, name)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(body, "$.user.id");
        if (verified) {
            jdbc.update("UPDATE users SET email_verified_at = now() WHERE id = ?::uuid", id);
        }
        return new Person(JsonPath.read(body, "$.accessToken"), id, email);
    }

    ResultActions call(MockHttpServletRequestBuilder req, Person who, String json) throws Exception {
        req.header("Authorization", "Bearer " + who.token());
        if (json != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(req);
    }

    String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    /** Alex creates a household and Blair joins it. */
    void household() throws Exception {
        call(post("/api/v1/household"), alex, "{\"name\":\"Home\"}").andExpect(status().isCreated());
        String mine = body(call(post("/api/v1/household/invitations"), alex,
                "{\"email\":\"" + blair.email().toUpperCase() + "\"}").andExpect(status().isCreated()));
        assertThat(JsonPath.<List<?>>read(mine, "$.household.pendingInvitations")).hasSize(1);
        String invites = body(call(get("/api/v1/household"), blair, null).andExpect(status().isOk()));
        String invitationId = JsonPath.read(invites, "$.invitations[0].id");
        call(post("/api/v1/household-invitations/" + invitationId + "/accept"), blair, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.household.myRole").value("MEMBER"))
                .andExpect(jsonPath("$.household.members.length()").value(2));
    }

    String transaction(Person who, String description, String amount, String ownership, String categoryId)
            throws Exception {
        return JsonPath.read(body(call(post("/api/v1/transactions"), who, """
                {"description":"%s","amount":"%s","ownership":"%s"%s}
                """.formatted(description, amount, ownership, categoryId == null ? "" : ",\"categoryId\":\"" + categoryId + "\""))
                .andExpect(status().isCreated())), "$.id");
    }

    List<String> householdDescriptions(Person who) throws Exception {
        return JsonPath.read(body(call(get("/api/v1/transactions?scope=HOUSEHOLD"), who, null)
                .andExpect(status().isOk())), "$.items[*].description");
    }

    // ---- membership ----------------------------------------------------------------------------

    @Nested
    class Membership {

        @Test
        void unverifiedUsersCanNeitherCreateNorSeeInvitations() throws Exception {
            Person dana = register("Dana", false);
            call(post("/api/v1/household"), dana, "{\"name\":\"Mine\"}").andExpect(status().isUnprocessableContent());

            call(post("/api/v1/household"), alex, "{\"name\":\"Home\"}").andExpect(status().isCreated());
            call(post("/api/v1/household/invitations"), alex, "{\"email\":\"" + dana.email() + "\"}")
                    .andExpect(status().isCreated());
            call(get("/api/v1/household"), dana, null).andExpect(status().isOk())
                    .andExpect(jsonPath("$.household").doesNotExist())
                    .andExpect(jsonPath("$.emailVerified").value(false))
                    .andExpect(jsonPath("$.invitations.length()").value(0));
        }

        @Test
        void invitationEmailCarriesNoTokenAndOnlyTheInviteeCanAccept() throws Exception {
            call(post("/api/v1/household"), alex, "{\"name\":\"Home\"}").andExpect(status().isCreated());
            String mine = body(call(post("/api/v1/household/invitations"), alex, "{\"email\":\"" + blair.email() + "\"}"));
            String invitationId = JsonPath.read(mine, "$.household.pendingInvitations[0].id");

            List<EmailMessage> sent = emails.sentTo(blair.email()).stream()
                    .filter(m -> m.subject().contains("invited you")).toList();
            assertThat(sent).hasSize(1);
            assertThat(sent.getFirst().textBody()).contains("Home").doesNotContain("token=").doesNotContain(invitationId);

            call(post("/api/v1/household-invitations/" + invitationId + "/accept"), casey, null)
                    .andExpect(status().isNotFound());
            call(post("/api/v1/household-invitations/" + invitationId + "/accept"), blair, null)
                    .andExpect(status().isOk());
            call(post("/api/v1/household-invitations/" + invitationId + "/accept"), blair, null)
                    .andExpect(status().isNotFound());
        }

        @Test
        void onlyOwnersManageMembership() throws Exception {
            household();
            call(post("/api/v1/household/invitations"), blair, "{\"email\":\"" + casey.email() + "\"}")
                    .andExpect(status().isForbidden());
            call(delete("/api/v1/household/members/" + alex.id()), blair, null).andExpect(status().isForbidden());
            call(delete("/api/v1/household/members/" + blair.id()), alex, null).andExpect(status().isOk())
                    .andExpect(jsonPath("$.household.members.length()").value(1));
            call(get("/api/v1/household"), blair, null).andExpect(jsonPath("$.household").doesNotExist());
        }

        @Test
        void oneHouseholdAtATime() throws Exception {
            household();
            call(post("/api/v1/household"), casey, "{\"name\":\"Other\"}").andExpect(status().isCreated());
            String mine = body(call(post("/api/v1/household/invitations"), casey, "{\"email\":\"" + blair.email() + "\"}"));
            String invitationId = JsonPath.read(mine, "$.household.pendingInvitations[0].id");
            call(post("/api/v1/household-invitations/" + invitationId + "/accept"), blair, null)
                    .andExpect(status().isUnprocessableContent());
            call(post("/api/v1/household"), blair, "{\"name\":\"Third\"}").andExpect(status().isUnprocessableContent());
        }

        @Test
        void whenTheLastOwnerLeavesTheLongestMemberBecomesOwner() throws Exception {
            household();
            call(post("/api/v1/household/leave"), alex, null).andExpect(status().isOk())
                    .andExpect(jsonPath("$.household").doesNotExist());
            call(get("/api/v1/household"), blair, null).andExpect(jsonPath("$.household.myRole").value("OWNER"))
                    .andExpect(jsonPath("$.household.members.length()").value(1));
        }

        @Test
        void aHouseholdNeedsAnOwner() throws Exception {
            household();
            call(put("/api/v1/household/members/" + alex.id() + "/role"), alex, "{\"role\":\"MEMBER\"}")
                    .andExpect(status().isUnprocessableContent());
            call(put("/api/v1/household/members/" + blair.id() + "/role"), alex, "{\"role\":\"OWNER\"}")
                    .andExpect(status().isOk());
            call(put("/api/v1/household/members/" + alex.id() + "/role"), alex, "{\"role\":\"MEMBER\"}")
                    .andExpect(status().isOk()).andExpect(jsonPath("$.household.myRole").value("MEMBER"));
        }
    }

    // ---- privacy ---------------------------------------------------------------------------------

    @Nested
    class Privacy {

        @Test
        void privateTransactionsAreInvisibleToOtherMembers() throws Exception {
            household();
            String secret = transaction(alex, "Birthday gift", "80.00", "PRIVATE", null);
            String shared = transaction(alex, "Groceries", "120.00", "SHARED", GROCERIES);

            assertThat(householdDescriptions(blair)).containsExactly("Groceries");
            call(get("/api/v1/transactions/" + secret), blair, null).andExpect(status().isNotFound());
            call(get("/api/v1/transactions"), blair, null).andExpect(jsonPath("$.items.length()").value(0));
            call(get("/api/v1/transactions/" + shared), blair, null).andExpect(status().isOk())
                    .andExpect(jsonPath("$.editable").value(false))
                    .andExpect(jsonPath("$.ownerName").value("Alex"))
                    .andExpect(jsonPath("$.categoryName").value("Groceries"));
        }

        @Test
        void sharedTransactionsAreReadOnlyToOthers() throws Exception {
            household();
            String shared = transaction(alex, "Groceries", "120.00", "SHARED", GROCERIES);
            call(put("/api/v1/transactions/" + shared), blair, "{\"description\":\"Mine now\",\"amount\":\"1.00\"}")
                    .andExpect(status().isForbidden());
            call(delete("/api/v1/transactions/" + shared), blair, null).andExpect(status().isForbidden());
            // A stranger can't even tell it exists.
            call(get("/api/v1/transactions/" + shared), casey, null).andExpect(status().isNotFound());
            call(delete("/api/v1/transactions/" + shared), casey, null).andExpect(status().isNotFound());
        }

        @Test
        void accountDetailsOfSharedTransactionsStayWithTheOwner() throws Exception {
            household();
            String account = JsonPath.read(body(call(post("/api/v1/accounts"), alex,
                    "{\"name\":\"Chequing\",\"type\":\"CHEQUING\",\"currentBalance\":\"500.00\"}")
                    .andExpect(status().isCreated())), "$.id");
            String id = JsonPath.read(body(call(post("/api/v1/transactions"), alex, """
                    {"description":"Hydro","amount":"90.00","ownership":"SHARED","accountId":"%s","paymentMethod":"DEBIT_CARD"}
                    """.formatted(account)).andExpect(status().isCreated())), "$.id");
            call(get("/api/v1/transactions/" + id), blair, null)
                    .andExpect(jsonPath("$.accountId").doesNotExist())
                    .andExpect(jsonPath("$.paymentMethod").doesNotExist());
            call(get("/api/v1/accounts"), blair, null).andExpect(jsonPath("$.length()").value(0));
        }

        @Test
        void sharingNeedsAHouseholdAndTransfersCantBeShared() throws Exception {
            call(post("/api/v1/transactions"), casey, "{\"description\":\"x\",\"amount\":\"1.00\",\"ownership\":\"SHARED\"}")
                    .andExpect(status().isBadRequest());
            call(get("/api/v1/transactions?scope=HOUSEHOLD"), casey, null).andExpect(status().isOk())
                    .andExpect(jsonPath("$.items.length()").value(0));
        }

        @Test
        void otherHouseholdsSeeNothing() throws Exception {
            household();
            transaction(alex, "Groceries", "120.00", "SHARED", GROCERIES);
            call(post("/api/v1/household"), casey, "{\"name\":\"Elsewhere\"}").andExpect(status().isCreated());
            assertThat(householdDescriptions(casey)).isEmpty();
            call(get("/api/v1/bills?scope=HOUSEHOLD"), casey, null).andExpect(jsonPath("$.length()").value(0));
        }

        @Test
        void leavingMakesYourSharedRecordsPrivateAgain() throws Exception {
            household();
            String shared = transaction(blair, "Takeout", "40.00", "SHARED", DINING);
            assertThat(householdDescriptions(alex)).containsExactly("Takeout");

            call(post("/api/v1/household/leave"), blair, null).andExpect(status().isOk());
            assertThat(householdDescriptions(alex)).isEmpty();
            call(get("/api/v1/transactions/" + shared), alex, null).andExpect(status().isNotFound());
            call(get("/api/v1/transactions/" + shared), blair, null).andExpect(status().isOk())
                    .andExpect(jsonPath("$.ownership").value("PRIVATE"));
        }

        @Test
        void privateIncomeIsNeverReadForTheHousehold() throws Exception {
            household();
            call(post("/api/v1/income-sources"), blair, """
                    {"name":"Job","type":"EMPLOYMENT","amount":"3000.00","schedule":{"frequency":"MONTHLY","startDate":"%s"}}
                    """.formatted(today.plusDays(3))).andExpect(status().isCreated());
            call(get("/api/v1/household/summary"), alex, null).andExpect(status().isOk())
                    .andExpect(jsonPath("$.members[?(@.displayName=='Blair')].sharedIncomeMonthly").value(
                            org.hamcrest.Matchers.contains((Object) null)));
        }
    }

    // ---- shared bills ----------------------------------------------------------------------------

    @Nested
    class SharedBills {

        String sharedBill(String responsible) throws Exception {
            return JsonPath.read(body(call(post("/api/v1/bills"), alex, """
                    {"name":"Rent","amount":"1500.00","schedule":{"frequency":"MONTHLY","startDate":"%s"},
                     "ownership":"SHARED"%s}
                    """.formatted(today.plusDays(2), responsible == null ? "" : ",\"responsibleUserId\":\"" + responsible + "\""))
                    .andExpect(status().isCreated())), "$.id");
        }

        String occurrenceFor(Person who) throws Exception {
            return JsonPath.read(body(call(get("/api/v1/bill-occurrences?scope=HOUSEHOLD&from=%s&to=%s"
                    .formatted(today, today.plusDays(10))), who, null).andExpect(status().isOk())), "$[0].id");
        }

        @Test
        void anyMemberCanPayASharedBillButOnlyTheOwnerEditsIt() throws Exception {
            household();
            String billId = sharedBill(null);
            call(get("/api/v1/bills?scope=HOUSEHOLD"), blair, null).andExpect(jsonPath("$[0].editable").value(false));
            call(put("/api/v1/bills/" + billId), blair, """
                    {"name":"Mine","amount":"1.00","schedule":{"frequency":"MONTHLY","startDate":"%s"}}
                    """.formatted(today)).andExpect(status().isNotFound());

            String occ = occurrenceFor(blair);
            call(post("/api/v1/bill-occurrences/" + occ + "/skip"), blair, null).andExpect(status().isForbidden());
            String paid = body(call(post("/api/v1/bill-occurrences/" + occ + "/payments"), blair, "{}")
                    .andExpect(status().isCreated()));
            assertThat(JsonPath.<String>read(paid, "$.status")).isEqualTo("PAID");
            assertThat(JsonPath.<String>read(paid, "$.payments[0].paidByUserId")).isEqualTo(blair.id());
            // The payment is Blair's own shared transaction, visible to Alex.
            assertThat(householdDescriptions(alex)).containsExactly("Rent");
            call(get("/api/v1/transactions"), blair, null).andExpect(jsonPath("$.items[0].ownership").value("SHARED"));
        }

        @Test
        void privateBillsStayPrivate() throws Exception {
            household();
            call(post("/api/v1/bills"), alex, """
                    {"name":"Therapy","amount":"120.00","schedule":{"frequency":"MONTHLY","startDate":"%s"}}
                    """.formatted(today.plusDays(2))).andExpect(status().isCreated());
            call(get("/api/v1/bills?scope=HOUSEHOLD"), blair, null).andExpect(jsonPath("$.length()").value(0));
            call(get("/api/v1/bill-occurrences?scope=HOUSEHOLD&from=%s&to=%s".formatted(today, today.plusDays(10))),
                    blair, null).andExpect(jsonPath("$.length()").value(0));
            call(get("/api/v1/bill-occurrences?from=%s&to=%s".formatted(today, today.plusDays(10))), blair, null)
                    .andExpect(jsonPath("$.length()").value(0));
        }

        @Test
        void theResponsibleMemberCarriesTheBillInTheirAvailableToSpend() throws Exception {
            household();
            sharedBill(blair.id());
            call(get("/api/v1/dashboard"), blair, null).andExpect(jsonPath("$.upcomingBills[0].billName").value("Rent"));
            call(get("/api/v1/dashboard"), alex, null).andExpect(jsonPath("$.upcomingBills.length()").value(0))
                    .andExpect(jsonPath("$.availableToSpend.billsDue").value("0.00"));
            // Blair sees it among "my" due dates too.
            call(get("/api/v1/bill-occurrences?from=%s&to=%s".formatted(today, today.plusDays(10))), blair, null)
                    .andExpect(jsonPath("$[0].billName").value("Rent"));
        }

        @Test
        void responsibleMustBeAMember() throws Exception {
            household();
            call(post("/api/v1/bills"), alex, """
                    {"name":"Rent","amount":"1500.00","schedule":{"frequency":"MONTHLY","startDate":"%s"},
                     "ownership":"SHARED","responsibleUserId":"%s"}
                    """.formatted(today.plusDays(2), casey.id())).andExpect(status().isBadRequest());
        }
    }

    // ---- budgets, goals, contributions ----------------------------------------------------------

    @Nested
    class Plans {

        @Test
        void householdBudgetsCountOnlySharedSpending() throws Exception {
            household();
            transaction(alex, "Groceries", "60.00", "SHARED", GROCERIES);
            transaction(blair, "Groceries", "30.00", "SHARED", GROCERIES);
            transaction(blair, "Snacks", "500.00", "PRIVATE", GROCERIES);
            String budget = body(call(post("/api/v1/budgets"), alex,
                    "{\"scope\":\"HOUSEHOLD\",\"categoryId\":\"" + GROCERIES + "\",\"amount\":\"100.00\"}")
                    .andExpect(status().isCreated()));
            assertThat(JsonPath.<String>read(budget, "$.spent")).isEqualTo("90.00");
            assertThat(JsonPath.<String>read(budget, "$.state")).isEqualTo("NEARING");
            assertThat(JsonPath.<String>read(budget, "$.summary")).startsWith("You've used 90% of this budget.");

            // Blair can see and change it: household plans belong to the household.
            String id = JsonPath.read(budget, "$.id");
            call(put("/api/v1/budgets/" + id), blair, "{\"categoryId\":\"" + GROCERIES + "\",\"amount\":\"80.00\"}")
                    .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("OVER"))
                    .andExpect(jsonPath("$.summary").value("You're $10.00 over this budget this month."));
            call(put("/api/v1/budgets/" + id), casey, "{\"amount\":\"1.00\"}").andExpect(status().isNotFound());
        }

        @Test
        void personalBudgetsArePrivateAndUnique() throws Exception {
            household();
            transaction(blair, "Snacks", "25.00", "PRIVATE", GROCERIES);
            String id = JsonPath.read(body(call(post("/api/v1/budgets"), blair,
                    "{\"categoryId\":\"" + GROCERIES + "\",\"amount\":\"100.00\"}").andExpect(status().isCreated())), "$.id");
            call(post("/api/v1/budgets"), blair, "{\"categoryId\":\"" + GROCERIES + "\",\"amount\":\"50.00\"}")
                    .andExpect(status().isConflict());
            call(get("/api/v1/budgets"), blair, null).andExpect(jsonPath("$[0].spent").value("25.00"))
                    .andExpect(jsonPath("$[0].state").value("ON_TRACK"));
            call(get("/api/v1/budgets"), alex, null).andExpect(jsonPath("$.length()").value(0));
            call(delete("/api/v1/budgets/" + id), alex, null).andExpect(status().isNotFound());
        }

        @Test
        void householdBudgetsUseSharedCategories() throws Exception {
            household();
            String custom = JsonPath.read(body(call(post("/api/v1/categories"), alex,
                    "{\"name\":\"Hobbies\",\"kind\":\"EXPENSE\"}").andExpect(status().isCreated())), "$.id");
            call(post("/api/v1/budgets"), alex, "{\"scope\":\"HOUSEHOLD\",\"categoryId\":\"" + custom + "\",\"amount\":\"10.00\"}")
                    .andExpect(status().isBadRequest());
        }

        @Test
        void plannedSavingsReduceAvailableToSpend() throws Exception {
            call(post("/api/v1/accounts"), casey, "{\"name\":\"Chequing\",\"type\":\"CHEQUING\",\"currentBalance\":\"1000.00\"}")
                    .andExpect(status().isCreated());
            String goal = JsonPath.read(body(call(post("/api/v1/savings-goals"), casey,
                    "{\"name\":\"Trip\",\"targetAmount\":\"1200.00\",\"plannedMonthlyContribution\":\"200.00\"}")
                    .andExpect(status().isCreated())), "$.id");
            call(get("/api/v1/dashboard"), casey, null).andExpect(jsonPath("$.availableToSpend.plannedSavings").value("200.00"))
                    .andExpect(jsonPath("$.availableToSpend.amount").value("800.00"));

            call(post("/api/v1/savings-goals/" + goal + "/contributions"), casey, "{\"amount\":\"150.00\"}")
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.savedAmount").value("150.00"))
                    .andExpect(jsonPath("$.percentComplete").value(12));
            call(get("/api/v1/dashboard"), casey, null).andExpect(jsonPath("$.availableToSpend.plannedSavings").value("50.00"));

            call(post("/api/v1/savings-goals/" + goal + "/contributions"), casey, "{\"amount\":\"-200.00\"}")
                    .andExpect(status().isUnprocessableContent());
            call(post("/api/v1/savings-goals/" + goal + "/contributions"), alex, "{\"amount\":\"5.00\"}")
                    .andExpect(status().isNotFound());
        }

        @Test
        void householdGoalsTakeContributionsFromEveryMember() throws Exception {
            household();
            String goal = JsonPath.read(body(call(post("/api/v1/savings-goals"), alex,
                    "{\"scope\":\"HOUSEHOLD\",\"name\":\"Sofa\",\"targetAmount\":\"900.00\"}").andExpect(status().isCreated())), "$.id");
            call(post("/api/v1/savings-goals/" + goal + "/contributions"), alex, "{\"amount\":\"100.00\"}").andExpect(status().isCreated());
            String after = body(call(post("/api/v1/savings-goals/" + goal + "/contributions"), blair, "{\"amount\":\"50.00\"}")
                    .andExpect(status().isCreated()));
            assertThat(JsonPath.<String>read(after, "$.savedAmount")).isEqualTo("150.00");
            String id = JsonPath.<List<String>>read(after, "$.recentContributions[?(@.userName=='Alex')].id").getFirst();
            call(delete("/api/v1/savings-contributions/" + id), blair, null).andExpect(status().isForbidden());
            call(get("/api/v1/savings-goals"), casey, null).andExpect(jsonPath("$.length()").value(0));
        }

        @Test
        void contributionsSplitTheSharedBillsWithTheArithmeticShown() throws Exception {
            household();
            call(post("/api/v1/bills"), alex, """
                    {"name":"Rent","amount":"1000.01","schedule":{"frequency":"MONTHLY","startDate":"%s"},"ownership":"SHARED"}
                    """.formatted(today.plusDays(2))).andExpect(status().isCreated());

            String equal = body(call(post("/api/v1/household/contributions"), blair, "{\"method\":\"EQUAL\"}")
                    .andExpect(status().isOk()));
            assertThat(JsonPath.<String>read(equal, "$.total")).isEqualTo("1000.01");
            assertThat(JsonPath.<String>read(equal, "$.totalSource")).isEqualTo("Monthly cost of shared bills");
            assertThat(JsonPath.<List<String>>read(equal, "$.members[*].amount")).containsExactly("500.01", "500.00");

            call(post("/api/v1/household/contributions"), blair, "{\"method\":\"INCOME\"}")
                    .andExpect(status().isUnprocessableContent());
            for (Person p : List.of(alex, blair)) {
                call(post("/api/v1/income-sources"), p, """
                        {"name":"Job","type":"EMPLOYMENT","amount":"%s","ownership":"SHARED",
                         "schedule":{"frequency":"MONTHLY","startDate":"%s"}}
                        """.formatted(p == alex ? "3000.00" : "1000.00", today.plusDays(3))).andExpect(status().isCreated());
            }
            String income = body(call(post("/api/v1/household/contributions"), blair,
                    "{\"method\":\"INCOME\",\"total\":\"2000.00\"}").andExpect(status().isOk()));
            assertThat(JsonPath.<List<String>>read(income, "$.members[*].amount")).containsExactly("1500.00", "500.00");
            assertThat(JsonPath.<List<String>>read(income, "$.members[*].percent")).containsExactly("75%", "25%");
            assertThat(JsonPath.<List<String>>read(income, "$.steps")).anyMatch(s -> s.contains("$3,000.00 of $4,000.00"));

            call(post("/api/v1/household/contributions"), blair, """
                    {"method":"PERCENT","total":"100.00","shares":[{"userId":"%s","value":"60"},{"userId":"%s","value":"30"}]}
                    """.formatted(alex.id(), blair.id())).andExpect(status().isBadRequest());
            call(post("/api/v1/household/contributions"), blair, """
                    {"method":"PERCENT","total":"100.00","shares":[{"userId":"%s","value":"60"},{"userId":"%s","value":"40"}]}
                    """.formatted(alex.id(), casey.id())).andExpect(status().isBadRequest());
            call(post("/api/v1/household/contributions"), casey, "{\"method\":\"EQUAL\",\"total\":\"10.00\"}")
                    .andExpect(status().isUnprocessableContent());
        }

        @Test
        void summaryShowsOnlySharedActivity() throws Exception {
            household();
            transaction(alex, "Groceries", "60.00", "SHARED", GROCERIES);
            transaction(blair, "Groceries", "40.00", "SHARED", GROCERIES);
            transaction(blair, "Secret", "999.00", "PRIVATE", null);
            call(get("/api/v1/household/summary"), alex, null).andExpect(status().isOk())
                    .andExpect(jsonPath("$.sharedSpent").value("100.00"))
                    .andExpect(jsonPath("$.recentShared.length()").value(2))
                    .andExpect(jsonPath("$.members[?(@.displayName=='Blair')].sharedSpent").value(
                            org.hamcrest.Matchers.contains("40.00")));
            call(get("/api/v1/household/summary"), casey, null).andExpect(status().isUnprocessableContent());
        }
    }

    @Test
    void deletingAnAccountLeavesTheHouseholdFirst() throws Exception {
        household();
        transaction(blair, "Takeout", "40.00", "SHARED", DINING);
        call(delete("/api/v1/users/me"), blair, "{\"password\":\"" + PASSWORD + "\",\"confirmation\":\"DELETE\"}")
                .andExpect(status().is2xxSuccessful());
        call(get("/api/v1/household"), alex, null).andExpect(jsonPath("$.household.members.length()").value(1));
        assertThat(householdDescriptions(alex)).isEmpty();
    }
}
