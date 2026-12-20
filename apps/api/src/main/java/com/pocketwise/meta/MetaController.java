package com.pocketwise.meta;

import com.pocketwise.common.money.Currencies;
import com.pocketwise.common.time.TimeZones;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/meta")
@Tag(name = "Meta")
public class MetaController {

    public record CurrencyOption(String code, String name) {}

    @GetMapping("/currencies")
    @Operation(summary = "Currencies supported for preferences and records")
    public List<CurrencyOption> currencies() {
        return Currencies.SUPPORTED.stream().map(c -> new CurrencyOption(c, Currencies.displayName(c))).toList();
    }

    @GetMapping("/timezones")
    @Operation(summary = "IANA timezones, Canadian zones first")
    public List<String> timezones() {
        return TimeZones.all();
    }
}
