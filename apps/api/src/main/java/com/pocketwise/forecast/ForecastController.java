package com.pocketwise.forecast;

import com.pocketwise.forecast.ForecastDtos.AffordRequest;
import com.pocketwise.forecast.ForecastDtos.AffordResponse;
import com.pocketwise.forecast.ForecastDtos.ForecastResponse;
import com.pocketwise.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/forecast")
@Tag(name = "Forecast")
public class ForecastController {

    private final ForecastService service;

    public ForecastController(ForecastService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Projected balance day by day, with the lowest point and the events behind it")
    public ForecastResponse forecast(@RequestParam(defaultValue = "60") int days,
            @RequestParam(defaultValue = "true") boolean everyday) {
        return service.forecast(CurrentUser.id(), days, everyday);
    }

    @PostMapping("/afford")
    @Operation(summary = "Can I afford this? The forecast with and without a purchase on a date")
    public AffordResponse afford(@Valid @RequestBody AffordRequest body) {
        return service.afford(CurrentUser.id(), body);
    }
}
