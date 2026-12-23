package com.pocketwise.transaction.importing;

import com.pocketwise.transaction.entity.TransactionDirection;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** What a statement file parses into. Amounts are always positive; the direction says money in or out. */
public final class StatementModels {

    private StatementModels() {}

    public enum Format { CSV, OFX }

    /** How dates like 03/04/2026 are read. */
    public enum DateOrder { YMD, MDY, DMY }

    /**
     * Which CSV columns mean what (0-based). Either {@code amountColumn} (signed) or a debit/credit pair.
     * {@code negativeIsMoneyIn}: for files where spending is positive and payments in are negative.
     */
    public record CsvLayout(char delimiter, boolean hasHeader, List<String> columns, Integer dateColumn,
            List<Integer> descriptionColumns, Integer amountColumn, Integer debitColumn, Integer creditColumn,
            DateOrder dateOrder, boolean negativeIsMoneyIn) {}

    /** One transaction from the file, or the reason a line couldn't be read ({@code error} set, fields null). */
    public record ParsedRow(int line, LocalDate date, String description, BigDecimal amount,
            TransactionDirection direction, String fitId, String error) {

        static ParsedRow error(int line, String message) {
            return new ParsedRow(line, null, null, null, null, null, message);
        }

        public boolean ok() {
            return error == null;
        }
    }

    /** {@code layout} is null for OFX. {@code currency}: the file's stated currency (OFX only), if any. */
    public record ParsedStatement(Format format, CsvLayout layout, List<ParsedRow> rows, List<String> warnings,
            String currency, List<List<String>> sample) {}

    /** Thrown when the file can't be read as a statement at all. The message is shown to the user. */
    public static final class StatementFormatException extends RuntimeException {
        public StatementFormatException(String message) {
            super(message);
        }
    }
}
