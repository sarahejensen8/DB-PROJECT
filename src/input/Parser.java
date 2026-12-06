package input;

import model.ColumnDefinition;
import model.TableSchema;
import operations.Command;
import operations.CreateDatabaseCommand;
import operations.CreateTableCommand;
import operations.Describe;
import operations.Exit;
import operations.Insert;
import operations.Use;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Hand-written recursive-descent parser for the supported starter commands. */
public class Parser {
    private final List<Token> tokens;
    private int current;

    public Parser(String source) { tokens = new Lexer(source).scanTokens(); }

    public Command parseCommand() {
        Command command;
        if (match("CREATE")) {
            if (match("DATABASE")) {
                command = new CreateDatabaseCommand(expectIdentifier("database name"));
            } else if (match("TABLE")) {
                command = new CreateTableCommand(parseTableDefinition());
            } else {
                throw error("Expected DATABASE or TABLE after CREATE");
            }
        } else if (match("USE")) {
            command = new Use(expectIdentifier("database name"));
        } else if (match("DESCRIBE")) {
            command = new Describe(expectIdentifier("table name"));
        } else if (match("INSERT")) {
            command = parseInsert();
        } else if (match("EXIT")) {
            command = new Exit();
        } else {
            throw error("Unsupported command: " + peek().text);
        }
        expect(";");
        if (!isAtEnd()) throw error("Unexpected text after semicolon");
        return command;
    }

    private Command parseInsert() {
        String tableName = expectIdentifier("table name after INSERT");
        expectKeyword("VALUES");
        expect("(");

        List<Object> values = new ArrayList<Object>();
        values.add(parseConstant());
        while (match(",")) values.add(parseConstant());
        expect(")");
        return new Insert(tableName, values);
    }

    private Object parseConstant() {
        Token token = advance();
        if (token.kind == Token.Kind.STRING) return token.text;
        if (token.kind != Token.Kind.NUMBER) {
            throw error("Expected an integer, float, or quoted text value");
        }

        try {
            int decimalPoint = token.text.indexOf('.');
            if (decimalPoint < 0) return Integer.valueOf(token.text);

            // The assignment's Float form allows one or two digits after the decimal point.
            String wholePart = token.text.substring(0, decimalPoint);
            String fractionalPart = token.text.substring(decimalPoint + 1);
            if (fractionalPart.length() < 1 || fractionalPart.length() > 2) {
                throw error("Float values must have one or two digits after the decimal point");
            }
            Integer.parseInt(wholePart); // Also enforces the assignment's 32-bit integer range.
            Float value = Float.valueOf(token.text);
            if (Float.isNaN(value.floatValue()) || Float.isInfinite(value.floatValue())) {
                throw error("Float value is outside the supported range");
            }
            return value;
        } catch (NumberFormatException e) {
            throw error("Numeric value is outside the supported range: " + token.text);
        }
    }

    private TableSchema parseTableDefinition() {
        String tableName = expectIdentifier("table name");
        expect("(");
        List<ColumnDefinition> columns = new ArrayList<ColumnDefinition>();
        do {
            String columnName = expectIdentifier("column name");
            String type = expectIdentifier("column type").toUpperCase(Locale.ROOT);
            if (!type.equals("INTEGER") && !type.equals("TEXT") && !type.equals("FLOAT")) {
                throw error("Unsupported column type: " + type);
            }
            boolean primary = false;
            if (match("PRIMARY")) { expectKeyword("KEY"); primary = true; }
            if (primary && !columns.isEmpty()) {
                throw error("The assignment allows the primary key on the first column only");
            }
            columns.add(new ColumnDefinition(columnName, type, primary));
        } while (match(","));
        expect(")");
        if (columns.isEmpty()) throw error("A table must have at least one column");
        return new TableSchema(tableName, columns);
    }

    private String expectIdentifier(String description) {
        Token token = advance();
        if (token.kind != Token.Kind.WORD) throw error("Expected " + description);
        return token.text;
    }
    private void expectKeyword(String word) { if (!match(word)) throw error("Expected " + word); }
    private boolean match(String text) { if (check(text)) { advance(); return true; } return false; }
    private void expect(String text) { if (!match(text)) throw error("Expected '" + text + "'"); }
    private boolean check(String text) { return !isAtEnd() && peek().text.equalsIgnoreCase(text); }
    private Token advance() { if (!isAtEnd()) current++; return tokens.get(current - 1); }
    private Token peek() { return tokens.get(current); }
    private boolean isAtEnd() { return peek().kind == Token.Kind.END; }
    private IllegalArgumentException error(String message) { return new IllegalArgumentException(message); }
}
