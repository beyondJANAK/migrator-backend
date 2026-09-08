package com.migrator.app.service.console;

import com.migrator.app.enums.console.StatementKind;
import com.migrator.app.service.console.SqlStatementAnalyzer.ParsedStatement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The analyzer decides what runs and what needs confirming, and it is a lexer with a lot of edge
 * cases, so the ones that have actually bitten are pinned here rather than left to be rediscovered
 * from a database error message.
 *
 * <p>The first group exists because of a real bug: statements were sliced from the first token to
 * the last, and only bare words are tokenised - so every statement ending in a bracket, a literal
 * or a number was silently truncated before it reached the database.</p>
 */
class SqlStatementAnalyzerTest {

    private final SqlStatementAnalyzer analyzer = new SqlStatementAnalyzer();

    @Test
    @DisplayName("keeps the closing bracket of a CREATE TABLE")
    void keepsTrailingBracket() {
        String script = """
                CREATE TABLE users (
                    id BIGSERIAL PRIMARY KEY,
                    name VARCHAR(100) NOT NULL
                );""";

        List<ParsedStatement> statements = analyzer.analyze(script);

        assertEquals(1, statements.size());
        assertTrue(statements.getFirst().sql().endsWith(")"),
                "the statement was cut short: " + statements.getFirst().sql());
        assertEquals(StatementKind.CREATE, statements.getFirst().kind());
    }

    @Test
    @DisplayName("keeps a trailing string literal")
    void keepsTrailingLiteral() {
        List<ParsedStatement> statements = analyzer.analyze("select id from users where name = 'bob'");

        assertEquals(1, statements.size());
        assertEquals("select id from users where name = 'bob'", statements.getFirst().sql());
    }

    @Test
    @DisplayName("keeps a trailing number")
    void keepsTrailingNumber() {
        assertEquals("select 1", analyzer.analyze("select 1").getFirst().sql());
    }

    @Test
    @DisplayName("splits on semicolons and keeps each statement whole")
    void splitsStatements() {
        String script = "insert into t (a) values (1);\ninsert into t (a) values (2);";

        List<ParsedStatement> statements = analyzer.analyze(script);

        assertEquals(2, statements.size());
        assertEquals("insert into t (a) values (1)", statements.get(0).sql());
        assertEquals("insert into t (a) values (2)", statements.get(1).sql());
        assertEquals(StatementKind.INSERT, statements.get(1).kind());
    }

    @Test
    @DisplayName("a semicolon inside a literal is not a boundary")
    void semicolonInsideLiteralIsNotABoundary() {
        List<ParsedStatement> statements = analyzer.analyze("update t set note = 'a;b' where id = 1");

        assertEquals(1, statements.size());
        assertEquals("update t set note = 'a;b' where id = 1", statements.getFirst().sql());
        assertFalse(statements.getFirst().unguarded(), "the WHERE clause was missed");
    }

    @Test
    @DisplayName("a script of nothing but comments has no statements")
    void commentsOnly() {
        assertTrue(analyzer.analyze("-- just a note\n/* and another */").isEmpty());
    }

    @Test
    @DisplayName("an UPDATE with no WHERE at depth zero is unguarded")
    void updateWithoutWhereIsUnguarded() {
        assertTrue(analyzer.analyze("update users set active = false").getFirst().unguarded());
        // A WHERE inside a subquery narrows the subquery, not the rows being written.
        assertTrue(analyzer.analyze(
                "update users set tier = (select t from x where x.id = 1)").getFirst().unguarded());
    }

    @Test
    @DisplayName("TRUNCATE and DROP always need confirming")
    void destructiveStatementsAreAlwaysUnguarded() {
        assertTrue(analyzer.analyze("truncate table users").getFirst().unguarded());
        assertTrue(analyzer.analyze("drop table users").getFirst().unguarded());
    }

    @Test
    @DisplayName("a CTE is classified by the verb it hides, not by WITH")
    void cteResolvesToItsRealVerb() {
        List<ParsedStatement> statements =
                analyzer.analyze("with x as (select id from a) delete from b where id in (select id from x)");

        assertEquals(StatementKind.DELETE, statements.getFirst().kind());
    }

    @org.junit.jupiter.api.Test
    void refusesSessionEscapeAndClassifiesNestedWritesConservatively() {
        var analyzer = new SqlStatementAnalyzer();
        for (String sql : java.util.List.of("SET SESSION AUTHORIZATION admin", "SET LOCAL ROLE admin", "BEGIN READ WRITE", "COMMIT", "RESET ALL")) {
            org.junit.jupiter.api.Assertions.assertTrue(analyzer.analyze(sql).getFirst().prohibited(), sql);
        }
        for (String sql : java.util.List.of("WITH x AS (DELETE FROM demo RETURNING *) SELECT * FROM x", "EXPLAIN ANALYZE DELETE FROM demo")) {
            var statement=analyzer.analyze(sql).getFirst();
            org.junit.jupiter.api.Assertions.assertEquals(com.migrator.app.enums.console.StatementKind.OTHER,statement.kind());
            org.junit.jupiter.api.Assertions.assertTrue(statement.unguarded());
        }
        org.junit.jupiter.api.Assertions.assertEquals(com.migrator.app.enums.console.StatementKind.CREATE,analyzer.analyze("SELECT * INTO copied FROM demo").getFirst().kind());
    }
}
