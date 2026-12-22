package com.pocketiq.parser.web;

import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.RequestMethod;
import com.pocketiq.parser.BankStatementImportService;
import com.pocketiq.parser.config.ParserConfig;
import com.pocketiq.parser.model.CanadianBank;
import com.pocketiq.parser.persistence.SavedStatementSummary;
import com.pocketiq.parser.persistence.StatementHistoryItem;
import com.pocketiq.parser.persistence.entity.BankStatementTransactionEntity;
import com.pocketiq.parser.persistence.repository.BankStatementRepository;
import com.pocketiq.parser.persistence.repository.BankStatementTransactionRepository;
import java.util.List;
import com.pocketiq.parser.security.SensitiveDataSanitizer;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.security.Principal;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api/statements")
@CrossOrigin(
        origins = "http://localhost:4200",
        allowedHeaders = "*",
        methods = { RequestMethod.GET, RequestMethod.POST, RequestMethod.PATCH, RequestMethod.OPTIONS },
        allowCredentials = "true"
)
public class StatementUploadController {

    private final BankStatementImportService importService;
    private final ParserConfig config;
    private final SensitiveDataSanitizer sanitizer;
    private final BankStatementRepository statementRepository;
    private final BankStatementTransactionRepository transactionRepository;
    private final com.pocketiq.parser.persistence.rules.CategorizationRuleRepository ruleRepository;

    public StatementUploadController(
            BankStatementImportService importService,
            ParserConfig config,
            SensitiveDataSanitizer sanitizer,
            BankStatementRepository statementRepository,
            BankStatementTransactionRepository transactionRepository,
            com.pocketiq.parser.persistence.rules.CategorizationRuleRepository ruleRepository
    ) {
        this.importService = importService;
        this.config = config;
        this.sanitizer = sanitizer;
        this.statementRepository = statementRepository;
        this.transactionRepository = transactionRepository;
        this.ruleRepository = ruleRepository;
    }

    @GetMapping
    public ResponseEntity<?> getStatementHistory(Principal principal) {
        if (principal == null || principal.getName() == null || principal.getName().isBlank()) {
            return ResponseEntity.status(401).body(Map.of("message", "Authentication required."));
        }
        List<StatementHistoryItem> history = statementRepository
                .findByUserIdOrderByCreatedAtDesc(principal.getName())
                .stream()
                .map(statement -> {
                    List<BankStatementTransactionEntity> txs =
                            transactionRepository.findByStatementIdAndUserIdOrderByTxDateAsc(
                                    statement.getId(), principal.getName());
                    List<StatementHistoryItem.TransactionItem> items = txs.stream()
                            .map(tx -> new StatementHistoryItem.TransactionItem(
                                    tx.getId(), tx.getTxDate(), tx.getDescription(),
                                    tx.getWithdrawals(), tx.getDeposits(), tx.getBalance(),
                                    tx.getCategory(), tx.getCategorySource(), tx.isExcludedFromSpending()))
                            .toList();
                    return new StatementHistoryItem(
                            statement.getId(), statement.getBankCode(),
                            statement.getOpeningBalance(), statement.getTotalDeposits(),
                            statement.getTotalWithdrawals(), statement.getClosingBalance(),
                            statement.getParseStatus(), statement.getSkippedSteps(),
                            statement.getSkippedActivityRows(), statement.getCreatedAt(),
                            items.size(), items);
                })
                .toList();
        return ResponseEntity.ok(history);
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> uploadStatement(
            @RequestParam("bank") String bank,
            @RequestParam("file") MultipartFile file,
            Principal principal
    ) {
        if (principal == null || principal.getName() == null || principal.getName().isBlank()) {
            return ResponseEntity.status(401)
                    .body(Map.of("inserted", false, "message", "Authentication required."));
        }

        CanadianBank selectedBank = resolveBank(bank);
        if (selectedBank == null) {
            return ResponseEntity.badRequest()
                    .body(Map.of("inserted", false, "message", "Please select a supported Canadian bank."));
        }

        if (file == null || file.isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("inserted", false, "message", "Please attach a PDF bank statement."));
        }

        if (file.getSize() > config.getMaxFileSizeBytes()) {
            return ResponseEntity.status(413)
                    .body(Map.of("inserted", false, "message", "File exceeds the 10 MB limit."));
        }

        // Swap userId with your UserRepository/JWT ID claim if user_id differs from principal.getName()
        String authenticatedUser = principal.getName();
        byte[] pdfBytes = null;

        try {
            pdfBytes = file.getBytes();
            SavedStatementSummary summary = importService.importStatement(
                    pdfBytes,
                    selectedBank,
                    authenticatedUser,
                    authenticatedUser
            );

            if (summary.duplicate()) {
                return ResponseEntity.status(409).body(summary);
            }
            if (!summary.inserted()) {
                return ResponseEntity.status(422).body(summary);
            }
            return ResponseEntity.ok(summary);
        } catch (IOException ex) {
            return ResponseEntity.badRequest()
                    .body(Map.of("inserted", false, "message", "Unable to read the uploaded PDF file."));
        } finally {
            sanitizer.wipe(pdfBytes);
        }
    }

    public record CategoryUpdate(String category, boolean excludeFromSpending) {}

    @org.springframework.web.bind.annotation.PatchMapping("/transactions/{id}/category")
    public ResponseEntity<?> updateTransactionCategory(
            @org.springframework.web.bind.annotation.PathVariable Long id,
            @org.springframework.web.bind.annotation.RequestBody CategoryUpdate request,
            Principal principal
    ) {
        if (principal == null) return ResponseEntity.status(401).body(Map.of("message", "Authentication required."));
        BankStatementTransactionEntity tx = transactionRepository.findById(id).orElse(null);
        if (tx == null || !principal.getName().equals(tx.getUserId())) return ResponseEntity.notFound().build();
        List<String> allowed = List.of("RENT", "GROCERIES", "TRANSPORTATION", "PHONE", "UTILITIES", "INTERNET", "SUBSCRIPTIONS", "INSURANCE", "OTHER");
        if (request == null || request.category() == null || !allowed.contains(request.category().toUpperCase(Locale.ROOT)))
            return ResponseEntity.badRequest().body(Map.of("message", "Choose a supported category."));
        tx.setCategory(request.category().toUpperCase(Locale.ROOT));
        tx.setCategorySource("USER");
        tx.setExcludedFromSpending(request.excludeFromSpending());
        transactionRepository.save(tx);
        return ResponseEntity.ok(Map.of("saved", true, "category", tx.getCategory(), "excludedFromSpending", tx.isExcludedFromSpending()));
    }

    @org.springframework.web.bind.annotation.GetMapping("/analytics")
    public ResponseEntity<?> spendingAnalytics(Principal principal) {
        if (principal == null) return ResponseEntity.status(401).body(Map.of("message", "Authentication required."));
        List<BankStatementTransactionEntity> rows = transactionRepository.findByUserIdOrderByTxDateAsc(principal.getName());
        java.util.Map<String, java.math.BigDecimal> totals = new java.util.TreeMap<>();
        java.util.Map<String, Integer> counts = new java.util.TreeMap<>();
        for (BankStatementTransactionEntity tx : rows) {
            if (tx.getTxDate() == null || tx.getWithdrawals() == null || tx.getWithdrawals().signum() <= 0 || tx.isExcludedFromSpending()) continue;
            String description = tx.getDescription() == null ? "" : tx.getDescription().toLowerCase(Locale.ROOT);
            if (description.matches("^(opening|closing|available|beginning|ending) balance.*") || description.matches("^total (deposits|withdrawals|credits|debits).*")) continue;
            String category = tx.getCategory() == null ? autoCategory(description) : tx.getCategory();
            String month = tx.getTxDate().toString().substring(0, 7);
            String key = month + "|" + category;
            totals.merge(key, tx.getWithdrawals(), java.math.BigDecimal::add);
            counts.merge(key, 1, Integer::sum);
        }
        java.util.Map<String, java.util.Map<String, Object>> result = new java.util.LinkedHashMap<>();
        for (var entry : totals.entrySet()) {
            String[] parts = entry.getKey().split("\\|");
            var item = result.computeIfAbsent(parts[1], k -> new java.util.LinkedHashMap<>());
            item.put("category", parts[1]);
            @SuppressWarnings("unchecked") java.util.Map<String, java.math.BigDecimal> months = (java.util.Map<String, java.math.BigDecimal>) item.computeIfAbsent("monthlyTotals", k -> new java.util.TreeMap<String, java.math.BigDecimal>());
            months.put(parts[0], entry.getValue());
            item.put("transactionCount", ((Number)item.getOrDefault("transactionCount", 0)).intValue() + counts.get(entry.getKey()));
        }
        result.values().forEach(item -> {
            @SuppressWarnings("unchecked") java.util.Map<String, java.math.BigDecimal> months = (java.util.Map<String, java.math.BigDecimal>) item.get("monthlyTotals");
            java.math.BigDecimal sum = months.values().stream().reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
            item.put("observedMonthCount", months.size());
            item.put("averagePerObservedMonth", months.isEmpty() ? java.math.BigDecimal.ZERO : sum.divide(java.math.BigDecimal.valueOf(months.size()), 2, java.math.RoundingMode.HALF_UP));
        });
        return ResponseEntity.ok(Map.of("categories", result.values(), "coverageWarning", "Monthly averages use months containing imported transaction activity. Confirm statement coverage before treating a zero-activity month as a complete zero-spend month."));
    }

    private String autoCategory(String d) {
        if (d.matches(".*(rent|landlord|property management).*")) return "RENT";
        if (d.matches(".*(grocery|groceries|walmart|no frills|food basics|metro|loblaws|sobeys|multi-food|dollarama).*")) return "GROCERIES";
        if (d.matches(".*(uber|lyft|transit|bus|taxi|gas station|esso|shell).*")) return "TRANSPORTATION";
        if (d.matches(".*(phone|wireless|rogers|bell|telus|fido|freedom mobile).*")) return "PHONE";
        if (d.matches(".*(internet|hydro|utility).*")) return "UTILITIES";
        if (d.matches(".*(tuition|university|college).*")) return "EDUCATION";
        return "OTHER";
    }

    public record RuleRequest(String keyword, String category, boolean applyExisting) {}

    @org.springframework.web.bind.annotation.GetMapping("/rules")
    public ResponseEntity<?> getRules(Principal principal) {
        if (principal == null) return ResponseEntity.status(401).build();
        return ResponseEntity.ok(ruleRepository.findByUserIdOrderByCreatedAtDesc(principal.getName()));
    }

    @PostMapping("/rules")
    public ResponseEntity<?> createRule(@org.springframework.web.bind.annotation.RequestBody RuleRequest request, Principal principal) {
        if (principal == null) return ResponseEntity.status(401).build();
        if (request == null || request.keyword() == null || request.keyword().isBlank() || request.keyword().length() > 120 || request.category() == null)
            return ResponseEntity.badRequest().body(Map.of("message", "Enter a keyword and category."));
        String category = request.category().toUpperCase(Locale.ROOT);
        List<String> allowed = List.of("RENT", "GROCERIES", "TRANSPORTATION", "PHONE", "UTILITIES", "INTERNET", "SUBSCRIPTIONS", "INSURANCE", "OTHER");
        if (!allowed.contains(category)) return ResponseEntity.badRequest().body(Map.of("message", "Unsupported category."));
        var rule = new com.pocketiq.parser.persistence.rules.CategorizationRuleEntity();
        rule.setUserId(principal.getName()); rule.setKeyword(request.keyword().trim()); rule.setCategory(category); rule.setApplyExisting(request.applyExisting());
        ruleRepository.save(rule);
        if (request.applyExisting()) {
            String keyword = request.keyword().trim().toLowerCase(Locale.ROOT);
            List<BankStatementTransactionEntity> matching = transactionRepository
                    .findByUserIdOrderByTxDateAsc(principal.getName()).stream()
                    .filter(tx -> tx.getDescription() != null
                            && tx.getDescription().toLowerCase(Locale.ROOT).contains(keyword))
                    .toList();
            matching.forEach(tx -> { tx.setCategory(category); tx.setCategorySource("RULE"); });
            transactionRepository.saveAll(matching);
            transactionRepository.flush();
        }
        return ResponseEntity.ok(Map.of("saved", true, "ruleId", rule.getId(), "keyword", rule.getKeyword(), "category", rule.getCategory()));
    }

    private CanadianBank resolveBank(String rawBank) {
        if (rawBank == null || rawBank.isBlank()) {
            return null;
        }
        return switch (rawBank.trim().toUpperCase(Locale.CANADA)) {
            case "BMO", "BANK OF MONTREAL (BMO)" -> CanadianBank.BMO;
            case "CIBC" -> CanadianBank.CIBC;
            case "DESJARDINS" -> CanadianBank.DESJARDINS;
            case "EQ_BANK", "EQ BANK" -> CanadianBank.EQ_BANK;
            case "NATIONAL_BANK", "NATIONAL BANK OF CANADA" -> CanadianBank.NATIONAL_BANK;
            case "RBC", "RBC (ROYAL BANK OF CANADA)" -> CanadianBank.RBC;
            case "SCOTIABANK" -> CanadianBank.SCOTIABANK;
            case "SIMPLII", "SIMPLII FINANCIAL" -> CanadianBank.SIMPLII;
            case "TANGERINE" -> CanadianBank.TANGERINE;
            case "TD", "TD CANADA TRUST" -> CanadianBank.TD;
            default -> null;
        };
    }
}
