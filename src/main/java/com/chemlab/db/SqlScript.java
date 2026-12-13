package com.chemlab.db;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Splits a MySQL script into single statements that JDBC can send.
 *
 * <p>The {@code mysql} command-line client understands the {@code DELIMITER} directive and
 * sends one statement at a time; JDBC has no such client, so the scripts are split here.
 * Line comments ({@code --}, {@code #}), block comments, quoted strings and backtick
 * identifiers are respected, so a semicolon inside a routine body or a string never ends a
 * statement. A {@code DELIMITER} line is consumed, never sent to the server.</p>
 */
public final class SqlScript {

    private static final String DELIMITER_DIRECTIVE = "DELIMITER ";

    private SqlScript() {
    }

    /** The executable statements of {@code script}, in order, without their terminators. */
    public static List<String> statements(String script) {
        List<String> statements = new ArrayList<>();
        if (script == null || script.isBlank()) {
            return statements;
        }

        String delimiter = ";";
        StringBuilder segment = new StringBuilder();
        for (String line : script.split("\r?\n", -1)) {
            String trimmed = line.trim();
            if (trimmed.regionMatches(true, 0, DELIMITER_DIRECTIVE, 0,
                    DELIMITER_DIRECTIVE.length())) {
                statements.addAll(split(segment.toString(), delimiter));
                segment.setLength(0);
                delimiter = trimmed.substring(DELIMITER_DIRECTIVE.length()).trim();
                if (delimiter.isEmpty()) {
                    delimiter = ";";
                }
                continue;
            }
            segment.append(line).append('\n');
        }
        statements.addAll(split(segment.toString(), delimiter));
        return statements;
    }

    /**
     * True for statements that choose or create a schema. The caller connects to the right
     * database itself, so these are skipped instead of being replayed.
     */
    public static boolean selectsDatabase(String statement) {
        String head = statement.stripLeading().toUpperCase(Locale.ROOT);
        return head.startsWith("USE ")
                || head.startsWith("CREATE DATABASE")
                || head.startsWith("CREATE SCHEMA");
    }

    private static List<String> split(String text, String delimiter) {
        List<String> statements = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int index = 0;
        int length = text.length();

        while (index < length) {
            if (text.startsWith(delimiter, index)) {
                add(statements, current);
                index += delimiter.length();
                continue;
            }

            char c = text.charAt(index);

            if (c == '-' && index + 1 < length && text.charAt(index + 1) == '-') {
                int end = text.indexOf('\n', index);
                index = end < 0 ? length : end;
                current.append(' ');
                continue;
            }
            if (c == '#') {
                int end = text.indexOf('\n', index);
                index = end < 0 ? length : end;
                current.append(' ');
                continue;
            }
            if (c == '/' && index + 1 < length && text.charAt(index + 1) == '*') {
                int end = text.indexOf("*/", index + 2);
                index = end < 0 ? length : end + 2;
                current.append(' ');
                continue;
            }
            if (c == '\'' || c == '"' || c == '`') {
                index = copyQuoted(text, index, current);
                continue;
            }

            current.append(c);
            index++;
        }

        add(statements, current);
        return statements;
    }

    /** Copies a quoted run (handling backslash escapes and doubled quotes) into {@code out}. */
    private static int copyQuoted(String text, int start, StringBuilder out) {
        char quote = text.charAt(start);
        int length = text.length();
        out.append(quote);
        int index = start + 1;
        while (index < length) {
            char c = text.charAt(index);
            out.append(c);
            if (c == '\\' && quote != '`' && index + 1 < length) {
                out.append(text.charAt(index + 1));
                index += 2;
                continue;
            }
            if (c == quote) {
                // '' inside a string is an escaped quote, not the end of it.
                if (index + 1 < length && text.charAt(index + 1) == quote) {
                    out.append(quote);
                    index += 2;
                    continue;
                }
                return index + 1;
            }
            index++;
        }
        return length;
    }

    private static void add(List<String> statements, StringBuilder current) {
        String statement = current.toString().trim();
        current.setLength(0);
        if (!statement.isEmpty() && !statement.equals(";")) {
            statements.add(statement);
        }
    }
}
