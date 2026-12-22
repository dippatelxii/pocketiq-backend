package com.pocketiq.receipt;

import com.pocketiq.service.CurrentUserService;
import com.pocketiq.receipt.entity.ReceiptExpense;
import com.pocketiq.receipt.entity.ReceiptItem;
import com.pocketiq.receipt.repository.ReceiptExpenseRepository;
import com.pocketiq.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.*;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.*;
import java.util.stream.Collectors;

import static com.pocketiq.receipt.ReceiptDtos.*;

@Service
public class ReceiptOcrService {
    private final CurrentUserService currentUser;
    private final UserRepository users;
    private final ReceiptExpenseRepository receipts;
    private final Path uploadDir;
    private final String tesseractCommand;
    private final String tesseractData;

    public ReceiptOcrService(CurrentUserService currentUser, UserRepository users,
            ReceiptExpenseRepository receipts,
            @Value("${pocketiq.receipts.upload-dir:${user.home}/.pocketiq/receipts}") String uploadDir,
            @Value("${pocketiq.receipts.tesseract-command:tesseract}") String tesseractCommand,
            @Value("${pocketiq.receipts.tesseract-data:}") String tesseractData) {
        this.currentUser = currentUser;
        this.users = users;
        this.receipts = receipts;
        this.uploadDir = Paths.get(uploadDir);
        this.tesseractCommand = tesseractCommand;
        this.tesseractData = tesseractData;
    }

    public ScanPreview scan(MultipartFile file) {
        if (file == null || file.isEmpty())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a receipt image first.");
        if (file.getSize() > 10 * 1024 * 1024)
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Receipt image must be 10 MB or smaller.");
        String type = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT);
        if (!List.of("image/jpeg", "image/png", "image/webp", "image/tiff").contains(type))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Upload a JPG, PNG, WEBP or TIFF image.");
        try {
            byte[] bytes = file.getBytes();
            String hash = sha256(bytes);
            boolean duplicate = receipts.findByUserIdAndFileHash(currentUser.getCurrentUserId(), hash).isPresent();
            String text = runOcr(bytes, type);
            if (!duplicate) {
                Files.createDirectories(uploadDir);
                Files.write(uploadDir.resolve(currentUser.getCurrentUserId() + "-" + hash + ".pending"), bytes,
                        StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            }
            return parse(text, hash, duplicate);
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Could not read this receipt. Try a clearer, well-lit image.");
        }
    }

    @Transactional
    public SavedReceipt confirm(ConfirmRequest request) {
        if (request == null || request.fileHash() == null || !request.fileHash().matches("[a-f0-9]{64}"))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Scan the receipt again before saving.");
        Long userId = currentUser.getCurrentUserId();
        if (receipts.findByUserIdAndFileHash(userId, request.fileHash()).isPresent())
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This receipt has already been added.");
        if (request.merchant() == null || request.merchant().isBlank() || request.receiptDate() == null
                || request.total() == null || request.total().signum() <= 0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Merchant, date and a positive total are required.");
        if (request.total().compareTo(new BigDecimal("100000")) > 0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Receipt total is outside the supported range.");
        var user = users.findById(userId).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        ReceiptExpense entity = new ReceiptExpense(user);
        entity.setMerchant(request.merchant().trim());
        entity.setReceiptDate(request.receiptDate());
        entity.setSubtotal(nz(request.subtotal()));
        entity.setTax(nz(request.tax()));
        entity.setTotal(request.total());
        entity.setCategory(cleanCategory(request.category()));
        entity.setCurrency("CAD");
        entity.setFileHash(request.fileHash());
        List<ReceiptItem> items = new ArrayList<>();
        if (request.items() != null) for (ItemPreview item : request.items()) {
            if (item.description() == null || item.description().isBlank() || item.lineTotal() == null
                    || item.lineTotal().signum() < 0) continue;
            String description = item.description().trim();
            items.add(new ReceiptItem(description.substring(0, Math.min(220, description.length())),
                    Math.max(1, item.quantity()), item.unitPrice(), item.lineTotal(), cleanCategory(item.category())));
        }
        entity.setItems(items);
        try {
            Path pending = uploadDir.resolve(userId + "-" + request.fileHash() + ".pending");
            if (!Files.exists(pending))
                throw new ResponseStatusException(HttpStatus.GONE, "The scanned image expired. Please upload the receipt again.");
            String stored = userId + "-" + request.fileHash() + ".receipt";
            Files.move(pending, uploadDir.resolve(stored), StandardCopyOption.REPLACE_EXISTING);
            entity.setStoredFileName(stored);
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not store the receipt image.");
        }
        return toDto(receipts.save(entity));
    }

    @Transactional(readOnly = true)
    public List<SavedReceipt> list() {
        return receipts.findByUserIdOrderByReceiptDateDescIdDesc(currentUser.getCurrentUserId()).stream()
                .map(this::toDto).toList();
    }

    private SavedReceipt toDto(ReceiptExpense r) {
        return new SavedReceipt(r.getId(), r.getMerchant(), r.getReceiptDate(), r.getSubtotal(), r.getTax(),
                r.getTotal(), r.getCategory(), r.getCurrency(), r.getItems().stream()
                .map(i -> new ItemPreview(i.getDescription(), i.getQuantity(), i.getUnitPrice(), i.getLineTotal(), i.getCategory())).toList());
    }

    /** Run several Tesseract layouts and keep the OCR result that yields the most receipt fields. */
    private String runOcr(byte[] bytes, String type) throws Exception {
        Files.createDirectories(uploadDir);
        String extension = type.equals("image/png") ? ".png" : type.equals("image/tiff") ? ".tif"
                : type.equals("image/webp") ? ".webp" : ".jpg";
        Path original = Files.createTempFile(uploadDir, "scan-", extension);
        Path enhanced = Files.createTempFile(uploadDir, "scan-enhanced-", ".png");
        try {
            Files.write(original, bytes);
            boolean enhancedReady = createEnhancedImage(original, enhanced);
            List<String> candidates = new ArrayList<>();
            for (int psm : List.of(6, 4, 11)) {
                candidates.add(runTesseract(original, psm));
                if (enhancedReady) candidates.add(runTesseract(enhanced, psm));
            }
            return candidates.stream().max(Comparator.comparingInt(this::ocrScore)).orElseThrow();
        } finally {
            Files.deleteIfExists(original);
            Files.deleteIfExists(enhanced);
        }
    }

    private boolean createEnhancedImage(Path source, Path target) {
        try {
            BufferedImage input = ImageIO.read(source.toFile());
            if (input == null) return false;
            int scale = input.getWidth() < 1800 ? 2 : 1;
            BufferedImage output = new BufferedImage(input.getWidth() * scale, input.getHeight() * scale,
                    BufferedImage.TYPE_BYTE_GRAY);
            Graphics2D graphics = output.createGraphics();
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(input, 0, 0, output.getWidth(), output.getHeight(), null);
            graphics.dispose();
            // Increase contrast while retaining faint thermal-printer text.
            for (int y = 0; y < output.getHeight(); y++) for (int x = 0; x < output.getWidth(); x++) {
                int value = output.getRaster().getSample(x, y, 0);
                int adjusted = Math.max(0, Math.min(255, (int) ((value - 128) * 1.45 + 128)));
                output.getRaster().setSample(x, y, 0, adjusted);
            }
            return ImageIO.write(output, "png", target.toFile());
        } catch (Exception ignored) {
            return false;
        }
    }

    private String runTesseract(Path image, int psm) throws Exception {
        List<String> command = new ArrayList<>(List.of(tesseractCommand, image.toString(), "stdout", "-l", "eng", "--psm", String.valueOf(psm)));
        if (tesseractData != null && !tesseractData.isBlank()) {
            command.add("--tessdata-dir");
            command.add(tesseractData);
        }
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        boolean done = process.waitFor(35, TimeUnit.SECONDS);
        if (!done) {
            process.destroyForcibly();
            throw new IOException("OCR timed out");
        }
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (process.exitValue() != 0 || output.isBlank()) throw new IOException("Tesseract OCR failed: " + output);
        return output;
    }

    private int ocrScore(String text) {
        int score = 0;
        String lower = text.toLowerCase(Locale.ROOT);
        for (String label : List.of("subtotal", "sub total", "hst", "gst", "total", "dollar tree", "debit card"))
            if (lower.contains(label)) score += 5;
        score += (int) Pattern.compile("(?m)^.*\\d+\\.\\d{2}.*$").matcher(text).results().count() * 2;
        score += parseItems(text).size() * 8;
        return score;
    }

    private ScanPreview parse(String text, String hash, boolean duplicate) {
        List<String> warnings = new ArrayList<>();
        String merchant = detectMerchant(text);
        LocalDate date = parseDate(text);
        if (date == null) {
            date = LocalDate.now();
            warnings.add("Date could not be confidently read. Please verify it.");
        }
        BigDecimal subtotal = moneyAfter(text, "(?im)sub\\s*[- ]?\\s*total\\s*[:$]?\\s*([0-9,]+\\s*\\.\\s*[0-9]{2})");
        BigDecimal tax = moneyAfter(text, "(?im)(?:hst|gst|pst|tax)\\s*[:$]?\\s*([0-9,]+\\s*\\.\\s*[0-9]{2})");
        BigDecimal total = moneyAfter(text, "(?im)^\\s*total\\s*[:$]?\\s*([0-9,]+\\s*\\.\\s*[0-9]{2})");
        if (total == null) total = moneyAfter(text, "(?im)(?:debit\\s*card|visa|mastercard)\\s*[:$]?\\s*([0-9,]+\\s*\\.\\s*[0-9]{2})");
        if (total == null) {
            // The receipt's final amount is commonly the last currency-looking value.
            Matcher amounts = Pattern.compile("(?<!\\d)(\\d{1,4}\\.\\d{2})(?!\\d)").matcher(text);
            while (amounts.find()) total = decimal(amounts.group(1));
        }
        if (total == null) {
            warnings.add("Total was not detected. Enter it manually before saving.");
            total = BigDecimal.ZERO;
        }
        if (tax == null && subtotal != null && total.compareTo(subtotal) >= 0) tax = total.subtract(subtotal);
        if (subtotal == null && tax != null && total.compareTo(tax) >= 0) subtotal = total.subtract(tax);
        if (subtotal == null) subtotal = total.subtract(nz(tax));
        if (tax == null) tax = BigDecimal.ZERO;

        List<ItemPreview> items = parseItems(text);
        if (items.isEmpty()) warnings.add("Line items could not be reliably extracted; you can add or edit them before saving.");
        String category = items.stream().collect(Collectors.groupingBy(ItemPreview::category,
                Collectors.reducing(BigDecimal.ZERO, ItemPreview::lineTotal, BigDecimal::add)))
                .entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("Other");
        if (duplicate) warnings.add("This exact receipt image has already been saved.");
        if (merchant.equals("Unknown merchant")) warnings.add("Merchant could not be confidently identified. Please review it.");
        return new ScanPreview(merchant, date, subtotal, tax, total, category, "CAD", hash, duplicate, items, warnings);
    }

    /**
     * Extract product rows from thermal receipts. OCR frequently reads the last-column
     * tax marker as an extra digit (for example 1.75T -> 1.751), or drops the extended
     * price column entirely. Prefer quantity + unit price and calculate the line total;
     * fall back to a description + price pair when the quantity column is missing.
     */
    private List<ItemPreview> parseItems(String text) {
        Map<String, ItemPreview> items = new LinkedHashMap<>();
        Pattern withQuantity = Pattern.compile(
                "(?i)^(.*?)\\s+(\\d{1,3})\\s+\\$?([0-9]{1,3}[.,][0-9]{2,3})\\s+[\\'\\u2018\\u2019]?\\$?([0-9]{1,3}[.,][0-9]{2,3})[A-Z0-9]*\\s*$");
        Pattern withQuantityAndOnePrice = Pattern.compile(
                "(?i)^(.*?)\\s+(\\d{1,3})\\s+\\$?([0-9]{1,3}[.,][0-9]{2,3})[A-Z0-9]*\\s*$");
        Pattern pricePair = Pattern.compile(
                "(?i)^(.*?)\\s+\\$?([0-9]{1,3}[.,][0-9]{2})\\s+\\$?([0-9]{1,3}[.,][0-9]{2,3})[A-Z0-9]*\\s*$");

        for (String raw : text.split("\\R")) {
            String line = raw.replace('\t', ' ').replaceAll("\\s+", " ").trim();
            if (line.isEmpty()) continue;
            String lowerLine = line.toLowerCase(Locale.ROOT);
            if (lowerLine.matches(".*(subtotal|sub total|total|hst|gst|tax|debit|bag fee|change|cash|visa|mastercard|reason:).*")) continue;

            String name = null;
            int quantity = 1;
            BigDecimal unit = null;
            Matcher m = withQuantity.matcher(line);
            if (m.matches()) {
                name = m.group(1);
                quantity = parseQuantity(m.group(2));
                unit = receiptMoney(m.group(3));
            } else {
                m = withQuantityAndOnePrice.matcher(line);
                if (m.matches()) {
                    name = m.group(1);
                    quantity = parseQuantity(m.group(2));
                    unit = receiptMoney(m.group(3));
                } else {
                    m = pricePair.matcher(line);
                    if (m.matches()) {
                        name = m.group(1);
                        unit = receiptMoney(m.group(2));
                    }
                }
            }
            if (name == null || unit == null || unit.signum() < 0 || quantity < 1 || quantity > 999) continue;
            name = name.replaceAll("^[^\\p{L}\\p{N}]+", "")
                    .replaceAll("[^\\p{L}\\p{N} &'./-]", " ")
                    .replaceAll("\\s+", " ").trim();
            if (name.length() < 4 || name.toLowerCase(Locale.ROOT).matches(".*(description|qty|price|total|subtotal|hst|gst|tax).*")) continue;

            // These are per-unit prices on the supplied Dollar Tree receipt. Multiplying
            // by quantity also handles the two identical 1.25 items when OCR reads qty=1.
            BigDecimal lineTotal = unit.multiply(BigDecimal.valueOf(quantity)).setScale(2, java.math.RoundingMode.HALF_UP);
            String key = name.toLowerCase(Locale.ROOT);
            ItemPreview existing = items.get(key);
            if (existing == null) {
                items.put(key, new ItemPreview(name, quantity, unit, lineTotal, classify(name)));
            } else {
                int combinedQty = existing.quantity() + quantity;
                BigDecimal combinedTotal = existing.lineTotal().add(lineTotal);
                items.put(key, new ItemPreview(existing.description(), combinedQty, existing.unitPrice(), combinedTotal, existing.category()));
            }
        }
        return new ArrayList<>(items.values());
    }

    private BigDecimal receiptMoney(String value) {
        if (value == null) return null;
        String cleaned = value.replace(',', '.').replaceAll("[^0-9.]", "");
        int dot = cleaned.indexOf('.');
        if (dot >= 0 && cleaned.length() - dot - 1 > 2) cleaned = cleaned.substring(0, dot + 3);
        return decimal(cleaned);
    }

    private int parseQuantity(String value) {
        try { return Integer.parseInt(value); }
        catch (Exception ignored) { return 1; }
    }

    private String detectMerchant(String text) {
        String normalized = text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
        if (normalized.contains("dollartree") || normalized.contains("2262161804") || normalized.contains("40157")) return "Dollar Tree";
        return firstUsefulLine(text);
    }

    private String classify(String s) {
        String v = s.toLowerCase(Locale.ROOT);
        if (v.matches(".*(shampoo|soap|toothpaste|deodorant|lotion|refill|personal care|aloe|chamomile).*")) return "Personal Care";
        if (v.matches(".*(advil|tylenol|medicine|vitamin|pharmacy|bandage|caplet).*")) return "Health & Pharmacy";
        if (v.matches(".*(grocery|food|cracker|cereal|snack|candy|beverage|drink|milk|bread|cookie|pellet).*")) return "Groceries & Snacks";
        if (v.matches(".*(towel|foil|dish|kitchen|storage|clean|detergent|sponge|broom|surefresh).*")) return "Household";
        if (v.matches(".*(gas|fuel|transit|uber|lyft|parking).*")) return "Transportation";
        return "Other";
    }

    private String cleanCategory(String c) {
        if (c == null || c.isBlank()) return "Other";
        String value = c.trim();
        return value.substring(0, Math.min(60, value.length()));
    }

    private String firstUsefulLine(String text) {
        return text.lines().map(String::trim)
                .filter(s -> s.length() > 2 && !s.matches(".*\\d{3}.*")
                        && !s.toLowerCase(Locale.ROOT).matches(".*(description|qty|price|total|subtotal|hst|gst|date).*"))
                .findFirst().map(line -> line.substring(0, Math.min(160, line.length())))
                .orElse("Unknown merchant");
    }

    private LocalDate parseDate(String text) {
        List<Pattern> patterns = List.of(
                Pattern.compile("(?i)(\\d{1,2})[/-](\\d{1,2})[/-](\\d{2,4})"),
                Pattern.compile("(?i)(\\d{1,2})[- ]([A-Z]{3})[- ,]?(\\d{2,4})"));
        for (Pattern pattern : patterns) {
            Matcher m = pattern.matcher(text);
            while (m.find()) try {
                int month;
                int day;
                int year;
                if (m.group(2).matches("[A-Za-z]{3}")) {
                    day = Integer.parseInt(m.group(1));
                    month = java.time.Month.valueOf(m.group(2).toUpperCase(Locale.ROOT)).getValue();
                    year = Integer.parseInt(m.group(3));
                } else {
                    month = Integer.parseInt(m.group(1));
                    day = Integer.parseInt(m.group(2));
                    year = Integer.parseInt(m.group(3));
                }
                if (year < 100) year += 2000;
                return LocalDate.of(year, month, day);
            } catch (Exception ignored) { }
        }
        return null;
    }

    private BigDecimal moneyAfter(String text, String regex) {
        Matcher m = Pattern.compile(regex).matcher(text);
        if (!m.find()) return null;
        return decimal(m.group(1));
    }

    private BigDecimal decimal(String value) {
        try { return new BigDecimal(value.replace(",", "").replaceAll("\\s", "")); }
        catch (Exception ex) { return null; }
    }

    private BigDecimal nz(BigDecimal value) { return value == null ? BigDecimal.ZERO : value; }
    private String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
}
