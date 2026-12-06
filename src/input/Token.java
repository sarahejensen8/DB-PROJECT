package input;

/** One lexical token produced by Lexer. */
public class Token {
    public enum Kind { 
        WORD, NUMBER, STRING, SYMBOL, END 
    }
    public final Kind kind;
    public final String text;
    public Token(Kind kind, String text) { 
        this.kind = kind; this.text = text;
     }






     
}
