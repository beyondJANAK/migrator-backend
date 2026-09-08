package com.migrator.app.service.console;

import com.migrator.app.enums.console.StatementKind;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Splits a console script into statements and works out what each one does.
 *
 * <p>Two questions have to be answered before anything is sent to a user's database: which
 * permission does this statement need, and is it the kind of statement that deletes half a table
 * because someone forgot a WHERE clause. Both are answered here, on the server - the editor asks
 * the same questions to draw its warnings, but a client-side check is a courtesy, not a control.</p>
 *
 * <p>This is a lexer, not a parser. It never tries to understand a statement, only to find the
 * boundaries between them and read the leading verb, which is all the two questions need. What it
 * does have to be exact about is knowing when it is <em>inside</em> something: a semicolon in a
 * string literal does not end a statement, and the word {@code where} inside a comment does not
 * make a DELETE safe. So it tracks single quotes (including {@code ''} doubling and {@code E'\''}
 * backslash escapes), quoted identifiers, {@code --} line comments, nestable block comments, and
 * dollar-quoted bodies - the last of which matters because a stored function's body is full of
 * semicolons that are not statement boundaries.</p>
 *
 * <p>Anything it cannot classify becomes {@link StatementKind#OTHER}, which requires the most
 * privileged action rather than the least. Failing to recognise a statement must never be the same
 * as deciding it is harmless.</p>
 */
@Component
public class SqlStatementAnalyzer {

    /** Verbs that read without writing. */
    private static final Set<String> READ_VERBS = Set.of("select", "table", "values", "explain", "show");

    /** Verbs whose effect is confined to the current session. */
    private static final Set<String> SESSION_VERBS =
            Set.of("begin", "commit", "rollback", "start", "end", "set", "reset", "savepoint", "release");

    /** The verb a CTE prefix is ultimately hiding, searched for at bracket depth zero. */
    private static final Set<String> CTE_VERBS = Set.of("select", "insert", "update", "delete");

    /**
     * Statements this console refuses outright, whatever anyone has been granted.
     *
     * <p>The console exists to inspect and correct <em>data</em>, and its permissions are the four
     * this application knows about. Nothing in that vocabulary describes "may hand another account
     * write access to the customer database", so no combination of grants here should be able to
     * mean it. These statements administer the server rather than the data in it: they change who
     * may connect, what they may do once connected, or whether the database exists at all, and
     * their blast radius reaches past the project whose permissions were checked.</p>
     *
     * <p>Where they are genuinely needed they belong with whoever administers the database, using
     * their own credentials and their own audit trail - not inside a migration tool whose
     * connection is very often a shared superuser.</p>
     *
     * <p>Keyed on the first two words, since the verb alone is not the decision: {@code drop table}
     * is an ordinary DDL statement, {@code drop database} is not.</p>
     */
    private static final Set<String> PROHIBITED_PHRASES = Set.of(
            // Privileges - the console's own permission model does not extend to the database's.
            "grant", "revoke", "reassign owned", "drop owned",
            // Accounts.
            "create role", "alter role", "drop role",
            "create user", "alter user", "drop user",
            "create group", "alter group", "drop group",
            // Becoming somebody else is how a permission check here stops describing what runs.
            "set role", "set authorization",
            // The container, not the contents.
            "create database", "alter database", "drop database",
            "create tablespace", "alter tablespace", "drop tablespace",
            // Server-wide configuration.
            "alter system");

    /**
     * One statement out of a script.
     *
     * @param index      position in the script, 0-based - the client uses it to highlight
     * @param sql        the statement itself, without its terminating semicolon
     * @param kind       what it does, and so what permission it needs
     * @param unguarded  true when it changes rows without narrowing which ones, or is destructive
     *                   by nature - the trigger for the confirmation prompt
     * @param prohibited true when the console refuses to run it at all, whatever the caller holds
     */
    public record ParsedStatement(int index, String sql, StatementKind kind, boolean unguarded,
                                  boolean prohibited) {

        /** A one-line form for dialogs and history rows, where the whole statement will not fit. */
        public String preview() {
            String flattened = sql.replaceAll("\\s+", " ").trim();
            return flattened.length() <= 120 ? flattened : flattened.substring(0, 117) + "...";
        }
    }

    /** A word and how deeply nested in brackets it was - depth is what keeps subqueries out. */
    private record Token(String word, int depth, int start, int end) {
    }

    /**
     * Splits a script into its statements, classified. Comment-only and empty fragments are
     * dropped, so a script of nothing but comments analyzes to an empty list rather than to a
     * statement that would fail at the database.
     */
    public List<ParsedStatement> analyze(String script) {
        if (script == null || script.isBlank()) {
            return List.of();
        }

        List<ParsedStatement> statements = new ArrayList<>();
        List<Token> current = new ArrayList<>();
        // Where the statement being collected begins in the source. Tracked here rather than taken
        // from the first token because the boundaries are the semicolons, not the words: see
        // addStatement for why the difference matters.
        int from = 0;

        for (Token token : tokenize(script)) {
            if (";".equals(token.word())) {
                addStatement(statements, script, from, token.start(), current);
                current = new ArrayList<>();
                from = token.end();
            } else {
                current.add(token);
            }
        }
        // A trailing statement without its semicolon - the common case for a single query.
        addStatement(statements, script, from, script.length(), current);
        return statements;
    }

    /**
     * Records one statement, its text taken as the whole span between the semicolons that bound it.
     *
     * <p>The span is deliberately <b>not</b> derived from the first and last token. Only bare words
     * and semicolons are tokenised - brackets, operators, numbers and string literals produce no
     * token at all, because none of them affect which permission a statement needs. Ending the
     * statement at the last word would therefore silently cut off whatever followed it:
     * {@code CREATE TABLE t (...)} would lose its closing bracket, {@code WHERE name = 'bob'} would
     * lose the value it compares against, and {@code SELECT 1} would come out as {@code SELECT}.
     * The database would then reject text the user never wrote.</p>
     *
     * <p>Taking the source span instead also means the user sees back exactly what they wrote -
     * their spacing, their casing, their inline comments.</p>
     *
     * <p>A fragment with no tokens is nothing but whitespace and comments; it is dropped rather
     * than sent, so a script of nothing but notes analyzes to an empty list.</p>
     */
    private void addStatement(List<ParsedStatement> statements, String script,
                              int from, int to, List<Token> tokens) {
        if (tokens.isEmpty()) {
            return;
        }
        String sql = script.substring(from, to).trim();
        if (sql.isEmpty()) {
            return;
        }
        StatementKind kind = classify(tokens);
        statements.add(new ParsedStatement(statements.size(), sql, kind,
                isUnguarded(kind, tokens), isProhibited(tokens)));
    }

    private StatementKind classify(List<Token> tokens) {
        String verb = tokens.getFirst().word();
        // Mixed/nested writes require every write grant, regardless of the outer verb.
        if ((verb.equals("with") || verb.equals("explain")) && tokens.stream()
                .anyMatch(t -> (tokens.getFirst().word().equals("explain") || t.depth() > 0) && Set.of("insert", "update", "delete", "merge", "create", "into").contains(t.word()))) {
            return StatementKind.OTHER;
        }
        if (verb.equals("with")) {
            verb = cteVerb(tokens);
        }
        if (verb.equals("select") && tokens.stream().anyMatch(t -> t.word().equals("into"))) {
            return StatementKind.CREATE;
        }
        if (READ_VERBS.contains(verb)) {
            return StatementKind.READ;
        }
        if (SESSION_VERBS.contains(verb)) {
            return StatementKind.SESSION;
        }
        return switch (verb) {
            case "insert" -> StatementKind.INSERT;
            case "update" -> StatementKind.UPDATE;
            case "delete" -> StatementKind.DELETE;
            case "truncate" -> StatementKind.TRUNCATE;
            case "create" -> StatementKind.CREATE;
            case "alter" -> StatementKind.ALTER;
            case "drop" -> StatementKind.DROP;
            // MERGE lands here on purpose: one statement can insert, update and delete, so there is
            // no honest single action to map it to. OTHER asks for the most privileged one.
            default -> StatementKind.OTHER;
        };
    }

    /**
     * The real verb behind a {@code WITH} prefix. The CTE bodies are parenthesised, so the first
     * verb still at depth zero is the statement's own - {@code WITH x AS (SELECT ...) DELETE ...}
     * is a DELETE, and treating it as a read would be exactly the wrong mistake to make.
     */
    private String cteVerb(List<Token> tokens) {
        return tokens.stream()
                .skip(1)
                .filter(token -> token.depth() == 0 && CTE_VERBS.contains(token.word()))
                .findFirst()
                .map(Token::word)
                .orElse("unknown");
    }

    /**
     * Whether this is one of the statements the console will not run at all (see
     * {@link #PROHIBITED_PHRASES}).
     *
     * <p>Both the verb on its own and the first two words are checked, because the list contains
     * some of each: {@code grant} is prohibited however it continues, while {@code drop} depends
     * entirely on the next word. Comments and whitespace between the two words do not hide
     * anything - by the time this runs they have already been tokenised away.</p>
     */
    private boolean isProhibited(List<Token> tokens) {
        String first = tokens.getFirst().word();
        if (SESSION_VERBS.contains(first) || PROHIBITED_PHRASES.contains(first)) {
            return true;
        }
        return tokens.size() > 1 && PROHIBITED_PHRASES.contains(first + " " + tokens.get(1).word());
    }

    /**
     * Whether the statement deserves a confirmation prompt. TRUNCATE, DROP and anything
     * unrecognised always do. An UPDATE or DELETE does when it has no WHERE at depth zero - a
     * WHERE inside a subquery narrows the subquery, not the rows being written.
     */
    private boolean isUnguarded(StatementKind kind, List<Token> tokens) {
        if (kind.isAlwaysDestructive()) {
            return true;
        }
        if (kind != StatementKind.UPDATE && kind != StatementKind.DELETE) {
            return false;
        }
        return tokens.stream().noneMatch(token -> token.depth() == 0 && token.word().equals("where"));
    }

    /**
     * Walks the script once, emitting bare words and statement terminators and skipping everything
     * that is not code. Everything this class knows is derived from these tokens.
     */
    private List<Token> tokenize(String script) {
        List<Token> tokens = new ArrayList<>();
        int length = script.length();
        int depth = 0;
        int i = 0;

        while (i < length) {
            char c = script.charAt(i);

            if (c == '-' && i + 1 < length && script.charAt(i + 1) == '-') {
                while (i < length && script.charAt(i) != '\n') {
                    i++;
                }
            } else if (c == '/' && i + 1 < length && script.charAt(i + 1) == '*') {
                i = skipBlockComment(script, i);
            } else if (c == '\'') {
                // An E-prefixed literal escapes with backslashes as well as by doubling, so the
                // preceding word decides how the literal ends.
                boolean escapes = !tokens.isEmpty()
                        && tokens.getLast().end() == i
                        && tokens.getLast().word().equals("e");
                i = skipSingleQuoted(script, i, escapes);
            } else if (c == '"') {
                i = skipDoubleQuoted(script, i);
            } else if (c == '$') {
                int afterDollarQuote = skipDollarQuoted(script, i);
                // Not a dollar-quote opener: a bare `$1` parameter or a stray `$`.
                i = afterDollarQuote == i ? i + 1 : afterDollarQuote;
            } else if (c == '(') {
                depth++;
                i++;
            } else if (c == ')') {
                depth = Math.max(0, depth - 1);
                i++;
            } else if (c == ';') {
                tokens.add(new Token(";", depth, i, i + 1));
                i++;
            } else if (Character.isLetter(c) || c == '_') {
                int start = i;
                while (i < length && (Character.isLetterOrDigit(script.charAt(i)) || script.charAt(i) == '_')) {
                    i++;
                }
                tokens.add(new Token(script.substring(start, i).toLowerCase(), depth, start, i));
            } else {
                i++;
            }
        }
        return tokens;
    }

    /** Block comments nest in PostgreSQL, so a depth counter is required, not a search for the end. */
    private int skipBlockComment(String script, int start) {
        int depth = 0;
        int i = start;
        while (i < script.length()) {
            if (script.startsWith("/*", i)) {
                depth++;
                i += 2;
            } else if (script.startsWith("*/", i)) {
                depth--;
                i += 2;
                if (depth == 0) {
                    return i;
                }
            } else {
                i++;
            }
        }
        return i;
    }

    private int skipSingleQuoted(String script, int start, boolean backslashEscapes) {
        int i = start + 1;
        while (i < script.length()) {
            char c = script.charAt(i);
            if (backslashEscapes && c == '\\') {
                i += 2;
            } else if (c == '\'') {
                // A doubled quote is an escaped quote, not the end of the literal.
                if (i + 1 < script.length() && script.charAt(i + 1) == '\'') {
                    i += 2;
                } else {
                    return i + 1;
                }
            } else {
                i++;
            }
        }
        return i;
    }

    private int skipDoubleQuoted(String script, int start) {
        int i = start + 1;
        while (i < script.length()) {
            if (script.charAt(i) == '"') {
                if (i + 1 < script.length() && script.charAt(i + 1) == '"') {
                    i += 2;
                } else {
                    return i + 1;
                }
            } else {
                i++;
            }
        }
        return i;
    }

    /**
     * Skips a {@code $$ ... $$} or {@code $tag$ ... $tag$} body, returning {@code start} unchanged
     * when the dollar does not open one. Function bodies live inside these and are full of
     * semicolons that must not be read as statement boundaries.
     */
    private int skipDollarQuoted(String script, int start) {
        int i = start + 1;
        // A tag is an identifier, so it cannot begin with a digit - which is what keeps `$1`
        // parameter placeholders from being mistaken for an opener.
        if (i < script.length() && Character.isDigit(script.charAt(i))) {
            return start;
        }
        while (i < script.length() && (Character.isLetterOrDigit(script.charAt(i)) || script.charAt(i) == '_')) {
            i++;
        }
        if (i >= script.length() || script.charAt(i) != '$') {
            return start;
        }

        String delimiter = script.substring(start, i + 1);
        int end = script.indexOf(delimiter, i + 1);
        return end < 0 ? script.length() : end + delimiter.length();
    }
}
