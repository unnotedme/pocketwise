package com.pocketwise.report;

import com.pocketwise.report.ReportDtos.ReportResponse;
import com.pocketwise.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.YearMonth;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/reports")
@Tag(name = "Reports")
public class ReportController {

    private final ReportService service;

    public ReportController(ReportService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Income vs expenses by month, spending by category, category trends and private vs shared")
    public ReportResponse report(@RequestParam(required = false) YearMonth month,
            @RequestParam(defaultValue = "6") int months) {
        return service.report(CurrentUser.id(), month, months);
    }
}
