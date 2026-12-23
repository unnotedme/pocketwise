package com.pocketwise.transaction.importing;

import com.pocketwise.transaction.entity.TransactionDirection;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads OFX and QFX statements (the "Quicken" / "Money" download most Canadian banks offer), both the
 * SGML 1.x form, where leaf tags have no closing tag, and the XML 2.x form. Only the transaction list is
 * read; account ids and balances in the file are ignored.
 */
public final class OfxStatementParser {

    private static final Pattern TRANSACTION = Pattern.compile("<STMTTRN>(.*?)(?:</STMTTRN>|(?=<STMTTRN>)|(?=</BANKTRANLIST>))",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern CURRENCY = Pattern.compile("<CURDEF>\\s*([A-Za-z]{3})", Pattern.CASE_INSENSITIVE);

    private OfxStatementParser() {}

    public static boolean looksLikeOfx(String text) {
        String head = text.substring(0, Math.min(text.length(), 2000)).toUpperCase(Locale.ROOT);
        return head.contains("OFXHEADER") || head.contains("<OFX>") || head.contains("<?OFX");
    }

    public static ParsedStatement parse(String text) {
        Matcher m = TRANSACTION.matcher(text);
        List<ParsedRow> rows = new ArrayList<>();
        int n = 0;
        while (m.find()) {
            n++;
            if (n > CsvStatementParser.MAX_ROWS) {
                throw new StatementFormatException("This file has more than " + CsvStatementParser.MAX_ROWS
                        + " transactions. Download a shorter date range from your bank and import it in parts.");
            }
            rows.add(row(m.group(1), n));
        }
        if (rows.isEmpty()) {
            throw new StatementFormatException("We didn't find any transactions in this file.");
        }
        Matcher c = CURRENCY.matcher(text);
        String currency = c.find() ? c.group(1).toUpperCase(Locale.ROOT) : null;
        return new ParsedStatement(Format.OFX, null, rows, List.of(), currency, List.of());
    }

    private static ParsedRow row(String block, int n) {
        LocalDate date = StatementValues.parseDate(tag(block, "DTPOSTED"), DateOrder.YMD);
        if (date == null) {
            date = StatementValues.parseDate(tag(block, "DTUSER"), DateOrder.YMD);
        }
        if (date == null) {
            return ParsedRow.error(n, "No readable date");
        }
        BigDecimal signed = StatementValues.parseAmount(tag(block, "TRNAMT"), tag(block, "TRNAMT").matches(".*\\d,\\d{2}$"));
        if (signed == null || signed.signum() == 0) {
            return ParsedRow.error(n, signed == null ? "No readable amount" : "The amount is zero");
        }
        String name = tag(block, "NAME");
        String memo = tag(block, "MEMO");
        String description = !name.isEmpty() ? name : !memo.isEmpty() ? memo : tag(block, "TRNTYPE");
        description = unescape(description).replaceAll("\\s+", " ").strip();
        if (description.isEmpty()) {
            description = "Imported transaction";
        }
        if (description.length() > 200) {
            description = description.substring(0, 200);
        }
        String fitId = tag(block, "FITID");
        TransactionDirection direction = signed.signum() < 0 ? TransactionDirection.DEBIT : TransactionDirection.CREDIT;
        return new ParsedRow(n, date, description, signed.abs(), direction, fitId.isEmpty() ? null : fitId, null);
    }

    /** The value of a leaf element: text up to the next tag or line break (SGML) or its closing tag (XML). */
    private static String tag(String block, String name) {
        Matcher m = Pattern.compile("<" + name + ">([^<\\r\\n]*)", Pattern.CASE_INSENSITIVE).matcher(block);
        return m.find() ? m.group(1).strip() : "";
    }

    private static String unescape(String s) {
        return s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&apos;", "'").replace("&quot;", "\"");
    }
}
