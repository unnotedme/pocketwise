package com.pocketwise.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.pocketwise.notification.model.NotificationType;
import com.pocketwise.notification.service.DeliveryWorker;
import com.pocketwise.notification.service.NotificationService;
import com.pocketwise.notification.service.NotificationService.Draft;
import com.pocketwise.notification.service.ReminderGenerator;
import com.pocketwise.support.CapturingEmailSender;
import com.pocketwise.support.IntegrationTest;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Reminders end to end: generation, idempotency, preferences, quiet hours, email delivery, push registration. */
@IntegrationTest
class NotificationIntegrationTest {

    static final String PASSWORD = "correct-horse-battery";
    static final String GROCERIES = "00000000-0000-4000-8000-000000000103";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ReminderGenerator reminders;
    @Autowired DeliveryWorker worker;
    @Autowired NotificationService notifications;
    @Autowired CapturingEmailSender emails;

    record Person(String token, UUID id, String email) {}

    Person alex;
    LocalDate today;

    @BeforeEach
    void setUp() throws Exception {
        alex = register("Alex");
        today = LocalDate.now(ZoneId.of("America/Halifax"));
        noQuietHours(alex);
    }

    Person register(String name) throws Exception {
        String email = name.toLowerCase() + "-" + UUID.randomUUID() + "@example.com";
        String body = mvc.perform(post("/api/v1/auth/register").header("X-Client-Type", "mobile")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"email":"%s","password":"%s","displayName":"%s","acceptTerms":true,"timezone":"America/Halifax"}
                                """.formatted(email, PASSWORD, name)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(JsonPath.read(body, "$.user.id"));
        jdbc.update("UPDATE users SET email_verified_at = now(), onboarding_completed_at = now() WHERE id = ?", id);
        return new Person(JsonPath.read(body, "$.accessToken"), id, email);
    }

    void noQuietHours(Person p) {
        jdbc.update("""
                INSERT INTO notification_settings (user_id, bill_lead_days, quiet_start, quiet_end) VALUES (?, 3, NULL, NULL)
                ON CONFLICT (user_id) DO UPDATE SET quiet_start = NULL, quiet_end = NULL
                """, p.id());
    }

    ResultActions call(MockHttpServletRequestBuilder req, Person who, String json) throws Exception {
        if (who != null) req.header("Authorization", "Bearer " + who.token());
        if (json != null) req.contentType(MediaType.APPLICATION_JSON).content(json);
        return mvc.perform(req);
    }

    String body(ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString();
    }

    void bill(Person who, String name, LocalDate due, boolean autopay) throws Exception {
        call(post("/api/v1/bills"), who, """
                {"name":"%s","amount":"84.12","autopay":%s,"schedule":{"frequency":"MONTHLY","startDate":"%s"}}
                """.formatted(name, autopay, due)).andExpect(status().isCreated());
    }

    List<String> titles(Person who) throws Exception {
        return JsonPath.read(body(call(get("/api/v1/notifications"), who, null).andExpect(status().isOk())),
                "$.items[*].title");
    }

    // ---- generation -----------------------------------------------------------------------------

    @Test
    void billDueSoonCreatesOneReminderNoMatterHowOftenItRuns() throws Exception {
        bill(alex, "Hydro", today.plusDays(2), false);
        assertThat(reminders.checkUser(alex.id())).isEqualTo(1);
        assertThat(reminders.checkUser(alex.id())).isZero();
        assertThat(titles(alex)).containsExactly("Hydro is due in 2 days");
        call(get("/api/v1/notifications/unread-count"), alex, null).andExpect(jsonPath("$.unreadCount").value(1));
    }

    @Test
    void billsOutsideTheLeadTimeWaitAndAutopayIsWordedDifferently() throws Exception {
        bill(alex, "Insurance", today.plusDays(10), false);
        bill(alex, "Phone", today, true);
        reminders.checkUser(alex.id());
        assertThat(titles(alex)).containsExactly("Phone autopays today");
    }

    @Test
    void pastDueBillIsCalmAndActionable() throws Exception {
        bill(alex, "Water", today.minusDays(2), false);
        reminders.checkUser(alex.id());
        String list = body(call(get("/api/v1/notifications"), alex, null));
        assertThat(JsonPath.<String>read(list, "$.items[0].title")).isEqualTo("Water is still open");
        assertThat(JsonPath.<String>read(list, "$.items[0].type")).isEqualTo("BILL_PAST_DUE");
        String text = JsonPath.<String>read(list, "$.items[0].body").toLowerCase();
        assertThat(text).contains("$84.12").doesNotContain("overdue", "late", "failed", "!");
    }

    @Test
    void paydayAndBudgetRemindersAreGenerated() throws Exception {
        call(post("/api/v1/income-sources"), alex, """
                {"name":"Paycheque","type":"EMPLOYMENT","amount":"2100.00","schedule":{"frequency":"MONTHLY","startDate":"%s"}}
                """.formatted(today)).andExpect(status().isCreated());
        call(post("/api/v1/budgets"), alex, "{\"categoryId\":\"" + GROCERIES + "\",\"amount\":\"100.00\"}")
                .andExpect(status().isCreated());
        String account = JsonPath.read(body(call(post("/api/v1/accounts"), alex, """
                {"name":"Chequing","type":"CHEQUING","currentBalance":"500.00"}
                """).andExpect(status().isCreated())), "$.id");
        call(post("/api/v1/transactions"), alex, """
                {"accountId":"%s","amount":"120.00","transactionDate":"%s","categoryId":"%s","description":"Groceries"}
                """.formatted(account, today, GROCERIES)).andExpect(status().isCreated());

        reminders.checkUser(alex.id());
        assertThat(titles(alex)).contains("Payday expected today: Paycheque")
                .anyMatch(t -> t.startsWith("Groceries budget went over for "));
    }

    @Test
    void scheduledRunVisitsEachUserOncePerInterval() throws Exception {
        bill(alex, "Hydro", today.plusDays(1), false);
        reminders.runDue();
        assertThat(titles(alex)).containsExactly("Hydro is due tomorrow");
        Integer before = jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ?", Integer.class, alex.id());
        bill(alex, "Internet", today.plusDays(1), false);
        reminders.runDue(); // checked moments ago: skipped until the next interval
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ?", Integer.class, alex.id()))
                .isEqualTo(before);
    }

    // ---- reading ---------------------------------------------------------------------------------

    @Test
    void markReadIsOwnerOnly() throws Exception {
        bill(alex, "Hydro", today.plusDays(1), false);
        reminders.checkUser(alex.id());
        String id = JsonPath.read(body(call(get("/api/v1/notifications"), alex, null)), "$.items[0].id");
        Person blair = register("Blair");
        call(post("/api/v1/notifications/" + id + "/read"), blair, null).andExpect(status().isNotFound());
        call(post("/api/v1/notifications/" + id + "/read"), alex, null).andExpect(status().isNoContent());
        call(get("/api/v1/notifications?unreadOnly=true"), alex, null).andExpect(jsonPath("$.totalItems").value(0));
        call(get("/api/v1/notifications"), blair, null).andExpect(jsonPath("$.totalItems").value(0));
        call(get("/api/v1/notifications"), null, null).andExpect(status().isUnauthorized());
    }

    @Test
    void markAllRead() throws Exception {
        bill(alex, "Hydro", today.plusDays(1), false);
        bill(alex, "Water", today.plusDays(2), false);
        reminders.checkUser(alex.id());
        call(post("/api/v1/notifications/read-all"), alex, null).andExpect(status().isNoContent());
        call(get("/api/v1/notifications/unread-count"), alex, null).andExpect(jsonPath("$.unreadCount").value(0));
    }

    // ---- preferences ----------------------------------------------------------------------------

    @Test
    void preferencesDefaultsAndChanges() throws Exception {
        String prefs = body(call(get("/api/v1/notification-preferences"), alex, null).andExpect(status().isOk()));
        assertThat(JsonPath.<Integer>read(prefs, "$.billLeadDays")).isEqualTo(3);
        assertThat(JsonPath.<Boolean>read(prefs, "$.channels.email")).isTrue();
        assertThat(JsonPath.<Boolean>read(prefs, "$.channels.webPush")).isTrue();
        assertThat(JsonPath.<Boolean>read(prefs, "$.channels.push")).isFalse(); // no FCM credentials in tests
        List<Boolean> nearingEmail = JsonPath.read(prefs, "$.preferences[?(@.type=='BUDGET_NEARING')].email");
        assertThat(nearingEmail).containsExactly(false);

        call(put("/api/v1/notification-preferences"), alex, """
                {"billLeadDays":7,"quietStart":"21:00","quietEnd":"08:00",
                 "preferences":[{"type":"BILL_DUE","inApp":true,"email":false,"push":false,"webPush":false}]}
                """).andExpect(status().isOk())
                .andExpect(jsonPath("$.billLeadDays").value(7))
                .andExpect(jsonPath("$.quietStart").value("21:00:00"));
        assertThat(jdbc.queryForObject("""
                SELECT count(*) FROM notification_preferences WHERE user_id = ? AND type = 'BILL_DUE' AND NOT enabled
                """, Integer.class, alex.id())).isEqualTo(3);

        bill(alex, "Insurance", today.plusDays(6), false);
        noQuietHours(alex);
        reminders.checkUser(alex.id());
        assertThat(titles(alex)).containsExactly("Insurance is due in 6 days");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notification_deliveries WHERE user_id = ?", Integer.class,
                alex.id())).isZero(); // email turned off for bills
    }

    @Test
    void preferencesAreValidated() throws Exception {
        call(put("/api/v1/notification-preferences"), alex, """
                {"billLeadDays":30,"preferences":[]}""").andExpect(status().isBadRequest());
        call(put("/api/v1/notification-preferences"), alex, """
                {"billLeadDays":3,"quietStart":"22:00","preferences":[]}""").andExpect(status().isBadRequest());
        call(put("/api/v1/notification-preferences"), alex, """
                {"billLeadDays":3,"preferences":[{"type":"NOPE","inApp":true}]}""").andExpect(status().isBadRequest());
    }

    @Test
    void turningEverythingOffForATypeCreatesNothing() throws Exception {
        call(put("/api/v1/notification-preferences"), alex, """
                {"billLeadDays":3,"preferences":[{"type":"BILL_DUE","inApp":false,"email":false,"push":false,"webPush":false}]}
                """).andExpect(status().isOk());
        bill(alex, "Hydro", today.plusDays(1), false);
        assertThat(reminders.checkUser(alex.id())).isZero();
    }

    // ---- delivery ---------------------------------------------------------------------------------

    @Test
    void emailIsDeliveredOnceAndOnlyToConfirmedAddresses() throws Exception {
        emails.clear();
        bill(alex, "Hydro", today.plusDays(1), false);
        reminders.checkUser(alex.id());
        worker.runOnce();
        worker.runOnce();
        assertThat(emails.sentTo(alex.email())).hasSize(1);
        assertThat(emails.sentTo(alex.email()).get(0).subject()).isEqualTo("Hydro is due tomorrow");
        assertThat(emails.sentTo(alex.email()).get(0).textBody()).contains("/settings#notifications");
        assertThat(jdbc.queryForObject("SELECT status FROM notification_deliveries WHERE user_id = ? AND channel = 'EMAIL'",
                String.class, alex.id())).isEqualTo("SENT");

        Person casey = register("Casey");
        noQuietHours(casey);
        jdbc.update("UPDATE users SET email_verified_at = NULL WHERE id = ?", casey.id());
        bill(casey, "Hydro", today.plusDays(1), false);
        reminders.checkUser(casey.id());
        worker.runOnce();
        assertThat(emails.sentTo(casey.email())).noneMatch(m -> m.subject().contains("Hydro"));
        assertThat(titles(casey)).containsExactly("Hydro is due tomorrow"); // still in the app
    }

    @Test
    void quietHoursHoldExternalDeliveriesButNotTheInAppList() throws Exception {
        // Quiet all day except one minute that's already past: delivery waits until quiet hours end.
        java.time.LocalTime now = java.time.LocalTime.now(ZoneId.of("America/Halifax"));
        jdbc.update("UPDATE notification_settings SET quiet_start = ?, quiet_end = ? WHERE user_id = ?",
                java.sql.Time.valueOf(now.minusHours(1).withSecond(0).withNano(0)),
                java.sql.Time.valueOf(now.plusHours(1).withSecond(0).withNano(0)), alex.id());
        emails.clear();
        notifications.notify(alex.id(), new Draft(NotificationType.BILL_DUE, "manual:quiet", "Test", "Body", "/bills"));
        worker.runOnce();
        assertThat(emails.sentTo(alex.email())).isEmpty();
        assertThat(titles(alex)).containsExactly("Test");
        java.sql.Timestamp at = jdbc.queryForObject(
                "SELECT next_attempt_at FROM notification_deliveries WHERE user_id = ?", java.sql.Timestamp.class, alex.id());
        assertThat(at.toInstant()).isAfter(java.time.Instant.now().plusSeconds(30 * 60));
    }

    @Test
    void failedSendsBackOffThenGiveUp() throws Exception {
        notifications.notify(alex.id(), new Draft(NotificationType.BILL_DUE, "manual:retry", "Test", "Body", "/bills"));
        UUID delivery = jdbc.queryForObject("SELECT id FROM notification_deliveries WHERE user_id = ?", UUID.class, alex.id());
        emails.failNext(10);
        try {
            for (int i = 0; i < 5; i++) {
                jdbc.update("UPDATE notification_deliveries SET next_attempt_at = now() - interval '1 second' WHERE id = ?",
                        delivery);
                worker.runOnce();
            }
        } finally {
            emails.failNext(0);
        }
        assertThat(jdbc.queryForObject("SELECT status FROM notification_deliveries WHERE id = ?", String.class, delivery))
                .isEqualTo("FAILED");
        assertThat(jdbc.queryForObject("SELECT attempts FROM notification_deliveries WHERE id = ?", Integer.class, delivery))
                .isEqualTo(5);
    }

    // ---- push registration ------------------------------------------------------------------------

    @Test
    void webPushKeyAndSubscriptions() throws Exception {
        call(get("/api/v1/notifications/web-push-key"), alex, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.publicKey").value(org.hamcrest.Matchers.startsWith("B")));
        String sub = """
                {"kind":"WEB_PUSH","token":"https://fcm.googleapis.com/fcm/send/abc123","p256dh":"%s","auth":"c2VjcmV0c2VjcmV0MTIzNA","platform":"WEB"}
                """.formatted("BOZNyTgUMVNhMEjJgvUEHyNX2lbwvBY0rz7w4BWIRREjPI1pEIsahFsZfLtj2KcyxD_hDhjfbezYP4WnrhxyT0k");
        call(post("/api/v1/push-subscriptions"), alex, sub).andExpect(status().isNoContent());
        call(post("/api/v1/push-subscriptions"), alex, sub).andExpect(status().isNoContent()); // idempotent
        call(get("/api/v1/notification-preferences"), alex, null).andExpect(jsonPath("$.channels.webPushBrowsers").value(true));

        // A push endpoint must be a browser push service: never an arbitrary or internal host.
        call(post("/api/v1/push-subscriptions"), alex, sub.replace("https://fcm.googleapis.com", "https://169.254.169.254"))
                .andExpect(status().isBadRequest());
        call(post("/api/v1/push-subscriptions"), alex, sub.replace("https://", "http://")).andExpect(status().isBadRequest());

        // The same browser registered by someone else moves to them.
        Person blair = register("Blair");
        call(post("/api/v1/push-subscriptions"), blair, sub).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM push_subscriptions WHERE user_id = ?", Integer.class,
                alex.id())).isZero();

        call(delete("/api/v1/push-subscriptions"), blair, """
                {"kind":"WEB_PUSH","token":"https://fcm.googleapis.com/fcm/send/abc123"}""").andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM push_subscriptions", Integer.class)).isZero();
    }

    @Test
    void deviceTokensComeFromTheMobileApp() throws Exception {
        call(post("/api/v1/push-subscriptions"), alex, """
                {"kind":"FCM","token":"device-token-1","platform":"IOS"}""").andExpect(status().isNoContent());
        call(post("/api/v1/push-subscriptions"), alex, """
                {"kind":"FCM","token":"device-token-2","platform":"WEB"}""").andExpect(status().isBadRequest());
    }

    // ---- deletion ----------------------------------------------------------------------------------

    @Test
    void deletingTheAccountRemovesNotificationsAndDevices() throws Exception {
        bill(alex, "Hydro", today.plusDays(1), false);
        reminders.checkUser(alex.id());
        call(post("/api/v1/push-subscriptions"), alex, """
                {"kind":"FCM","token":"device-token-del","platform":"ANDROID"}""").andExpect(status().isNoContent());
        call(delete("/api/v1/users/me"), alex, "{\"password\":\"" + PASSWORD + "\"}")
                .andExpect(status().isNoContent());
        for (String table : List.of("notifications", "notification_settings", "push_subscriptions",
                "notification_deliveries")) {
            assertThat(jdbc.queryForObject("SELECT count(*) FROM " + table + " WHERE user_id = ?", Integer.class,
                    alex.id())).as(table).isZero();
        }
    }
}
