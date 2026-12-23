package com.pocketwise.moneytools;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pocketwise.transaction.entity.TransactionDirection;
import com.pocketwise.transaction.importing.CsvStatementParser;
import com.pocketwise.transaction.importing.OfxStatementParser;
import com.pocketwise.transaction.importing.StatementModels.CsvLayout;
import com.pocketwise.transaction.importing.StatementModels.DateOrder;
import com.pocketwise.transaction.importing.StatementModels.ParsedRow;
import com.pocketwise.transaction.importing.StatementModels.ParsedStatement;
import com.pocketwise.transaction.importing.StatementModels.StatementFormatException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The sample files below imitate each bank's export layout; every name, number and amount is made up. */
class StatementParserTest {

    static ParsedRow only(ParsedStatement s, int i) {
        return s.rows().get(i);
    }

    static void assertRow(ParsedRow r, String date, String description, String amount, TransactionDirection direction) {
        assertThat(r.error()).isNull();
        assertThat(r.date()).isEqualTo(LocalDate.parse(date));
        assertThat(r.description()).isEqualTo(description);
        assertThat(r.amount()).isEqualByComparingTo(new BigDecimal(amount));
        assertThat(r.direction()).isEqualTo(direction);
    }

    @Test
    void rbcStyleHeaderWithTwoDescriptionColumnsAndCadColumn() {
        String csv = """
                "Account Type","Account Number","Transaction Date","Cheque Number","Description 1","Description 2","CAD$","USD$"
                Chequing,00000-1234567,12/18/2026,,"SOBEYS #432","HALIFAX NS",-54.10,
                Chequing,00000-1234567,12/19/2026,,"PAYROLL DEPOSIT","ACME INC",2100.00,
                Chequing,00000-1234567,12/20/2026,101,"Cheque",,-1450.00,
                """;
        ParsedStatement s = CsvStatementParser.parse(csv, null);
        assertThat(s.layout().hasHeader()).isTrue();
        assertThat(s.layout().columns().get(s.layout().dateColumn())).isEqualTo("Transaction Date");
        assertThat(s.layout().amountColumn()).isEqualTo(6);
        assertRow(only(s, 0), "2026-12-18", "SOBEYS #432 HALIFAX NS", "54.10", TransactionDirection.DEBIT);
        assertRow(only(s, 1), "2026-12-19", "PAYROLL DEPOSIT ACME INC", "2100.00", TransactionDirection.CREDIT);
        assertRow(only(s, 2), "2026-12-20", "Cheque", "1450.00", TransactionDirection.DEBIT);
        // The account number column is never part of the description.
        assertThat(s.rows()).noneMatch(r -> r.description().contains("1234567"));
    }

    @Test
    void tdStyleHeaderlessDebitCreditAndBalance() {
        String csv = """
                12/01/2026,NETFLIX.COM,16.99,,1483.01
                12/02/2026,E-TRANSFER RECEIVED,,250.00,1733.01
                12/15/2026,"TIM HORTONS #1234, HALIFAX",3.45,,1729.56
                """;
        ParsedStatement s = CsvStatementParser.parse(csv, null);
        assertThat(s.layout().hasHeader()).isFalse();
        assertThat(s.layout().debitColumn()).isEqualTo(2);
        assertThat(s.layout().creditColumn()).isEqualTo(3);
        assertRow(only(s, 0), "2026-12-01", "NETFLIX.COM", "16.99", TransactionDirection.DEBIT);
        assertRow(only(s, 1), "2026-12-02", "E-TRANSFER RECEIVED", "250.00", TransactionDirection.CREDIT);
        assertRow(only(s, 2), "2026-12-15", "TIM HORTONS #1234, HALIFAX", "3.45", TransactionDirection.DEBIT);
    }

    @Test
    void scotiabankStyleHeaderlessSignedAmountFirst() {
        String csv = """
                12/3/2026,-42.17,-,,DEBIT CARD PURCHASE,NOVA SCOTIA POWER
                12/5/2026,1050.00,-,,DEPOSIT,PAYROLL ACME
                """;
        ParsedStatement s = CsvStatementParser.parse(csv, null);
        assertThat(s.layout().amountColumn()).isEqualTo(1);
        assertRow(only(s, 0), "2026-12-03", "NOVA SCOTIA POWER", "42.17", TransactionDirection.DEBIT);
        assertRow(only(s, 1), "2026-12-05", "PAYROLL ACME", "1050.00", TransactionDirection.CREDIT);
    }

    @Test
    void tangerineStyleUsesNameNotTheNoisyMemo() {
        String csv = """
                Date,Transaction,Name,Memo,Amount
                12/10/2026,DEBIT,FRESHCO #77,Rewards earned: 0.41 ~ Category: Groceries,-41.20
                12/11/2026,CREDIT,INTEREST PAID,,0.87
                """;
        ParsedStatement s = CsvStatementParser.parse(csv, null);
        assertRow(only(s, 0), "2026-12-10", "FRESHCO #77", "41.20", TransactionDirection.DEBIT);
        assertRow(only(s, 1), "2026-12-11", "INTEREST PAID", "0.87", TransactionDirection.CREDIT);
    }

    @Test
    void bmoStyleCompactDatesAndCardColumnIgnored() {
        String csv = """
                Following data is valid as of 20261221
                First Bank Card,Transaction Type,Date Posted, Transaction Amount,Description
                '5191**********12',DEBIT,20261214,-12.50,[DN]SHOPPERS DRUG MART
                '5191**********12',CREDIT,20261215,500.00,[CW]TRANSFER IN
                """;
        // BMO puts a note above the header; it shows up as an unreadable first row once the header is chosen.
        ParsedStatement s = CsvStatementParser.parse(csv.substring(csv.indexOf('\n') + 1), null);
        assertThat(s.layout().columns().get(s.layout().amountColumn())).isEqualTo("Transaction Amount");
        assertRow(only(s, 0), "2026-12-14", "[DN]SHOPPERS DRUG MART", "12.50", TransactionDirection.DEBIT);
        assertRow(only(s, 1), "2026-12-15", "[CW]TRANSFER IN", "500.00", TransactionDirection.CREDIT);
    }

    @Test
    void dayFirstDatesAreDetectedAndAmbiguousOnesAreFlagged() {
        String dayFirst = """
                Date,Description,Amount
                25/11/2026,Groceries,-10.00
                03/12/2026,Pharmacy,-5.00
                """;
        ParsedStatement s = CsvStatementParser.parse(dayFirst, null);
        assertThat(s.layout().dateOrder()).isEqualTo(DateOrder.DMY);
        assertThat(only(s, 1).date()).isEqualTo(LocalDate.of(2026, 12, 3));
        assertThat(s.warnings()).isEmpty();

        String ambiguous = """
                Date,Description,Amount
                03/04/2026,Groceries,-10.00
                """;
        ParsedStatement a = CsvStatementParser.parse(ambiguous, null);
        assertThat(a.layout().dateOrder()).isEqualTo(DateOrder.MDY);
        assertThat(a.warnings()).singleElement().asString().contains("month/day");
        CsvLayout l = a.layout();
        ParsedStatement flipped = CsvStatementParser.parse(ambiguous, new CsvLayout(l.delimiter(), l.hasHeader(), l.columns(),
                l.dateColumn(), l.descriptionColumns(), l.amountColumn(), null, null, DateOrder.DMY, false));
        assertThat(only(flipped, 0).date()).isEqualTo(LocalDate.of(2026, 4, 3));
    }

    @Test
    void frenchCanadianSemicolonDecimalCommaAndOtherAmountShapes() {
        String csv = """
                Date;Description;Montant
                2026-12-01;Épicerie IGA;-1 234,56
                2026-12-02;Remboursement;12,00
                """;
        ParsedStatement s = CsvStatementParser.parse(csv, null);
        assertRow(only(s, 0), "2026-12-01", "Épicerie IGA", "1234.56", TransactionDirection.DEBIT);
        assertRow(only(s, 1), "2026-12-02", "Remboursement", "12.00", TransactionDirection.CREDIT);

        String shapes = """
                Date,Description,Amount
                Dec 1, 2026,"Parens",($12.00)
                01-Dec-2026,Trailing minus,7.50-
                2026-12-01,Credit note,3.00 CR
                2026-12-01,Bad,abc
                2026-12-01,Zero,0.00
                """.replace("Dec 1, 2026", "\"Dec 1, 2026\"");
        ParsedStatement x = CsvStatementParser.parse(shapes, null);
        assertRow(only(x, 0), "2026-12-01", "Parens", "12.00", TransactionDirection.DEBIT);
        assertRow(only(x, 1), "2026-12-01", "Trailing minus", "7.50", TransactionDirection.DEBIT);
        assertRow(only(x, 2), "2026-12-01", "Credit note", "3.00", TransactionDirection.CREDIT);
        assertThat(only(x, 3).error()).isEqualTo("No readable amount");
        assertThat(only(x, 4).error()).isEqualTo("The amount is zero");
    }

    @Test
    void spendingPositiveFilesCanBeFlipped() {
        String csv = """
                Date,Description,Amount
                2026-12-01,Purchase,25.00
                2026-12-02,Payment - thank you,-300.00
                """;
        CsvLayout l = CsvStatementParser.parse(csv, null).layout();
        ParsedStatement s = CsvStatementParser.parse(csv, new CsvLayout(l.delimiter(), true, List.of(), 0, List.of(1), 2,
                null, null, DateOrder.YMD, true));
        assertThat(only(s, 0).direction()).isEqualTo(TransactionDirection.DEBIT);
        assertThat(only(s, 1).direction()).isEqualTo(TransactionDirection.CREDIT);
    }

    @Test
    void unreadableFilesExplainThemselves() {
        assertThatThrownBy(() -> CsvStatementParser.parse("\n\n", null)).isInstanceOf(StatementFormatException.class)
                .hasMessageContaining("empty");
        assertThatThrownBy(() -> CsvStatementParser.parse("hello,world\nfoo,bar\n", null))
                .isInstanceOf(StatementFormatException.class).hasMessageContaining("Choose them below");
    }

    @Test
    void ofxSgmlAndXml() {
        String sgml = """
                OFXHEADER:100
                DATA:OFXSGML
                <OFX><BANKMSGSRSV1><STMTTRNRS><STMTRS><CURDEF>CAD
                <BANKACCTFROM><BANKID>000<ACCTID>99999999<ACCTTYPE>CHECKING</BANKACCTFROM>
                <BANKTRANLIST><DTSTART>20261201
                <STMTTRN><TRNTYPE>DEBIT<DTPOSTED>20261203120000[-4:AST]<TRNAMT>-42.17<FITID>A1<NAME>NS POWER<MEMO>Bill
                <STMTTRN><TRNTYPE>CREDIT<DTPOSTED>20261205<TRNAMT>1050.00<FITID>A2<NAME>PAYROLL &amp; CO
                </BANKTRANLIST></STMTRS></STMTTRNRS></BANKMSGSRSV1></OFX>
                """;
        assertThat(OfxStatementParser.looksLikeOfx(sgml)).isTrue();
        ParsedStatement s = OfxStatementParser.parse(sgml);
        assertThat(s.currency()).isEqualTo("CAD");
        assertRow(only(s, 0), "2026-12-03", "NS POWER", "42.17", TransactionDirection.DEBIT);
        assertThat(only(s, 0).fitId()).isEqualTo("A1");
        assertRow(only(s, 1), "2026-12-05", "PAYROLL & CO", "1050.00", TransactionDirection.CREDIT);

        String xml = """
                <?xml version="1.0"?><?OFX OFXHEADER="200"?>
                <OFX><CREDITCARDMSGSRSV1><CCSTMTTRNRS><CCSTMTRS><CURDEF>CAD</CURDEF><BANKTRANLIST>
                <STMTTRN><TRNTYPE>DEBIT</TRNTYPE><DTPOSTED>20261210</DTPOSTED><TRNAMT>-9.99</TRNAMT><FITID>X9</FITID><NAME>SPOTIFY</NAME></STMTTRN>
                </BANKTRANLIST></CCSTMTRS></CCSTMTTRNRS></CREDITCARDMSGSRSV1></OFX>
                """;
        assertRow(only(OfxStatementParser.parse(xml), 0), "2026-12-10", "SPOTIFY", "9.99", TransactionDirection.DEBIT);
        assertThatThrownBy(() -> OfxStatementParser.parse("<OFX></OFX>")).hasMessageContaining("didn't find");
    }
}
