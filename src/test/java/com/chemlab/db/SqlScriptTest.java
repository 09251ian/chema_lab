package com.chemlab.db;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The import path sends these statements to MySQL, so splitting has to be exact. */
class SqlScriptTest {

    @Test
    void splitsOnSemicolonsAndDropsComments() {
        List<String> statements = SqlScript.statements("""
                -- a comment with a ; in it
                CREATE TABLE a (id INT);
                # another comment
                INSERT INTO a VALUES (1); /* block ; comment */
                """);

        assertEquals(2, statements.size());
        assertEquals("CREATE TABLE a (id INT)", statements.get(0));
        assertEquals("INSERT INTO a VALUES (1)", statements.get(1));
    }

    @Test
    void keepsSemicolonsInsideStringsAndIdentifiers() {
        List<String> statements = SqlScript.statements(
                "INSERT INTO a VALUES ('one;two'); SELECT `odd;name` FROM a;");

        assertEquals(2, statements.size());
        assertTrue(statements.get(0).contains("'one;two'"));
        assertTrue(statements.get(1).contains("`odd;name`"));
    }

    @Test
    void honoursDelimiterBlocks() {
        List<String> statements = SqlScript.statements("""
                DROP PROCEDURE IF EXISTS p;
                DELIMITER $$
                CREATE PROCEDURE p()
                BEGIN
                    SET @a = 1;
                    SET @b = 2;
                END$$
                DELIMITER ;
                CALL p();
                """);

        assertEquals(3, statements.size());
        assertEquals("DROP PROCEDURE IF EXISTS p", statements.get(0));
        assertTrue(statements.get(1).startsWith("CREATE PROCEDURE p()"));
        assertTrue(statements.get(1).contains("SET @b = 2"));
        assertFalse(statements.get(1).contains("$$"));
        assertEquals("CALL p()", statements.get(2));
    }

    @Test
    void keepsATrailingStatementWithoutTerminator() {
        List<String> statements = SqlScript.statements("SELECT 1;\nSELECT 2");

        assertEquals(2, statements.size());
        assertEquals("SELECT 2", statements.get(1));
    }

    @Test
    void ignoresBlankScripts() {
        assertTrue(SqlScript.statements("").isEmpty());
        assertTrue(SqlScript.statements("-- only a comment\n").isEmpty());
    }

    @Test
    void recognisesDatabaseSelection() {
        assertTrue(SqlScript.selectsDatabase("USE chemlab"));
        assertTrue(SqlScript.selectsDatabase("  create database if not exists chemlab"));
        assertFalse(SqlScript.selectsDatabase("CREATE TABLE users (id INT)"));
        assertFalse(SqlScript.selectsDatabase("SELECT DATABASE()"));
    }

    @Test
    void bundledScriptsSplitWithoutDelimiterLeaking() throws IOException {
        String[] scripts = {
                "db/schema.sql",
                "db/create_app_user.sql",
                "db/migrations/001_hardening.sql",
                "db/migrations/002_workflow.sql",
                "db/migrations/003_soft_delete.sql",
                "db/migrations/004_user_contact_and_id.sql"
        };

        for (String script : scripts) {
            String text = read(script);
            List<String> statements = SqlScript.statements(text);
            assertFalse(statements.isEmpty(), script + " produced no statements");
            for (String statement : statements) {
                assertFalse(statement.toUpperCase().startsWith("DELIMITER"),
                        script + " leaked a DELIMITER line");
                assertFalse(statement.contains("$$"),
                        script + " leaked a custom delimiter");
            }

            // Every routine in the file must come out as exactly one statement with its
            // whole body, which only happens when the DELIMITER lines are honoured.
            long routinesInFile = text.toUpperCase().split("CREATE PROCEDURE", -1).length - 1;
            long routinesInStatements = statements.stream()
                    .filter(s -> s.toUpperCase().startsWith("CREATE PROCEDURE"))
                    .count();
            assertEquals(routinesInFile, routinesInStatements,
                    script + " procedure block was split");
            statements.stream()
                    .filter(s -> s.toUpperCase().startsWith("CREATE PROCEDURE"))
                    .forEach(body -> assertTrue(body.trim().toUpperCase().endsWith("END"),
                            script + " procedure body was cut short"));
        }
    }

    private static String read(String resource) throws IOException {
        try (InputStream in = SqlScriptTest.class.getClassLoader()
                .getResourceAsStream(resource)) {
            if (in == null) {
                throw new IOException("resource not found: " + resource);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
