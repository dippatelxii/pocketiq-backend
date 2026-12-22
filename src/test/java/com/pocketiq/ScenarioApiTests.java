package com.pocketiq;

import com.pocketiq.entity.User;
import com.pocketiq.enums.AuthProvider;
import com.pocketiq.repository.UserRepository;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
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
 * Runs what-if scenarios through security and PostgreSQL against data saved by onboarding.
 * Every test is rolled back afterwards.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ScenarioApiTests {

    private static final String RUN = "/api/what-if/run";
    private static final String COMPARE = "/api/what-if/compare";
    private static final String SPENDING = "/api/spending/summary";
    private static final String PASSWORD = "correct-password";
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("America/Vancouver"));
    private static final LocalDate NEXT_MONTH = TODAY.plusMonths(1);
    private static final LocalDate UNTIL = TODAY.plusMonths(3);

    private static final String PROFILE = """
            {"institutionName": "Conestoga College", "province": "ONTARIO", "programName": "Software Engineering",
             "programStartDate": "2026-09-08", "expectedGraduationDate": "2028-04-28", "internationalStudent": true,
             "primaryFinancialGoal": "Save for tuition", "reviewFrequency": "MONTHLY"}""";
    private static final String CHEQUING = """
            {"accountName": "Main Chequing Account", "institutionName": "RBC", "accountType": "CHEQUING",
             "currentBalance": 1500.50}""";
    private static final String RENT = """
            {"expenseName": "Rent", "category": "RENT", "amount": 850, "frequency": "MONTHLY",
             "nextDueDate": "%s", "expenseType": "FIXED"}""".formatted(NEXT_MONTH);
    private static final String GROCERIES = """
            {"expenseName": "Groceries", "category": "GROCERIES", "amount": 400, "frequency": "MONTHLY",
             "nextDueDate": "%s", "expenseType": "VARIABLE"}""".formatted(NEXT_MONTH);
    private static final String FEE_INCREASE = """
            {"changes": [{"type": "ONE_OFF_COST", "description": "Fee increase", "amount": 1200,
                          "startDate": "%s"}],
             "projectUntil": "%s"}""".formatted(NEXT_MONTH, UNTIL);

    @Autowired private MockMvc mockMvc;
    @Autowired private JsonMapper jsonMapper;
    @Autowired private EntityManager entityManager;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private String student;

    @BeforeEach
    void registerStudent() {
        student = register();
    }

    @Test
    void comparesTheBaselineWithTheScenario() throws Exception {
        saveOnboarding();

        JsonNode result = read(send(student, POST, RUN, FEE_INCREASE).andExpect(status().isOk()));

        // 1500.50 minus three monthly rents of 850, with and without the 1200 fee
        assertMoney(result.get("baseline").get("startingBalance"), "1500.50");
        assertMoney(result.get("baseline").get("endingBalance"), "-1049.50");
        assertMoney(result.get("withChanges").get("endingBalance"), "-2249.50");
        assertMoney(result.get("endingBalanceChange"), "-1200.00");
        assertMoney(result.get("shortfall"), "2249.50");

        assertThat(result.get("baseline").get("runsOutOn").asString()).isEqualTo(NEXT_MONTH.plusMonths(1).toString());
        assertThat(result.get("withChanges").get("runsOutOn").asString()).isEqualTo(NEXT_MONTH.toString());
        assertThat(result.get("baseline").get("items")).hasSize(3);
        assertThat(result.get("withChanges").get("items")).hasSize(4);
        assertThat(result.get("notes")).isEmpty();

        // Rent is a fixed cost, so there is nothing to cut and the whole shortfall remains
        assertThat(result.get("rebudget").get("cuts")).isEmpty();
        assertMoney(result.get("rebudget").get("remainingShortfall"), "2249.50");
    }

    @Test
    void suggestsCuttingVariableSpendingAndChecksTheCuts() throws Exception {
        saveOnboarding();
        send(student, POST, "/api/onboarding/recurring-expenses", GROCERIES).andExpect(status().isCreated());

        JsonNode plan = read(send(student, POST, RUN, FEE_INCREASE).andExpect(status().isOk())).get("rebudget");

        // Groceries can drop by at most a quarter, 100 a month; four cuts from today raise the lowest
        // point from -3449.50 to -3149.50, which is still short
        JsonNode cut = plan.get("cuts").get(0);
        assertThat(cut.get("category").asString()).isEqualTo("GROCERIES");
        assertMoney(cut.get("cutPerMonth"), "100.00");
        assertMoney(cut.get("suggestedMonthly"), "300.00");
        assertMoney(plan.get("shortfall"), "3449.50");
        assertMoney(plan.get("remainingShortfall"), "3149.50");
        assertThat(plan.get("steps").get(0).asString())
                .isEqualTo("Spend $100.00 less on groceries each month, from $400.00 to $300.00");
    }

    @Test
    void comparesScenariosAgainstTheSameBaseline() throws Exception {
        saveOnboarding();

        JsonNode result = read(send(student, POST, COMPARE, """
                {"scenarios": [
                   {"name": "Fee increase", "changes": [
                      {"type": "ONE_OFF_COST", "description": "Fee increase", "amount": 1200, "startDate": "%s"}]},
                   {"name": "Cheaper room", "changes": [
                      {"type": "RECURRING_COST_CHANGE", "description": "Cheaper room", "amount": -200,
                       "startDate": "%s", "category": "RENT"}]}],
                 "projectUntil": "%s"}""".formatted(NEXT_MONTH, NEXT_MONTH, UNTIL))
                .andExpect(status().isOk()));

        assertMoney(result.get("baseline").get("endingBalance"), "-1049.50");
        JsonNode fee = result.get("scenarios").get(0);
        JsonNode room = result.get("scenarios").get(1);
        assertThat(fee.get("name").asString()).isEqualTo("Fee increase");
        assertMoney(fee.get("endingBalanceChange"), "-1200.00");
        assertMoney(fee.get("shortfall"), "2249.50");
        assertMoney(room.get("endingBalance"), "-449.50");
        assertMoney(room.get("endingBalanceChange"), "600.00");
        assertMoney(room.get("shortfall"), "649.50");
        assertThat(result.get("safestScenario").asString()).isEqualTo("Cheaper room");
    }

    @Test
    void rejectsDuplicateScenarioNamesAndInvalidChanges() throws Exception {
        JsonNode errors = read(send(student, POST, COMPARE, """
                {"scenarios": [
                   {"name": "Plan", "changes": [
                      {"type": "ONE_OFF_COST", "description": "Fee", "amount": 0, "startDate": "%s"}]},
                   {"name": " plan ", "changes": [
                      {"type": "ONE_OFF_COST", "description": "Fee", "amount": 10, "startDate": "%s"}]}]}"""
                .formatted(NEXT_MONTH, NEXT_MONTH))
                .andExpect(status().isBadRequest())).get("fieldErrors");

        assertThat(errors.get("scenarios[0].changes[0].amount").asString()).isEqualTo("Amount cannot be zero");
        assertThat(errors.get("scenarios[1].name").asString()).isEqualTo("Each scenario needs a different name");
    }

    @Test
    void requiresAtLeastTwoScenariosToCompare() throws Exception {
        send(student, POST, COMPARE, """
                {"scenarios": [{"name": "Only one", "changes": [
                   {"type": "ONE_OFF_COST", "description": "Fee", "amount": 10, "startDate": "%s"}]}]}"""
                .formatted(NEXT_MONTH))
                .andExpect(status().isBadRequest());
    }

    @Test
    void summarizesMonthlySpending() throws Exception {
        saveOnboarding();
        send(student, POST, "/api/onboarding/recurring-expenses", GROCERIES).andExpect(status().isCreated());

        JsonNode summary = read(send(student, GET, SPENDING, null).andExpect(status().isOk()));

        assertMoney(summary.get("totalMonthly"), "1250.00");
        assertMoney(summary.get("fixedMonthly"), "850.00");
        assertMoney(summary.get("variableMonthly"), "400.00");
        assertThat(summary.get("categories").get(0).get("category").asString()).isEqualTo("RENT");
        assertMoney(summary.get("categories").get(1).get("sharePercent"), "32.0");
    }

    @Test
    void neverChangesTheSavedData() throws Exception {
        saveOnboarding();
        String before = read(send(student, GET, "/api/onboarding/bank-accounts", null)).toString();

        send(student, POST, RUN, FEE_INCREASE).andExpect(status().isOk());

        assertThat(read(send(student, GET, "/api/onboarding/bank-accounts", null)).toString()).isEqualTo(before);
    }

    @Test
    void explainsWhenThereAreNoAccounts() throws Exception {
        JsonNode result = read(send(student, POST, RUN, FEE_INCREASE).andExpect(status().isOk()));

        assertMoney(result.get("baseline").get("startingBalance"), "0.00");
        assertThat(result.get("notes").get(0).asString())
                .isEqualTo("No bank accounts are saved, so the projection starts from $0.00");
    }

    @Test
    void usesOnlyTheCurrentStudentsData() throws Exception {
        saveOnboarding();

        JsonNode result = read(send(register(), POST, RUN, FEE_INCREASE).andExpect(status().isOk()));

        assertMoney(result.get("baseline").get("startingBalance"), "0.00");
        assertThat(result.get("baseline").get("items")).isEmpty();
    }

    @Test
    void reportsEveryInvalidChange() throws Exception {
        JsonNode errors = read(send(student, POST, RUN, """
                {"changes": [
                   {"type": "ONE_OFF_COST", "description": "Fee", "amount": -5, "startDate": "%s", "endDate": "%s"},
                   {"type": "RECURRING_COST_CHANGE", "description": "Rent", "amount": 0, "startDate": "%s"}]}"""
                .formatted(TODAY.minusDays(1), NEXT_MONTH, NEXT_MONTH))
                .andExpect(status().isBadRequest())).get("fieldErrors");

        assertThat(errors.get("changes[0].amount").asString()).isEqualTo("Amount must be positive");
        assertThat(errors.get("changes[0].startDate").asString()).isEqualTo("Date cannot be in the past");
        assertThat(errors.get("changes[0].endDate").asString()).isEqualTo("Only recurring changes can have an end date");
        assertThat(errors.get("changes[1].amount").asString()).isEqualTo("Amount cannot be zero");
    }

    @Test
    void requiresAtLeastOneChangeAndKnownTypes() throws Exception {
        send(student, POST, RUN, """
                {"changes": []}""")
                .andExpect(status().isBadRequest());
        send(student, POST, RUN, FEE_INCREASE.replace("ONE_OFF_COST", "LOTTERY_WIN"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsProjectionsTooFarAhead() throws Exception {
        JsonNode errors = read(send(student, POST, RUN, FEE_INCREASE.replace(UNTIL.toString(), TODAY.plusMonths(25).toString()))
                .andExpect(status().isBadRequest())).get("fieldErrors");

        assertThat(errors.get("projectUntil").asString()).isEqualTo("Projections can run at most 24 months ahead");
    }

    @Test
    void requiresAuthentication() throws Exception {
        mockMvc.perform(request(POST, RUN).contentType(MediaType.APPLICATION_JSON).content(FEE_INCREASE))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(request(GET, SPENDING)).andExpect(status().isUnauthorized());
    }

    // --- Helpers ---

    private void saveOnboarding() throws Exception {
        send(student, PUT, "/api/onboarding/profile", PROFILE).andExpect(status().isOk());
        send(student, POST, "/api/onboarding/bank-accounts", CHEQUING).andExpect(status().isCreated());
        send(student, POST, "/api/onboarding/recurring-expenses", RENT).andExpect(status().isCreated());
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

    private ResultActions send(String email, HttpMethod method, String path, String body) throws Exception {
        // Start every request without cached entities, so that it really reads the database
        entityManager.flush();
        entityManager.clear();

        var builder = request(method, path).headers(headers -> headers.setBasicAuth(email, PASSWORD));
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
