package com.pocketwise.transaction.importing;

import com.pocketwise.transaction.entity.TransactionDirection;
import com.pocketwise.transaction.importing.StatementModels.CsvLayout;
import com.pocketwise.transaction.importing.StatementModels.DateOrder;
import com.pocketwise.transaction.importing.StatementModels.Format;
import com.pocketwise.transaction.importing.StatementModels.ParsedRow;
import com.pocketwise.transaction.importing.StatementModels.ParsedStatement;
import com.pocketwise.transaction.importing.StatementModels.StatementFormatException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Reads the CSV statements Canadian banks export. Column meanings come from the header row when there is
 * one (RBC, BMO, Tangerine, most others) or from the values when there isn't (TD, CIBC, Scotiabank). The
 * detected layout is returned so the person can correct it; passing a layout back overrides detection.
 * Columns that aren't needed (account numbers, card numbers, running balances) are ignored and never kept.
 */
public final class CsvStatementParser {

    public static final int MAX_ROWS = 5000;
    private static final Pattern HEADER_WORDS = Pattern.compile(
            "date|description|amount|debit|credit|withdraw|deposit|payee|merchant|details|memo|transaction|balance|montant|retrait|dépôt|depot");

    private CsvStatementParser() {}

    public static ParsedStatement parse(String text, CsvLayout override) {
        String body = text.replace("\uFEFF", "");
        char delimiter = override != null ? override.delimiter() : detectDelimiter(body);
        List<List<String>> records = records(body, delimiter);
        records.removeIf(r -> r.stream().allMatch(String::isBlank));
        if (records.isEmpty()) {
            throw new StatementFormatException("This file is empty.");
        }
        if (records.size() > MAX_ROWS + 1) {
            throw new StatementFormatException("This file has more than " + MAX_ROWS
                    + " lines. Download a shorter date range from your bank and import it in parts.");
        }
        boolean decimalComma = delimiter == ';';
        CsvLayout layout = override != null ? withColumns(override, records) : detect(records, delimiter, decimalComma);
        if (layout.dateColumn() == null || layout.descriptionColumns().isEmpty()
                || (layout.amountColumn() == null && layout.debitColumn() == null && layout.creditColumn() == null)) {
            throw new StatementFormatException("We couldn't tell which columns hold the date, description and amount. "
                    + "Choose them below.");
        }

        List<String> warnings = new ArrayList<>();
        List<ParsedRow> rows = new ArrayList<>();
        int start = layout.hasHeader() ? 1 : 0;
        for (int i = start; i < records.size(); i++) {
            rows.add(row(records.get(i), i + 1, layout, decimalComma));
        }
        if (layout.dateOrder() != DateOrder.YMD && ambiguousDates(records.subList(start, records.size()), layout)) {
            warnings.add("Every date in this file could be read as month/day or day/month. We read them as "
                    + (layout.dateOrder() == DateOrder.MDY ? "month/day" : "day/month") + "; check a few below.");
        }
        List<List<String>> sample = records.subList(0, Math.min(records.size(), 6)).stream().map(List::copyOf).toList();
        return new ParsedStatement(Format.CSV, layout, rows, warnings, null, sample);
    }

    // ----------------------------------------------------------------------------------- detection

    static CsvLayout detect(List<List<String>> records, char delimiter, boolean decimalComma) {
        List<String> first = records.getFirst();
        boolean hasHeader = first.stream().noneMatch(StatementValues::looksLikeDate)
                && first.stream().anyMatch(c -> HEADER_WORDS.matcher(c.toLowerCase(Locale.ROOT)).find());
        List<List<String>> data = hasHeader ? records.subList(1, records.size()) : records;
        int width = records.stream().mapToInt(List::size).max().orElse(0);
        List<String> columns = new ArrayList<>();
        for (int c = 0; c < width; c++) {
            columns.add(hasHeader && c < first.size() && !first.get(c).isBlank() ? first.get(c).strip() : "Column " + (c + 1));
        }
        Integer date = null;
        Integer amount = null;
        Integer debit = null;
        Integer credit = null;
        List<Integer> description = new ArrayList<>();
        List<Integer> memo = new ArrayList<>();
        if (hasHeader) {
            for (int c = 0; c < first.size(); c++) {
                String h = first.get(c).toLowerCase(Locale.ROOT).strip();
                if (date == null && h.contains("date") && !h.contains("update")) {
                    date = c;
                } else if (h.matches(".*(debit|withdraw|money out|paid out|retrait).*")) {
                    debit = debit == null ? c : debit;
                } else if (h.matches(".*(credit|deposit|money in|paid in|dépôt|depot).*") && !h.contains("card")) {
                    credit = credit == null ? c : credit;
                } else if (h.matches(".*(amount|montant|cad\\$|^cad$).*") && !h.contains("usd")) {
                    amount = amount == null ? c : amount;
                } else if (h.matches(".*(description|payee|merchant|details|name|narrative|libellé|libelle).*")
                        && !h.contains("account") && !h.contains("type")) {
                    description.add(c);
                } else if (h.contains("memo")) {
                    memo.add(c);
                }
            }
            if (description.isEmpty()) {
                description.addAll(memo); // a memo is only the description when there's nothing better
            }
            if (amount == null && debit == null && credit == null) {
                // e.g. a header without an obvious amount column: fall back to looking at the values
                amount = signedAmountColumn(data, width, date, decimalComma);
            }
        } else {
            date = dateColumn(data, width);
            List<Integer> numeric = numericColumns(data, width, date, decimalComma);
            List<Integer> sparse = numeric.stream().filter(c -> fillRate(data, c) < 0.98).toList();
            if (sparse.size() >= 2) {
                debit = sparse.get(0); // TD / CIBC: date, description, debit, credit[, balance]
                credit = sparse.get(1);
            } else if (!numeric.isEmpty()) {
                amount = numeric.getFirst(); // Scotiabank: date, amount, ...
            }
        }
        if (description.isEmpty()) {
            Integer text = textColumn(data, width, date, amount, debit, credit);
            if (text != null) {
                description.add(text);
            }
        }
        DateOrder order = date == null ? DateOrder.MDY : dateOrder(data, date);
        return new CsvLayout(delimiter, hasHeader, columns, date, List.copyOf(description), amount, debit, credit, order,
                false);
    }

    private static CsvLayout withColumns(CsvLayout o, List<List<String>> records) {
        if (o.columns() != null && !o.columns().isEmpty()) {
            return o;
        }
        List<String> first = records.getFirst();
        List<String> columns = new ArrayList<>();
        int width = records.stream().mapToInt(List::size).max().orElse(0);
        for (int c = 0; c < width; c++) {
            columns.add(o.hasHeader() && c < first.size() && !first.get(c).isBlank() ? first.get(c).strip() : "Column " + (c + 1));
        }
        return new CsvLayout(o.delimiter(), o.hasHeader(), columns, o.dateColumn(), o.descriptionColumns(), o.amountColumn(),
                o.debitColumn(), o.creditColumn(), o.dateOrder(), o.negativeIsMoneyIn());
    }

    private static Integer dateColumn(List<List<String>> data, int width) {
        for (int c = 0; c < width; c++) {
            final int col = c;
            long dates = data.stream().filter(r -> col < r.size() && StatementValues.looksLikeDate(r.get(col))).count();
            if (dates >= Math.max(1, data.size() * 0.8)) {
                return c;
            }
        }
        return null;
    }

    private static List<Integer> numericColumns(List<List<String>> data, int width, Integer date, boolean decimalComma) {
        List<Integer> out = new ArrayList<>();
        for (int c = 0; c < width; c++) {
            if (date != null && c == date) {
                continue;
            }
            final int col = c;
            long filled = data.stream().filter(r -> col < r.size() && !r.get(col).isBlank()).count();
            long numbers = data.stream().filter(r -> col < r.size() && !r.get(col).isBlank()
                    && StatementValues.parseAmount(r.get(col), decimalComma) != null).count();
            if (filled > 0 && numbers == filled && !allIntegers(data, col)) {
                out.add(c);
            }
        }
        return out;
    }

    /** Cheque numbers and reference ids are whole numbers; money columns almost always have cents. */
    private static boolean allIntegers(List<List<String>> data, int col) {
        return data.stream().filter(r -> col < r.size() && !r.get(col).isBlank())
                .allMatch(r -> r.get(col).strip().matches("^-?\\d+$"));
    }

    private static Integer signedAmountColumn(List<List<String>> data, int width, Integer date, boolean decimalComma) {
        List<Integer> numeric = numericColumns(data, width, date, decimalComma);
        return numeric.isEmpty() ? null : numeric.getFirst();
    }

    private static double fillRate(List<List<String>> data, int col) {
        if (data.isEmpty()) {
            return 0;
        }
        return (double) data.stream().filter(r -> col < r.size() && !r.get(col).isBlank()).count() / data.size();
    }

    private static Integer textColumn(List<List<String>> data, int width, Integer... used) {
        Integer best = null;
        double bestScore = 0;
        outer:
        for (int c = 0; c < width; c++) {
            for (Integer u : used) {
                if (u != null && u == c) {
                    continue outer;
                }
            }
            final int col = c;
            double letters = data.stream().filter(r -> col < r.size())
                    .mapToLong(r -> r.get(col).chars().filter(Character::isLetter).count()).average().orElse(0);
            long distinct = data.stream().filter(r -> col < r.size()).map(r -> r.get(col).strip().toLowerCase(Locale.ROOT))
                    .distinct().count();
            double score = letters * Math.min(1.0, distinct / Math.max(1.0, data.size() * 0.3));
            if (score > bestScore) {
                bestScore = score;
                best = c;
            }
        }
        return best;
    }

    private static DateOrder dateOrder(List<List<String>> data, int col) {
        boolean firstOver12 = false;
        boolean secondOver12 = false;
        boolean yearFirst = false;
        for (List<String> r : data) {
            if (col >= r.size()) {
                continue;
            }
            int[] p = StatementValues.numericParts(r.get(col));
            if (p == null) {
                continue;
            }
            if (String.valueOf(p[0]).length() == 4) {
                yearFirst = true;
            } else {
                firstOver12 |= p[0] > 12;
                secondOver12 |= p[1] > 12;
            }
        }
        if (yearFirst) {
            return DateOrder.YMD;
        }
        return firstOver12 && !secondOver12 ? DateOrder.DMY : DateOrder.MDY;
    }

    private static boolean ambiguousDates(List<List<String>> data, CsvLayout layout) {
        boolean anyNumeric = false;
        for (List<String> r : data) {
            if (layout.dateColumn() >= r.size()) {
                continue;
            }
            int[] p = StatementValues.numericParts(r.get(layout.dateColumn()));
            if (p == null || String.valueOf(p[0]).length() == 4) {
                continue;
            }
            anyNumeric = true;
            if (p[0] > 12 || p[1] > 12) {
                return false;
            }
        }
        return anyNumeric;
    }

    // ----------------------------------------------------------------------------------- rows

    private static ParsedRow row(List<String> r, int line, CsvLayout l, boolean decimalComma) {
        LocalDate date = StatementValues.parseDate(cell(r, l.dateColumn()), l.dateOrder());
        if (date == null) {
            return ParsedRow.error(line, "No readable date");
        }
        StringBuilder desc = new StringBuilder();
        for (Integer c : l.descriptionColumns()) {
            String part = cell(r, c).strip();
            if (!part.isEmpty() && !desc.toString().toLowerCase(Locale.ROOT).contains(part.toLowerCase(Locale.ROOT))) {
                desc.append(desc.isEmpty() ? "" : " ").append(part);
            }
        }
        String description = desc.toString().replaceAll("\\s+", " ").strip();
        if (description.isEmpty()) {
            description = "Imported transaction";
        }
        if (description.length() > 200) {
            description = description.substring(0, 200);
        }

        BigDecimal signed;
        if (l.amountColumn() != null) {
            signed = StatementValues.parseAmount(cell(r, l.amountColumn()), decimalComma);
            if (signed == null) {
                return ParsedRow.error(line, "No readable amount");
            }
            if (l.negativeIsMoneyIn()) {
                signed = signed.negate();
            }
        } else {
            BigDecimal out = l.debitColumn() == null ? null : StatementValues.parseAmount(cell(r, l.debitColumn()), decimalComma);
            BigDecimal in = l.creditColumn() == null ? null : StatementValues.parseAmount(cell(r, l.creditColumn()), decimalComma);
            if (out == null && in == null) {
                return ParsedRow.error(line, "No readable amount");
            }
            signed = (in == null ? BigDecimal.ZERO : in.abs()).subtract(out == null ? BigDecimal.ZERO : out.abs());
        }
        if (signed.signum() == 0) {
            return ParsedRow.error(line, "The amount is zero");
        }
        TransactionDirection direction = signed.signum() < 0 ? TransactionDirection.DEBIT : TransactionDirection.CREDIT;
        return new ParsedRow(line, date, description, signed.abs(), direction, null, null);
    }

    private static String cell(List<String> r, Integer c) {
        return c == null || c < 0 || c >= r.size() ? "" : r.get(c);
    }

    // ----------------------------------------------------------------------------------- CSV syntax

    static char detectDelimiter(String text) {
        String firstLine = text.lines().filter(l -> !l.isBlank()).findFirst().orElse("");
        char best = ',';
        long bestCount = 0;
        for (char d : new char[] {',', ';', '\t', '|'}) {
            long n = firstLine.chars().filter(ch -> ch == d).count();
            if (n > bestCount) {
                best = d;
                bestCount = n;
            }
        }
        return best;
    }

    /** RFC 4180-style records: quoted fields may contain the delimiter, doubled quotes and line breaks. */
    static List<List<String>> records(String text, char delimiter) {
        List<List<String>> out = new ArrayList<>();
        List<String> current = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (quoted) {
                if (ch == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    field.append(ch);
                }
            } else if (ch == '"' && field.toString().isBlank()) {
                field.setLength(0);
                quoted = true;
            } else if (ch == delimiter) {
                current.add(field.toString().strip());
                field.setLength(0);
            } else if (ch == '\n' || ch == '\r') {
                if (ch == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                    i++;
                }
                current.add(field.toString().strip());
                field.setLength(0);
                out.add(current);
                current = new ArrayList<>();
            } else {
                field.append(ch);
            }
        }
        if (!field.isEmpty() || !current.isEmpty()) {
            current.add(field.toString().strip());
            out.add(current);
        }
        return out;
    }
}
