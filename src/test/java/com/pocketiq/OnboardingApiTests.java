package com.pocketiq;

import com.pocketiq.entity.User;
import com.pocketiq.enums.AuthProvider;
import com.pocketiq.repository.UserRepository;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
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
import tools.jackson.databind.node.ObjectNode;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Runs real requests through security and PostgreSQL. Every test is rolled back afterwards. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class OnboardingApiTests {

    private static final String BASE = "/api/onboarding";
    private static final String PASSWORD = "correct-password";
    private static final LocalDate NEXT_MONTH = LocalDate.now().plusMonths(1);
    private static final LocalDate LAST_MONTH = LocalDate.now().minusMonths(1);

    private static final String PROFILE = """
            {"institutionName": "Conestoga College", "province": "ONTARIO", "programName": "Software Engineering",
             "programStartDate": "2026-09-08", "expectedGraduationDate": "2028-04-28", "internationalStudent": true,
             "primaryFinancialGoal": "Save for tuition", "reviewFrequency": "MONTHLY"}""";
    private static final String GIC = """
            {"sourceType": "GIC", "estimatedAmount": 20635.00, "nextExpectedDate": "%s"}""".formatted(NEXT_MONTH);
    private static final String CHEQUING = """
            {"accountName": "Main Chequing Account", "institutionName": "RBC", "accountType": "CHEQUING",
             "currentBalance": 1500.50}""";
    private static final String RENT = """
            {"expenseName": "Rent", "category": "RENT", "amount": 850, "frequency": "MONTHLY",
             "nextDueDate": "%s", "expenseType": "FIXED"}""".formatted(NEXT_MONTH);
    private static final String TUITION = """
            {"paymentName": "Winter tuition", "amount": 8200.75, "dueDate": "%s"}""".formatted(NEXT_MONTH);

    @Autowired private MockMvc mockMvc;
    @Autowired private JsonMapper jsonMapper;
    @Autowired private EntityManager entityManager;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private String student;
    private String otherStudent;

    @BeforeEach
    void registerStudents() {
        student = register(AuthProvider.LOCAL);
        otherStudent = register(AuthProvider.LOCAL);
    }

    // --- Student profile ---

    @Test
    void createsThenUpdatesTheSameProfile() throws Exception {
        send(student, GET, "/profile", null).andExpect(status().isNotFound());

        long id = idOf(send(student, PUT, "/profile", PROFILE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.institutionName").value("Conestoga College"))
                .andExpect(jsonPath("$.province").value("ONTARIO"))
                .andExpect(jsonPath("$.programStartDate").value("2026-09-08"))
                .andExpect(jsonPath("$.internationalStudent").value(true)));

        send(student, PUT, "/profile", PROFILE.replace("Conestoga College", "University of Waterloo"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id));

        send(student, GET, "/profile", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.institutionName").value("University of Waterloo"));
    }

    @Test
    void rejectsGraduationBeforeProgramStart() throws Exception {
        send(student, PUT, "/profile", PROFILE.replace("2028-04-28", "2026-09-07"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.expectedGraduationDate").exists());

        send(student, GET, "/profile", null).andExpect(status().isNotFound());
    }

    @Test
    void reportsEveryInvalidProfileField() throws Exception {
        send(student, PUT, "/profile", """
                {"institutionName": "  ", "programName": ""}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.path").value(BASE + "/profile"))
                .andExpect(jsonPath("$.fieldErrors.institutionName").value("Institution name is required"))
                .andExpect(jsonPath("$.fieldErrors.programName").value("Program name is required"))
                .andExpect(jsonPath("$.fieldErrors.province").value("Province is required"));
    }

    // --- Funding sources, bank accounts, expenses and payments ---

    @Test
    void addsMultipleFundingSourcesIncludingTheSameType() throws Exception {
        saveProfile();
        send(student, POST, "/funding-sources", GIC)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.currency").value("CAD"))
                .andExpect(jsonPath("$.isRecurring").value(false))
                .andExpect(jsonPath("$.frequency").isEmpty());
        send(student, POST, "/funding-sources", GIC).andExpect(status().isCreated());
        send(student, POST, "/funding-sources", """
                {"sourceType": "PART_TIME_JOB", "estimatedAmount": 640, "frequency": "BIWEEKLY", "isRecurring": true}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.isRecurring").value(true));

        send(student, GET, "/funding-sources", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].estimatedAmount").value(20635.00))
                .andExpect(jsonPath("$[2].sourceType").value("PART_TIME_JOB"));
    }

    @Test
    void rejectsRecurringOneTimeFunding() throws Exception {
        saveProfile();
        send(student, POST, "/funding-sources", """
                {"sourceType": "FAMILY_SUPPORT", "frequency": "ONE_TIME", "isRecurring": true}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.frequency").exists());
    }

    @Test
    void addsMultipleBankAccounts() throws Exception {
        saveProfile();
        send(student, POST, "/bank-accounts", CHEQUING)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.balanceUpdatedAt").isNotEmpty());
        send(student, POST, "/bank-accounts", CHEQUING.replace("CHEQUING", "SAVINGS").replace("1500.50", "0"))
                .andExpect(status().isCreated());

        send(student, GET, "/bank-accounts", null)
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].currentBalance").value(1500.50))
                .andExpect(jsonPath("$[1].accountType").value("SAVINGS"));
    }

    @Test
    void balanceTimestampMovesOnlyWhenTheBalanceChanges() throws Exception {
        saveProfile();
        long id = idOf(send(student, POST, "/bank-accounts", CHEQUING));
        String original = read(send(student, GET, "/bank-accounts", null)).get(0).get("balanceUpdatedAt").asString();

        send(student, PUT, "/bank-accounts/" + id, CHEQUING.replace("Main Chequing", "Everyday"))
                .andExpect(jsonPath("$.accountName").value("Everyday Account"))
                .andExpect(jsonPath("$.balanceUpdatedAt").value(original));

        JsonNode changed = read(send(student, PUT, "/bank-accounts/" + id, CHEQUING.replace("1500.50", "99")));
        assertThat(changed.get("balanceUpdatedAt").asString()).isNotEqualTo(original);
    }

    @Test
    void addsRecurringExpensesWithOptionalDueDate() throws Exception {
        saveProfile();
        send(student, POST, "/recurring-expenses", RENT).andExpect(status().isCreated());
        send(student, POST, "/recurring-expenses", """
                {"expenseName": "Dog walker", "category": "OTHER", "amount": 40.25, "frequency": "WEEKLY",
                 "expenseType": "VARIABLE"}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nextDueDate").isEmpty());

        send(student, GET, "/recurring-expenses", null)
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[1].expenseName").value("Dog walker"));
    }

    @Test
    void addsUpcomingPaymentAsUnpaid() throws Exception {
        saveProfile();
        send(student, POST, "/upcoming-payments", TUITION)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount").value(8200.75))
                .andExpect(jsonPath("$.isPaid").value(false));
    }

    @Test
    void overduePaymentCanStillBeMarkedAsPaid() throws Exception {
        saveProfile();
        long id = idOf(send(student, POST, "/upcoming-payments", TUITION));
        entityManager.createQuery("update UpcomingPayment p set p.dueDate = :date where p.id = :id")
                .setParameter("date", LAST_MONTH).setParameter("id", id).executeUpdate();

        String overdue = TUITION.replace(NEXT_MONTH.toString(), LAST_MONTH.toString());
        send(student, PUT, "/upcoming-payments/" + id, overdue.replace("\"amount\"", "\"isPaid\": true, \"amount\""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isPaid").value(true));

        send(student, POST, "/upcoming-payments", overdue)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.dueDate").exists());
    }

    @Test
    void updatesAndDeletesEveryKindOfRecord() throws Exception {
        saveProfile();
        assertUpdatesAndDeletes("/funding-sources", GIC, GIC.replace("20635.00", "1.00"), "estimatedAmount");
        assertUpdatesAndDeletes("/bank-accounts", CHEQUING, CHEQUING.replace("1500.50", "1.00"), "currentBalance");
        assertUpdatesAndDeletes("/recurring-expenses", RENT, RENT.replace("850", "1.00"), "amount");
        assertUpdatesAndDeletes("/upcoming-payments", TUITION, TUITION.replace("8200.75", "1.00"), "amount");
    }

    private void assertUpdatesAndDeletes(String path, String created, String updated, String field) throws Exception {
        String record = path + "/" + idOf(send(student, POST, path, created).andExpect(status().isCreated()));

        send(student, PUT, record, updated).andExpect(status().isOk());
        send(student, GET, path, null).andExpect(jsonPath("$[0]." + field).value(1.00));

        send(student, DELETE, record, null).andExpect(status().isNoContent());
        send(student, GET, path, null).andExpect(jsonPath("$", hasSize(0)));
        send(student, DELETE, record, null).andExpect(status().isNotFound());
    }

    @Test
    void otherStepsNeedAProfileFirst() throws Exception {
        send(student, GET, "/bank-accounts", null).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));
        send(student, POST, "/bank-accounts", CHEQUING)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value(containsString("save your profile first")));
    }

    // --- Validation ---

    @ParameterizedTest
    @CsvSource({
            "/funding-sources, estimatedAmount, -5",
            "/funding-sources, estimatedAmount, 0",
            "/bank-accounts, currentBalance, -0.01",
            "/bank-accounts, currentBalance, 10.999",
            "/bank-accounts, currentBalance, 99999999999",
            "/bank-accounts, currentBalance, null",
            "/bank-accounts, currentBalance, '\"lots\"'",
            "/recurring-expenses, amount, 0",
            "/recurring-expenses, amount, -20",
            "/recurring-expenses, frequency, null",
            "/recurring-expenses, frequency, '\"HOURLY\"'",
            "/recurring-expenses, nextDueDate, '\"2020-01-01\"'",
            "/recurring-expenses, nextDueDate, '\"2027-02-30\"'",
            "/upcoming-payments, amount, 0",
            "/upcoming-payments, dueDate, null",
            "/upcoming-payments, currency, '\"dollars\"'"
    })
    void rejectsInvalidValues(String path, String field, String value) throws Exception {
        saveProfile();
        String valid = switch (path) {
            case "/funding-sources" -> GIC;
            case "/bank-accounts" -> CHEQUING;
            case "/recurring-expenses" -> RENT;
            default -> TUITION;
        };
        var body = (ObjectNode) jsonMapper.readTree(valid);
        body.set(field, jsonMapper.readTree(value));

        send(student, POST, path, body.toString())
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors." + field).isNotEmpty())
                .andExpect(content().string(not(containsString("jackson"))));
        send(student, GET, path, null).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void rejectsMalformedRequests() throws Exception {
        send(student, PUT, "/profile", "{not json").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("The request body is missing or is not valid JSON"));
        send(student, DELETE, "/bank-accounts/abc", null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid value for 'id'"));
    }

    // --- Progress and completion ---

    @Test
    void newStudentSeesAnEmptyOverview() throws Exception {
        send(student, GET, "", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status.onboardingCompleted").value(false))
                .andExpect(jsonPath("$.status.missingRequirements.profile").exists())
                .andExpect(jsonPath("$.profile").isEmpty())
                .andExpect(jsonPath("$.fundingSources", hasSize(0)))
                .andExpect(jsonPath("$.bankAccounts", hasSize(0)))
                .andExpect(jsonPath("$.recurringExpenses", hasSize(0)))
                .andExpect(jsonPath("$.upcomingPayments", hasSize(0)));
    }

    @Test
    void partialProgressIsKeptAndOnboardingCanBeFinishedLater() throws Exception {
        send(student, PUT, "/profile", """
                {"institutionName": "Conestoga College", "province": "ONTARIO", "programName": "Nursing"}""")
                .andExpect(status().isOk());
        send(student, POST, "/recurring-expenses", RENT).andExpect(status().isCreated());

        send(student, GET, "", null)
                .andExpect(jsonPath("$.status.onboardingCompleted").value(false))
                .andExpect(jsonPath("$.status.missingRequirements.programStartDate").exists())
                .andExpect(jsonPath("$.status.missingRequirements.expectedGraduationDate").exists())
                .andExpect(jsonPath("$.status.missingRequirements.availableFunds").exists())
                .andExpect(jsonPath("$.profile.programName").value("Nursing"))
                .andExpect(jsonPath("$.recurringExpenses", hasSize(1)));
        send(student, POST, "/complete", null).andExpect(status().isBadRequest());

        saveProfile();
        send(student, POST, "/bank-accounts", CHEQUING);
        send(student, POST, "/complete", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onboardingCompleted").value(true))
                .andExpect(jsonPath("$.onboardingCompletedAt").isNotEmpty());

        String completedAt = read(send(student, GET, "", null)
                .andExpect(jsonPath("$.status.onboardingCompleted").value(true)))
                .get("status").get("onboardingCompletedAt").asString();
        send(student, POST, "/complete", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onboardingCompletedAt").value(completedAt));
    }

    @Test
    void completionNeedsFundsWithAKnownAmount() throws Exception {
        send(student, POST, "/complete", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.profile").exists());

        saveProfile();
        send(student, POST, "/funding-sources", "{\"sourceType\": \"SCHOLARSHIP\"}").andExpect(status().isCreated());
        send(student, POST, "/complete", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.availableFunds").exists());

        send(student, POST, "/funding-sources", GIC);
        send(student, POST, "/complete", null).andExpect(status().isOk());
    }

    // --- Security ---

    @Test
    void studentsCannotSeeOrChangeEachOthersRecords() throws Exception {
        saveProfile();
        send(otherStudent, PUT, "/profile", PROFILE.replace("Conestoga College", "McGill"));

        for (String[] step : new String[][]{
                {"/funding-sources", GIC}, {"/bank-accounts", CHEQUING},
                {"/recurring-expenses", RENT}, {"/upcoming-payments", TUITION}}) {

            String path = step[0];
            String record = path + "/" + idOf(send(student, POST, path, step[1]));

            send(otherStudent, GET, path, null).andExpect(jsonPath("$", hasSize(0)));
            send(otherStudent, PUT, record, step[1]).andExpect(status().isNotFound());
            send(otherStudent, DELETE, record, null).andExpect(status().isNotFound());
            send(student, GET, path, null).andExpect(jsonPath("$", hasSize(1)));
        }

        send(otherStudent, GET, "", null)
                .andExpect(jsonPath("$.profile.institutionName").value("McGill"))
                .andExpect(jsonPath("$.bankAccounts", hasSize(0)));
        send(student, GET, "/profile", null)
                .andExpect(jsonPath("$.institutionName").value("Conestoga College"));
    }

    @Test
    void aUserIdInTheBodyIsIgnored() throws Exception {
        Long otherId = userRepository.findByEmailIgnoreCase(otherStudent).orElseThrow().getId();
        send(student, PUT, "/profile", PROFILE.replaceFirst("\\{",
                "{\"userId\": %d, \"user\": {\"id\": %d}, ".formatted(otherId, otherId)))
                .andExpect(status().isOk());

        send(otherStudent, GET, "/profile", null).andExpect(status().isNotFound());
        send(student, GET, "/profile", null).andExpect(status().isOk());
    }

    @Test
    void responsesDoNotExposeUserDetails() throws Exception {
        saveProfile();
        send(student, GET, "", null)
                .andExpect(content().string(not(containsString("password"))))
                .andExpect(content().string(not(containsString(student))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/profile", "/funding-sources", "/bank-accounts", "/recurring-expenses", "/upcoming-payments"})
    void requiresAuthentication(String path) throws Exception {
        mockMvc.perform(request(GET, BASE + path)).andExpect(status().isUnauthorized());
        mockMvc.perform(request(GET, BASE + path).headers(headers -> headers.setBasicAuth(student, "wrong-password")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void writesRequireAuthentication() throws Exception {
        mockMvc.perform(request(PUT, BASE + "/profile").contentType(MediaType.APPLICATION_JSON).content(PROFILE))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(request(POST, BASE + "/complete")).andExpect(status().isUnauthorized());
    }

    @Test
    void googleAccountsCannotSignInWithAPassword() throws Exception {
        send(register(AuthProvider.GOOGLE), GET, "", null).andExpect(status().isUnauthorized());
    }

    @Test
    void allowsPreflightFromTheAngularApp() throws Exception {
        mockMvc.perform(options(BASE + "/profile")
                        .header("Origin", "http://localhost:4200")
                        .header("Access-Control-Request-Method", "PUT")
                        .header("Access-Control-Request-Headers", "authorization,content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:4200"));
    }

    // --- Helpers ---

    private String register(AuthProvider provider) {
        User user = new User();
        user.setFirstName("Test");
        user.setLastName("Student");
        user.setEmail(UUID.randomUUID() + "@example.test");
        user.setProvider(provider);
        user.setPassword(provider == AuthProvider.LOCAL ? passwordEncoder.encode(PASSWORD) : null);
        return userRepository.save(user).getEmail();
    }

    private void saveProfile() throws Exception {
        send(student, PUT, "/profile", PROFILE).andExpect(status().isOk());
    }

    private ResultActions send(String email, HttpMethod method, String path, String body) throws Exception {
        // Start every request without cached entities, so that it really reads the database
        entityManager.flush();
        entityManager.clear();

        var builder = request(method, BASE + path).headers(headers -> headers.setBasicAuth(email, PASSWORD));
        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(builder);
    }

    private JsonNode read(ResultActions result) throws Exception {
        return jsonMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private long idOf(ResultActions result) throws Exception {
        return read(result).get("id").asLong();
    }
}
