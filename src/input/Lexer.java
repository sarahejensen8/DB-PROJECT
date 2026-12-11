package input;

import java.util.ArrayList;
import java.util.List;

/** Splits command text into words, values, symbols, and comparison operators. */
public class Lexer {
    private final String source;
    private final List<Token> tokens = new ArrayList<Token>();
    private int start;
    private int current;

    public Lexer(String source) { this.source = source; }

    public List<Token> scanTokens() {
        while (current < source.length()) {
            start = current;
            scanToken();
        }
        tokens.add(new Token(Token.Kind.END, "<end>"));
        return tokens;
    }

    private void scanToken() {
        char c = source.charAt(current++);
        if (Character.isWhitespace(c)) return;
        if (c == '/') {
            while (current < source.length()
                    && !Character.isWhitespace(source.charAt(current))
                    && source.charAt(current) != ';') {
                current++;
            }
            add(Token.Kind.WORD); return;
        }
        if (Character.isLetter(c) || c == '_') {
            while (current < source.length()) {
                char n = source.charAt(current);
                if (!Character.isLetterOrDigit(n) && n != '_' && n != '.' && n != '/' && n != '-') break;
                current++;
            }
            add(Token.Kind.WORD); return;
        }
        if (Character.isDigit(c) || (c == '-' && current < source.length() && Character.isDigit(source.charAt(current)))) {
            while (current < source.length() && Character.isDigit(source.charAt(current))) current++;
            if (current < source.length() && source.charAt(current) == '.') {
                current++;
                while (current < source.length() && Character.isDigit(source.charAt(current))) current++;
            }
            add(Token.Kind.NUMBER); return;
        }
        if (c == '"') {
            while (current < source.length() && source.charAt(current) != '"') current++;
            if (current == source.length()) throw new IllegalArgumentException("Unterminated quoted string");
            String value = source.substring(start + 1, current++);
            tokens.add(new Token(Token.Kind.STRING, value)); return;
        }
        if (c == '<' || c == '>' || c == '!') {
            if (current < source.length() && source.charAt(current) == '=') current++;
            else if (c == '!') throw new IllegalArgumentException("Expected '=' after '!'");
            add(Token.Kind.SYMBOL); return;
        }
        if ("(),;=*".indexOf(c) >= 0) { add(Token.Kind.SYMBOL); return; }
        throw new IllegalArgumentException("Unexpected character: " + c);
    }

    private void add(Token.Kind kind) { tokens.add(new Token(kind, source.substring(start, current))); }
}
