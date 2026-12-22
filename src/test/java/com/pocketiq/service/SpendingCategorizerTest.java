package com.pocketiq.service;

import com.pocketiq.enums.ExpenseCategory;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SpendingCategorizerTest {

    private final SpendingCategorizer categorizer = new SpendingCategorizer();

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "NETFLIX.COM 866-579-7172 ON         | SUBSCRIPTIONS",
            "Apple.com/bill                      | SUBSCRIPTIONS",
            "ROGERS WIRELESS PAD                 | PHONE",
            "ROGERS INTERNET                     | INTERNET",
            "Toronto Hydro-Electric              | UTILITIES",
            "NO FRILLS #3421                     | GROCERIES",
            "INTERAC PURCHASE - 1234 METRO 123   | GROCERIES",
            "UBER EATS TORONTO                   | OTHER",
            "UBER *TRIP                          | TRANSPORTATION",
            "PRESTO AUTOLOAD                     | TRANSPORTATION",
            "E-TRANSFER RENT JANUARY             | RENT",
            "GUARD.ME INTERNATIONAL              | INSURANCE",
            "CURRENT ACCOUNT FEE                 | OTHER",
            "SOMETHING UNKNOWN                   | OTHER"
    })
    void guessesTheCategoryFromTheDescription(String description, ExpenseCategory expected) {
        assertThat(categorizer.categorize(description)).isEqualTo(expected);
    }

    @Test
    void everyRuleWordIsInTheFormItIsMatchedIn() {
        assertThat(SpendingCategorizer.allWords())
                .allSatisfy(word -> assertThat(SpendingCategorizer.normalize(word)).isEqualTo(word));
    }
}
