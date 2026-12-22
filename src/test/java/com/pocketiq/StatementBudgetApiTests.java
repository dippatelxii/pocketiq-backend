package com.pocketiq;

import com.pocketiq.entity.User;
import com.pocketiq.enums.AuthProvider;
import com.pocketiq.parser.persistence.entity.BankStatementEntity;
import com.pocketiq.parser.persistence.entity.BankStatementTransactionEntity;
import com.pocketiq.parser.persistence.repository.BankStatementRepository;
import com.pocketiq.parser.persistence.repository.BankStatementTransactionRepository;
import com.pocketiq.repository.UserRepository;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Reads statements saved the way the upload saves them, through JWT login and PostgreSQL.
 * Every test is rolled back afterwards.
 */
@SpringBootTest(properties = "pocketiq.jwt.secret=statement-budget-tests-only-secret-0123456789")
@AutoConfigureMockMvc
@Transactional
class StatementBudgetApiTests {

    private static final String BILLS = "/api/statements/recurring-bills";
    private static final String SPENDING = "/api/statements/spending";
    private static final String PASSWORD = "correct-password";
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("America/Vancouver"));

    private static final String PROFILE = """
            {"institutionName": "Conestoga College", "province": "ONTARIO", "programName": "Software Engineering",
             "programStartDate": "2026-09-08", "expectedGraduationDate": "2028-04-28", "internationalStudent": true,
             "primaryFinancialGoal": "Save for tuition", "reviewFrequency": "MONTHLY"}""";
    private static final String RENT = """
            {"expenseName": "Rent", "category": "RENT", "amount": 900, "frequency": "MONTHLY",
             "nextDueDate": "%s", "expenseType": "FIXED"}""".formatted(TODAY.plusDays(5));

    @Autowired private MockMvc mockMvc;
    @Autowired private JsonMapper jsonMapper;
    @Autowired private EntityManager entityManager;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private BankStatementRepository statementRepository;
    @Autowired private BankStatementTransactionRepository transactionRepository;

    @Test
    void findsBillsAndSkipsTheOnesAlreadyEntered() throws Exception {
        String email = register();
        String token = login(email);
        saveStatements(email);
        send(token, PUT, "/api/onboarding/profile", PROFILE).andExpect(status().isOk());
        send(token, POST, "/api/onboarding/recurring-expenses", RENT).andExpect(status().isCreated());

        JsonNode result = read(send(token, GET, BILLS, null).andExpect(status().isOk()));

        JsonNode rent = result.get("bills").get(0);
        assertThat(rent.get("name").asString()).isEqualTo("John Smith");
        assertThat(rent.get("frequency").asString()).isEqualTo("MONTHLY");
        assertThat(rent.get("alreadyTrackedAs").asString()).isEqualTo("Rent");

        JsonNode netflix = result.get("bills").get(1);
        assertThat(netflix.get("name").asString()).isEqualTo("Netflix Com");
        assertThat(netflix.get("category").asString()).isEqualTo("SUBSCRIPTIONS");
        assertThat(netflix.get("confidence").asString()).isEqualTo("HIGH");
        assertThat(netflix.get("alreadyTrackedAs").isNull()).isTrue();

        assertThat(result.get("bills")).hasSize(2);
        assertMoney(result.get("untrackedMonthly"), "16.99");
        assertThat(result.get("transfersExcluded").asInt()).isEqualTo(2);
        assertThat(result.get("notes").get(0).asString())
                .isEqualTo("1 of these bills matches an expense you already entered, so it is not counted twice");
    }

    @Test
    void summarizesSpendingWithoutTransfersOrDuplicates() throws Exception {
        String email = register();
        String token = login(email);
        saveStatements(email);

        JsonNode summary = read(send(token, GET, SPENDING, null).andExpect(status().isOk()));

        assertThat(summary.get("transfersExcluded").asInt()).isEqualTo(2);
        assertThat(summary.get("duplicatesRemoved").asInt()).isEqualTo(1);
        // Rent by e-Transfer (3 x 900) is the largest, then Netflix (3 x 16.99)
        assertThat(summary.get("categories").get(0).get("category").asString()).isEqualTo("OTHER");
        assertMoney(summary.get("categories").get(0).get("totalSpent"), "2700.00");
        assertMoney(summary.get("categories").get(1).get("totalSpent"), "50.97");
        assertThat(summary.get("notes").get(0).asString()).startsWith("Based on ");
    }

    @Test
    void onlyReadsTheCurrentStudentsStatements() throws Exception {
        saveStatements(register());
        String other = login(register());

        JsonNode result = read(send(other, GET, BILLS, null).andExpect(status().isOk()));

        assertThat(result.get("bills")).isEmpty();
        assertThat(result.get("notes").get(0).asString()).isEqualTo("No bank statements are uploaded yet");
    }

    @Test
    void requiresLogin() throws Exception {
        mockMvc.perform(request(GET, BILLS)).andExpect(status().isUnauthorized());
        mockMvc.perform(request(GET, SPENDING)).andExpect(status().isUnauthorized());
    }

    // --- Helpers ---

    /**
     * A chequing and a savings statement for the last three months: rent by e-Transfer, Netflix, a
     * transfer to savings that arrives in the savings statement, and one Netflix row that also
     * appears in the savings statement because the two overlap.
     */
    private void saveStatements(String email) {
        BankStatementEntity chequing = statement(email);
        BankStatementEntity savings = statement(email);
        for (int monthsAgo = 3; monthsAgo >= 1; monthsAgo--) {
            LocalDate day = TODAY.minusMonths(monthsAgo);
            transaction(chequing, email, day, "E-TRANSFER SENT JOHN SMITH", "-900.00");
            transaction(chequing, email, day.plusDays(2), "NETFLIX.COM 866-579-7172", "-16.99");
        }
        transaction(savings, email, TODAY.minusMonths(1).plusDays(2), "NETFLIX.COM 866-579-7172", "-16.99");
        transaction(chequing, email, TODAY.minusMonths(2).plusDays(5), "ONLINE TRANSFER 0042", "-250.00");
        transaction(savings, email, TODAY.minusMonths(2).plusDays(6), "DEPOSIT", "250.00");
    }

    private BankStatementEntity statement(String email) {
        BankStatementEntity statement = new BankStatementEntity();
        statement.setUserId(email);
        statement.setUsername(email);
        statement.setBankCode("RBC");
        statement.setParseStatus("SUCCESS");
        return statementRepository.save(statement);
    }

    private void transaction(BankStatementEntity statement, String email, LocalDate date, String description, String amount) {
        BigDecimal value = new BigDecimal(amount);
        BankStatementTransactionEntity row = new BankStatementTransactionEntity();
        row.setStatement(statement);
        row.setUserId(email);
        row.setUsername(email);
        row.setTxDate(date);
        row.setDescription(description);
        if (value.signum() < 0) {
            row.setWithdrawals(value.negate());
        } else {
            row.setDeposits(value);
        }
        transactionRepository.save(row);
    }

    private String register() {
        User user = new User();
        user.setFirstName("Test");
        user.setLastName("Student");
        user.setEmail(UUID.randomUUID() + "@example.test");
        user.setProvider(AuthProvider.LOCAL);
        user.setPassword(passwordEncoder.encode(PASSWORD));
        return userRepository.save(user).getEmail();
    }

    /** Logs in the way the frontend does and returns the JWT access token. */
    private String login(String email) throws Exception {
        JsonNode response = read(send(null, POST, "/api/auth/login", """
                {"email": "%s", "password": "%s"}""".formatted(email, PASSWORD)).andExpect(status().isOk()));
        return response.get("accessToken").asString();
    }

    private ResultActions send(String token, HttpMethod method, String path, String body) throws Exception {
        // Write pending rows and start without cached entities, so the request really reads the database
        entityManager.flush();
        entityManager.clear();

        var builder = request(method, path);
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(builder);
    }

    private JsonNode read(ResultActions result) throws Exception {
        return jsonMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private static void assertMoney(JsonNode value, String expected) {
        assertThat(value.decimalValue()).isEqualByComparingTo(expected);
    }
}
