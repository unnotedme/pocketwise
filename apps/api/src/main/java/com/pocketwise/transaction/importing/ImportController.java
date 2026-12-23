package com.pocketwise.transaction.importing;

import com.pocketwise.common.error.ApiException;
import com.pocketwise.security.CurrentUser;
import com.pocketwise.transaction.importing.ImportDtos.CsvLayoutDto;
import com.pocketwise.transaction.importing.ImportDtos.ImportRequest;
import com.pocketwise.transaction.importing.ImportDtos.ImportResponse;
import com.pocketwise.transaction.importing.ImportDtos.PreviewResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.ObjectMapper;

@RestController
@RequestMapping("/api/v1/imports")
@Tag(name = "Statement import")
public class ImportController {

    private final ImportService service;
    private final ObjectMapper json;

    public ImportController(ImportService service, ObjectMapper json) {
        this.service = service;
        this.json = json;
    }

    @PostMapping(path = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Read a CSV/OFX/QFX statement and show what would be imported (nothing is saved)")
    public PreviewResponse preview(@RequestParam UUID accountId, @RequestPart("file") MultipartFile file,
            @RequestPart(name = "layout", required = false) String layout) {
        CsvLayoutDto override = null;
        if (layout != null && !layout.isBlank()) {
            try {
                override = json.readValue(layout, CsvLayoutDto.class);
            } catch (RuntimeException e) {
                throw ApiException.validation("The column choices couldn't be read");
            }
        }
        try {
            return service.preview(CurrentUser.id(), accountId, file.getOriginalFilename(), file.getBytes(), override);
        } catch (IOException e) {
            throw ApiException.validation("The file couldn't be read");
        }
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Import the chosen rows; lines already imported into this account are skipped")
    public ImportResponse importRows(@Valid @RequestBody ImportRequest body) {
        return service.importRows(CurrentUser.id(), body);
    }

    @GetMapping
    @Operation(summary = "Your 20 most recent imports")
    public List<ImportResponse> list() {
        return service.list(CurrentUser.id());
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Undo an import: removes the transactions it created")
    public ImportResponse undo(@PathVariable UUID id) {
        return service.undo(CurrentUser.id(), id);
    }
}
