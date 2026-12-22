package com.pocketiq.service;

import com.pocketiq.enums.ExpenseCategory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;

/**
 * Guesses an expense category from a statement description, using names of common Canadian
 * merchants and billers. Rules are checked in order and the first match wins, so specific names
 * come before general ones: "Rogers Wireless" is a phone bill even though Rogers also sells
 * internet. Words are matched whole, so "rent" does not match "current".
 * Anything unrecognised is OTHER; the student can correct it.
 */
@Component
public class SpendingCategorizer {

    private record Rule(ExpenseCategory category, List<String> words) {
    }

    private static final List<Rule> RULES = List.of(
            // Food delivery is not transportation, even when it is Uber
            rule(ExpenseCategory.OTHER, "UBER EATS", "UBEREATS", "SKIP THE DISHES", "SKIPTHEDISHES", "DOORDASH"),
            rule(ExpenseCategory.RENT, "RENT", "LANDLORD", "PROPERTY MANAGEMENT", "PROPERTY MGMT", "RESIDENCE",
                    "HOUSING", "APARTMENTS", "TENANT"),
            rule(ExpenseCategory.PHONE, "FIDO", "KOODO", "PUBLIC MOBILE", "CHATR", "FREEDOM MOBILE", "VIRGIN PLUS",
                    "VIRGIN MOBILE", "LUCKY MOBILE", "TELUS MOBILITY", "BELL MOBILITY", "ROGERS WIRELESS", "WIRELESS"),
            rule(ExpenseCategory.INTERNET, "INTERNET", "TEKSAVVY", "START COM", "SHAW", "VIDEOTRON", "COGECO",
                    "EBOX", "ROGERS", "BELL CANADA", "TELUS"),
            rule(ExpenseCategory.UTILITIES, "HYDRO", "ENBRIDGE", "FORTISBC", "ALECTRA", "EPCOR", "ENMAX", "ATCO",
                    "UNION GAS", "WATER", "UTILITY", "UTILITIES", "ELECTRICITY"),
            rule(ExpenseCategory.SUBSCRIPTIONS, "NETFLIX", "SPOTIFY", "DISNEY", "PRIME VIDEO", "AMAZON PRIME",
                    "AMZN PRIME", "APPLE COM", "ITUNES", "YOUTUBE", "CRAVE", "GOOGLE ONE", "GOOGLE STORAGE",
                    "MICROSOFT", "ADOBE", "OPENAI", "CHATGPT", "PATREON", "DUOLINGO", "GOODLIFE",
                    "PLANET FITNESS", "FIT4LESS"),
            rule(ExpenseCategory.INSURANCE, "INSURANCE", "INSUR", "ASSURANCE", "GUARD ME", "GUARDME", "SUN LIFE",
                    "MANULIFE", "INTACT", "AVIVA", "BELAIR"),
            rule(ExpenseCategory.GROCERIES, "NO FRILLS", "NOFRILLS", "FRESHCO", "LOBLAWS", "SOBEYS", "METRO",
                    "FOOD BASICS", "WALMART", "COSTCO", "SAFEWAY", "SAVE ON FOODS", "SUPERSTORE", "FARM BOY",
                    "ZEHRS", "FORTINOS", "IGA", "MAXI", "PROVIGO", "WHOLE FOODS", "GROCERY", "SUPERMARKET",
                    "GIANT TIGER", "T T SUPERMARKET"),
            rule(ExpenseCategory.TRANSPORTATION, "PRESTO", "TTC", "GO TRANSIT", "OC TRANSPO", "TRANSLINK",
                    "COMPASS", "STM", "UBER", "LYFT", "PETRO CANADA", "ESSO", "SHELL", "PIONEER", "HUSKY",
                    "PARKING", "VIA RAIL", "TRANSIT")
    );

    public ExpenseCategory categorize(String description) {
        String text = " " + normalize(description) + " ";
        for (Rule rule : RULES) {
            for (String word : rule.words()) {
                if (text.contains(" " + word + " ")) {
                    return rule.category();
                }
            }
        }
        return ExpenseCategory.OTHER;
    }

    /** Upper case, with anything but letters and digits turned into single spaces: "Apple.com/Bill" is "APPLE COM BILL". */
    static String normalize(String text) {
        return text == null ? "" : text.toUpperCase(Locale.CANADA).replaceAll("[^A-Z0-9]+", " ").trim();
    }

    private static Rule rule(ExpenseCategory category, String... words) {
        return new Rule(category, List.of(words));
    }

    /** Every rule's words, so a test can check they are already normalized and could ever match. */
    static List<String> allWords() {
        return RULES.stream().flatMap(rule -> rule.words().stream()).toList();
    }
}
