package com.pocketwise.transaction.importing;

import com.pocketwise.common.money.MoneyAmount;
import com.pocketwise.transaction.entity.TransactionDirection;
import com.pocketwise.transaction.importing.StatementModels.DateOrder;
import com.pocketwise.transaction.importing.StatementModels.Format;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class ImportDtos {

    private ImportDtos() {}

    /**
     * NEW: will be imported. ALREADY_IMPORTED: this line came in with an earlier import of this account.
     * POSSIBLE_DUPLICATE: the account already has a transaction with this amount within a few days (entered by
     * hand, from the bank, or from another file); not selected by default. ERROR: the line couldn't be read.
     */
    public enum RowStatus { NEW, ALREADY_IMPORTED, POSSIBLE_DUPLICATE, ERROR }

    /** Column choices for a CSV file; null fields are detected. Columns are 0-based. */
    public record CsvLayoutDto(String delimiter, Boolean hasHeader, List<String> columns, Integer dateColumn,
            List<Integer> descriptionColumns, Integer amountColumn, Integer debitColumn, Integer creditColumn,
            DateOrder dateOrder, Boolean negativeIsMoneyIn) {}

    public record PreviewRow(int line, LocalDate date, String description, String amount, TransactionDirection direction,
            String fingerprint, UUID suggestedCategoryId, RowStatus status, String message) {}

    public record PreviewCounts(int total, int newRows, int alreadyImported, int possibleDuplicates, int errors) {}

    public record PreviewResponse(String fileName, Format format, CsvLayoutDto layout, List<List<String>> sample,
            List<PreviewRow> rows, PreviewCounts counts, List<String> warnings, String accountCurrency) {}

    public record ImportRow(
            @NotNull LocalDate date,
            @NotBlank @Size(max = 200) String description,
            @NotNull @MoneyAmount String amount,
            @NotNull TransactionDirection direction,
            UUID categoryId,
            @NotBlank @Pattern(regexp = "^(csv|ofx):[A-Za-z0-9._:/+=-]{1,76}$") String fingerprint) {}

    public record ImportRequest(
            @NotNull UUID accountId,
            @NotBlank @Size(max = 200) String fileName,
            @NotNull Format format,
            @NotEmpty @Size(max = CsvStatementParser.MAX_ROWS) List<@Valid ImportRow> rows) {}

    public record ImportResponse(UUID id, UUID accountId, String accountName, String fileName, Format format,
            int importedCount, int skippedCount, Instant createdAt, Instant undoneAt) {}
}
