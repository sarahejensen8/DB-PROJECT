package input;

/** One piece of command text identified by the lexer. */
public class Token {
    /** The kind of text a token contains. */
    public enum Kind {
        WORD, NUMBER, STRING, SYMBOL, END 
    }
    public final Kind kind;
    public final String text;
    public Token(Kind kind, String text) { 
        this.kind = kind; this.text = text;
     }






     
}
