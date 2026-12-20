package com.pocketwise.calendar;

import com.pocketwise.bill.dto.BillOccurrenceResponse;
import com.pocketwise.bill.service.BillService;
import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.common.time.UserDates;
import com.pocketwise.dashboard.DashboardQueries;
import com.pocketwise.income.dto.IncomeOccurrenceResponse;
import com.pocketwise.income.service.IncomeService;
import com.pocketwise.security.CurrentUser;
import com.pocketwise.user.entity.User;
import com.pocketwise.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/calendar")
@Tag(name = "Calendar")
public class CalendarController {

    /** A month grid spans at most six weeks. */
    static final int MAX_DAYS = 62;

    private final UserService users;
    private final UserDates dates;
    private final BillService bills;
    private final IncomeService income;
    private final DashboardQueries queries;

    public CalendarController(UserService users, UserDates dates, BillService bills, IncomeService income,
            DashboardQueries queries) {
        this.users = users;
        this.dates = dates;
        this.bills = bills;
        this.income = income;
        this.queries = queries;
    }

    public record DayTotal(LocalDate date, String spent, String income) {}

    /** Daily totals are in {@code currency} (the user's default); bills and paydays carry their own currency. */
    public record CalendarResponse(LocalDate from, LocalDate to, LocalDate today, String currency,
            List<BillOccurrenceResponse> bills, List<IncomeOccurrenceResponse> income, List<DayTotal> days) {}

    @GetMapping
    @Transactional
    @Operation(summary = "Bills due, paydays and daily spending for a range of up to 62 days")
    public CalendarResponse range(@RequestParam LocalDate from, @RequestParam LocalDate to) {
        UserDates.requireRange(from, to, MAX_DAYS);
        UUID userId = CurrentUser.id();
        User user = users.requireActive(userId);
        LocalDate today = dates.today(user.getTimezone());
        bills.ensureOccurrences(userId, from, to);
        income.ensureOccurrences(userId, from, to);
        List<DayTotal> days = queries.dailyTotals(userId, user.getDefaultCurrency(), from, to).stream()
                .map(d -> new DayTotal(d.date(), MoneyMath.format(d.spent()), MoneyMath.format(d.income()))).toList();
        return new CalendarResponse(from, to, today, user.getDefaultCurrency(),
                bills.occurrencesGenerated(userId, from, to, today),
                income.occurrencesGenerated(userId, from, to, today), days);
    }
}
