/**
 * A terminal symbol, a.k.a. a letter in the grammar.
 */
public enum LexicalUnit{
    /** Main */
    MAIN("Main"),
    /** [VarName] */
    VARNAME("[VarName]"),
    /** [Number] */
    NUMBER("[Number]"),
    /** TRUE */
    TRUE(),
    /** FALSE */
    FALSE(),
    /** <code>;</code> */
    SEMI(";"),
    /** <code>:=</code> */
    ASSIGN(":="),
    /** <code>(</code> */
    LPAREN("("),
    /** <code>)</code> */
    RPAREN(")"),
    /** <code>[</code> */
    LSQUARE("["),
    /** <code>]</code> */
    RSQUARE("]"),
    /** <code>-</code> */
    MINUS("-"),
    /** <code>+</code> */
    PLUS("+"),
    /** <code>*</code> */
    TIMES("*"),
    /** <code>/</code> */
    DIVIDE("/"),
    /** <code>@</code> */
    AROBASE("@"),
    /** <code>If</code> */
    IF,
    /** <code>{</code> */
    LBRACK("{"),
    /** <code>}</code> */
    RBRACK("}"),
    /** <code>!</code> */
    NEGATION("!"),
    /** <code>&amp;&amp;</code> */
    AND("&&"),
    /** <code>||</code> */
    OR("||"),
    /** <code>==</code> */
    EQUAL("=="),
    /** <code>&lt;=</code> */
    SMALEQ("<="),
    /** <code>&lt;</code> */
    SMALLER("<"),
    /** <code>LOOP</code> */
    LOOP(),
    /** <code>IN</code> */
    IN(),
    /** <code>ɛ</code> */
    EPSILON("ɛ"),
    /** End Of Stream */
    EOS(); // End of stream
    
    private String text;
    
    private LexicalUnit() {
       this.text = this.name();
    }
    private LexicalUnit(String text) {
       this.text = text;
    }
    
    /**
     * Returns the representation the terminal.
     * 
     * @return a String containing the terminal type (word or abstract expression).
     */
     @Override
    public String toString() {
        return this.text;
    }
    
    
    /**
     * Returns the LaTeX code representing the terminal.
     * 
     * @return a String containing the LaTeX code for the terminal.
     */
    public String toTexString() {
        if (this == EPSILON) {
           return "$\\varepsilon$";
        } else {
           return "\\texttt{"
               + this.toString().replaceAll("&", "\\\\&")
                                .replaceAll("\\{", "\\\\{")
                                .replaceAll("\\}", "\\\\}")
                                .replaceAll("_", "\\\\_")
                                .replaceAll("\\$", "\\\\$") + "}";
        }
    }
}
