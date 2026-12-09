package com.chemlab.db;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SqlTest {

    @Test
    void plainTermBecomesContainsPattern() {
        assertEquals("%beaker%", Sql.likePattern("beaker"));
    }

    @Test
    void surroundingWhitespaceIsIgnored() {
        assertEquals("%acid%", Sql.likePattern("  acid  "));
    }

    @Test
    void percentIsEscaped() {
        assertEquals("%50!%%", Sql.likePattern("50%"));
    }

    @Test
    void underscoreIsEscaped() {
        assertEquals("%a!_b%", Sql.likePattern("a_b"));
    }

    @Test
    void escapeCharacterItselfIsEscaped() {
        assertEquals("%a!!b%", Sql.likePattern("a!b"));
    }

    @Test
    void nullBecomesMatchEverythingPattern() {
        assertEquals("%%", Sql.likePattern(null));
    }
}
