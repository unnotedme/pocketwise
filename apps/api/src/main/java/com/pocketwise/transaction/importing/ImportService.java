package com.pocketwise.transaction.importing;

import com.pocketwise.account.entity.FinancialAccount;
import com.pocketwise.account.repository.FinancialAccountRepository;
import com.pocketwise.account.service.AccountService;
import com.pocketwise.category.entity.Category;
import com.pocketwise.category.rule.CategoryRuleService;
import com.pocketwise.category.service.CategoryService;
import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.error.ErrorCode;
import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.common.time.UserDates;
import com.pocketwise.transaction.entity.Transaction;
import com.pocketwise.transaction.entity.TransactionDirection;
import com.pocketwise.transaction.entity.TransactionSource;
import com.pocketwise.transaction.entity.TransactionStatus;
import com.pocketwise.transaction.importing.ImportDtos.CsvLayoutDto;
import com.pocketwise.transaction.importing.ImportDtos.ImportRequest;
import com.pocketwise.transaction.importing.ImportDtos.ImportResponse;
import com.pocketwise.transaction.importing.ImportDtos.ImportRow;
import com.pocketwise.transaction.importing.ImportDtos.PreviewCounts;
import com.pocketwise.transaction.importing.ImportDtos.PreviewResponse;
import com.pocketwise.transaction.importing.ImportDtos.PreviewRow;
import com.pocketwise.transaction.importing.ImportDtos.RowStatus;
import com.pocketwise.transaction.importing.StatementModels.CsvLayout;
import com.pocketwise.transaction.importing.StatementModels.DateOrder;
import com.pocketwise.transaction.importing.StatementModels.Format;
import com.pocketwise.transaction.importing.StatementModels.ParsedRow;
import com.pocketwise.transaction.importing.StatementModels.ParsedStatement;
import com.pocketwise.transaction.importing.StatementModels.StatementFormatException;
import com.pocketwise.transaction.repository.TransactionRepository;
import com.pocketwise.transaction.service.TransactionDeletedEvent;
import com.pocketwise.transaction.service.TransactionService;
import com.pocketwise.user.entity.User;
import com.pocketwise.user.service.UserService;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Statement file import: preview (parse, spot duplicates, suggest categories) and then import the rows the
 * person chose. Nothing is saved by the preview, and the file is never stored.
 */
@Service
public class ImportService {

    public static final int MAX_BYTES = 2 * 1024 * 1024;
    static final int DUPLICATE_WINDOW_DAYS = 3;

    private final AccountService accounts;
    private final FinancialAccountRepository accountRepository;
    private final CategoryService categories;
    private final CategoryRuleService rules;
    private final TransactionRepository transactions;
    private final TransactionImportRepository imports;
    private final UserService users;
    private final UserDates dates;
    private final NamedParameterJdbcTemplate jdbc;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public ImportService(AccountService accounts, FinancialAccountRepository accountRepository, CategoryService categories,
            CategoryRuleService rules, TransactionRepository transactions, TransactionImportRepository imports,
            UserService users, UserDates dates, NamedParameterJdbcTemplate jdbc, ApplicationEventPublisher events,
            Clock clock) {
        this.accounts = accounts;
        this.accountRepository = accountRepository;
        this.categories = categories;
        this.rules = rules;
        this.transactions = transactions;
        this.imports = imports;
        this.users = users;
        this.dates = dates;
        this.jdbc = jdbc;
        this.events = events;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PreviewResponse preview(UUID userId, UUID accountId, String fileName, byte[] bytes, CsvLayoutDto layout) {
        User user = users.requireActive(userId);
        FinancialAccount account = importable(userId, accountId);
        if (bytes == null || bytes.length == 0) {
            throw ApiException.validation("Choose a statement file to import");
        }
        if (bytes.length > MAX_BYTES) {
            throw ApiException.validation("This file is larger than 2 MB. Download a shorter date range from your bank.");
        }
        String text = decode(bytes);
        String name = safeName(fileName);
        ParsedStatement parsed;
        try {
            boolean ofx = OfxStatementParser.looksLikeOfx(text) || name.toLowerCase(Locale.ROOT).matches(".*\\.(ofx|qfx)$");
            parsed = ofx ? OfxStatementParser.parse(text) : CsvStatementParser.parse(text, toLayout(layout, text));
        } catch (StatementFormatException e) {
            throw new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION, e.getMessage());
        }
        if (parsed.currency() != null && !parsed.currency().equals(account.getCurrency())) {
            throw new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION, "This file is in " + parsed.currency()
                    + " but " + account.getName() + " is in " + account.getCurrency() + ". Choose an account in "
                    + parsed.currency() + ".");
        }

        LocalDate today = dates.today(user.getTimezone());
        List<String> fingerprints = fingerprints(parsed);
        List<Existing> existing = existing(userId, account.getId(), parsed.rows());
        Set<String> importedBefore = new HashSet<>();
        existing.stream().filter(e -> e.fingerprint() != null).forEach(e -> importedBefore.add(e.fingerprint()));
        List<Existing> candidates = new ArrayList<>(existing.stream().filter(e -> e.fingerprint() == null).toList());
        CategoryRuleService.Matcher matcher = rules.matcher(userId);

        List<PreviewRow> rows = new ArrayList<>();
        int fresh = 0;
        int already = 0;
        int duplicates = 0;
        int errors = 0;
        for (int i = 0; i < parsed.rows().size(); i++) {
            ParsedRow r = parsed.rows().get(i);
            if (!r.ok()) {
                errors++;
                rows.add(new PreviewRow(r.line(), null, null, null, null, null, null, RowStatus.ERROR, r.error()));
                continue;
            }
            String fingerprint = fingerprints.get(i);
            String amount = MoneyMath.format(r.amount());
            UUID suggestion = matcher.categoryFor(r.description(), r.direction().name());
            if (r.date().isBefore(TransactionService.EARLIEST_DATE) || r.date().isAfter(today.plusYears(1))) {
                errors++;
                rows.add(new PreviewRow(r.line(), r.date(), r.description(), amount, r.direction(), null, null,
                        RowStatus.ERROR, "The date is outside the range Pocketwise accepts"));
            } else if (importedBefore.contains(fingerprint)) {
                already++;
                rows.add(new PreviewRow(r.line(), r.date(), r.description(), amount, r.direction(), fingerprint, suggestion,
                        RowStatus.ALREADY_IMPORTED, "Already imported"));
            } else if (takeMatch(candidates, r) instanceof Existing match) {
                duplicates++;
                rows.add(new PreviewRow(r.line(), r.date(), r.description(), amount, r.direction(), fingerprint, suggestion,
                        RowStatus.POSSIBLE_DUPLICATE, (match.withoutAccount()
                                ? "You already recorded a " + amount + " transaction with no account"
                                : "This account already has a " + amount + " transaction")
                                + " within " + DUPLICATE_WINDOW_DAYS + " days of this date"));
            } else {
                fresh++;
                rows.add(new PreviewRow(r.line(), r.date(), r.description(), amount, r.direction(), fingerprint, suggestion,
                        RowStatus.NEW, null));
            }
        }
        return new PreviewResponse(name, parsed.format(), toDto(parsed.layout()), parsed.sample(), rows,
                new PreviewCounts(rows.size(), fresh, already, duplicates, errors), parsed.warnings(), account.getCurrency());
    }

    @Transactional
    public ImportResponse importRows(UUID userId, ImportRequest request) {
        User user = users.requireActive(userId);
        FinancialAccount account = importable(userId, request.accountId());
        LocalDate today = dates.today(user.getTimezone());
        Set<String> seen = new HashSet<>(jdbc.queryForList("""
                SELECT import_fingerprint FROM transactions
                WHERE account_id = :accountId AND deleted_at IS NULL AND import_fingerprint IS NOT NULL
                """, Map.of("accountId", account.getId()), String.class));
        CategoryRuleService.Matcher matcher = rules.matcher(userId);
        Map<UUID, Category> categoryCache = new HashMap<>();

        TransactionImport imp = imports.save(new TransactionImport(userId, account.getId(), safeName(request.fileName()),
                request.format()));
        List<Transaction> created = new ArrayList<>();
        int skipped = 0;
        int line = 0;
        for (ImportRow r : request.rows()) {
            line++;
            if (r.direction() == TransactionDirection.TRANSFER) {
                throw ApiException.validation("Row " + line + ": imported transactions are money in or money out");
            }
            if (r.date().isBefore(TransactionService.EARLIEST_DATE) || r.date().isAfter(today.plusYears(1))) {
                throw ApiException.validation("Row " + line + ": the date is outside the range Pocketwise accepts");
            }
            if (!seen.add(r.fingerprint())) {
                skipped++; // imported before, or twice in this request
                continue;
            }
            UUID categoryId = r.categoryId();
            if (categoryId != null) {
                Category c = categoryCache.computeIfAbsent(categoryId, id -> categories.requireAssignable(userId, id));
                if (!CategoryService.allowedFor(c.getKind(), r.direction().name())) {
                    throw ApiException.validation("Row " + line + ": money out needs an expense category");
                }
            } else {
                categoryId = matcher.categoryFor(r.description(), r.direction().name());
            }
            BigDecimal amount = MoneyMath.parse(r.amount().strip());
            Transaction t = new Transaction(userId, TransactionSource.FILE_IMPORT);
            t.apply(account.getId(), null, categoryId, r.description().strip(), amount, account.getCurrency(), r.direction(),
                    r.date(), TransactionStatus.POSTED, null, null);
            t.importFromFile(imp.getId(), r.fingerprint());
            created.add(t);
        }
        transactions.saveAll(created);
        imp.counts(created.size(), skipped);
        return response(imp, account.getName());
    }

    @Transactional(readOnly = true)
    public List<ImportResponse> list(UUID userId) {
        List<TransactionImport> list = imports.findTop20ByOwnerUserIdOrderByCreatedAtDesc(userId);
        Map<UUID, String> names = new HashMap<>();
        accountRepository.findAllById(list.stream().map(TransactionImport::getAccountId).toList())
                .forEach(a -> names.put(a.getId(), a.getName()));
        return list.stream().map(i -> response(i, names.get(i.getAccountId()))).toList();
    }

    /** Removes every transaction this import created (edited ones included) and marks the import undone. */
    @Transactional
    public ImportResponse undo(UUID userId, UUID importId) {
        TransactionImport imp = imports.findByIdAndOwnerUserId(importId, userId).orElseThrow(ApiException::notFound);
        if (imp.getUndoneAt() != null) {
            throw new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION, "This import was already undone");
        }
        List<UUID> ids = jdbc.queryForList("""
                SELECT id FROM transactions WHERE import_id = :importId AND owner_user_id = :userId AND deleted_at IS NULL
                """, Map.of("importId", importId, "userId", userId), UUID.class);
        var now = clock.instant();
        for (Transaction t : transactions.findAllById(ids)) {
            t.softDelete(now);
            events.publishEvent(new TransactionDeletedEvent(userId, t.getId()));
        }
        imp.undo(now);
        String name = accountRepository.findById(imp.getAccountId()).map(FinancialAccount::getName).orElse(null);
        return response(imp, name);
    }

    // ----------------------------------------------------------------------------------- helpers

    private FinancialAccount importable(UUID userId, UUID accountId) {
        FinancialAccount account = accounts.requireAssignable(userId, accountId);
        if (account.isLinked()) {
            throw new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION, account.getName()
                    + " is connected to your bank, which already brings in its transactions. Import into a manual account instead.");
        }
        return account;
    }

    /** {@code withoutAccount}: a transaction the person recorded without choosing an account. */
    private record Existing(LocalDate date, BigDecimal amount, TransactionDirection direction, String fingerprint,
            boolean withoutAccount) {}

    /**
     * Transactions on this account (imported lines, and anything near the file's dates), plus the person's own
     * transactions near those dates that have no account: a hand-entered purchase may be the same one. Same-account
     * transactions come first so they're matched before account-less ones.
     */
    private List<Existing> existing(UUID userId, UUID accountId, List<ParsedRow> rows) {
        LocalDate min = rows.stream().filter(ParsedRow::ok).map(ParsedRow::date).min(LocalDate::compareTo).orElse(null);
        LocalDate max = rows.stream().filter(ParsedRow::ok).map(ParsedRow::date).max(LocalDate::compareTo).orElse(null);
        if (min == null) {
            return List.of();
        }
        return jdbc.query("""
                SELECT transaction_date, amount, direction, import_fingerprint, account_id IS NULL FROM transactions
                WHERE deleted_at IS NULL
                  AND ((account_id = :accountId
                        AND (import_fingerprint IS NOT NULL OR transaction_date BETWEEN :from AND :to))
                    OR (account_id IS NULL AND owner_user_id = :userId AND direction <> 'TRANSFER'
                        AND transaction_date BETWEEN :from AND :to))
                ORDER BY account_id IS NULL, transaction_date
                """, Map.of("accountId", accountId, "userId", userId, "from", min.minusDays(DUPLICATE_WINDOW_DAYS),
                        "to", max.plusDays(DUPLICATE_WINDOW_DAYS)),
                (rs, i) -> new Existing(rs.getObject(1, LocalDate.class), rs.getBigDecimal(2),
                        TransactionDirection.valueOf(rs.getString(3)), rs.getString(4), rs.getBoolean(5)));
    }

    /** Finds (and uses up) an existing transaction this row may duplicate, so two equal rows can't both match one. */
    private static Existing takeMatch(List<Existing> candidates, ParsedRow r) {
        Iterator<Existing> it = candidates.iterator();
        while (it.hasNext()) {
            Existing e = it.next();
            if (e.direction() == r.direction() && e.amount().compareTo(r.amount()) == 0
                    && Math.abs(e.date().toEpochDay() - r.date().toEpochDay()) <= DUPLICATE_WINDOW_DAYS) {
                it.remove();
                return e;
            }
        }
        return null;
    }

    /**
     * A stable id per line, so importing an overlapping statement later skips lines already imported. OFX uses the
     * bank's transaction id; CSV uses date, amount, direction and description, numbered so that two identical
     * purchases on the same day in one file stay two transactions.
     */
    static List<String> fingerprints(ParsedStatement parsed) {
        Map<String, Integer> counts = new HashMap<>();
        List<String> out = new ArrayList<>();
        for (ParsedRow r : parsed.rows()) {
            if (!r.ok()) {
                out.add(null);
                continue;
            }
            if (parsed.format() == Format.OFX && r.fitId() != null) {
                out.add(r.fitId().matches("^[A-Za-z0-9._:/+=-]{1,70}$") ? "ofx:" + r.fitId() : "ofx:" + sha(r.fitId()));
                continue;
            }
            String key = r.date() + "|" + MoneyMath.format(r.amount()) + "|" + r.direction() + "|"
                    + r.description().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
            int n = counts.merge(key, 1, Integer::sum);
            out.add((parsed.format() == Format.OFX ? "ofx:" : "csv:") + sha(key + "|" + n));
        }
        return out;
    }

    private static String sha(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d).substring(0, 40);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** UTF-8 if the bytes are valid UTF-8, otherwise Windows-1252 (what many bank exports use for accents). */
    static String decode(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            return new String(bytes, Charset.forName("windows-1252"));
        }
    }

    private static String safeName(String fileName) {
        String n = fileName == null ? "" : fileName.replaceAll("[\\\\/]", "_").replaceAll("\\p{Cntrl}", "").strip();
        if (n.isEmpty()) {
            n = "statement";
        }
        return n.length() > 200 ? n.substring(n.length() - 200) : n;
    }

    private static CsvLayout toLayout(CsvLayoutDto d, String text) {
        if (d == null || d.dateColumn() == null) {
            return null; // detect
        }
        char delimiter = d.delimiter() == null || d.delimiter().isEmpty()
                ? CsvStatementParser.detectDelimiter(text) : "\\t".equals(d.delimiter()) ? '\t' : d.delimiter().charAt(0);
        return new CsvLayout(delimiter, Boolean.TRUE.equals(d.hasHeader()), d.columns() == null ? List.of() : d.columns(),
                d.dateColumn(), d.descriptionColumns() == null ? List.of() : d.descriptionColumns(), d.amountColumn(),
                d.debitColumn(), d.creditColumn(), d.dateOrder() == null ? DateOrder.MDY : d.dateOrder(),
                Boolean.TRUE.equals(d.negativeIsMoneyIn()));
    }

    private static CsvLayoutDto toDto(CsvLayout l) {
        if (l == null) {
            return null;
        }
        return new CsvLayoutDto(l.delimiter() == '\t' ? "\\t" : String.valueOf(l.delimiter()), l.hasHeader(), l.columns(),
                l.dateColumn(), l.descriptionColumns(), l.amountColumn(), l.debitColumn(), l.creditColumn(), l.dateOrder(),
                l.negativeIsMoneyIn());
    }

    private static ImportResponse response(TransactionImport i, String accountName) {
        return new ImportResponse(i.getId(), i.getAccountId(), accountName, i.getFileName(), i.getFormat(),
                i.getImportedCount(), i.getSkippedCount(), i.getCreatedAt(), i.getUndoneAt());
    }
}
