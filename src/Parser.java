import java.util.List;
import java.io.FileReader;
import java.io.IOException;
import java.util.Arrays;

/**
 * Parser for Sel.
 * 
 * The parser implements a recursive descent mimicking the run of the pushdown automaton: the call stack replacing the automaton stack.
 * 
 * @author Mrudula Balachander, inspired from earlier versions of the project (exact authors not determined).
 *
 */
public class Parser{
    /**
     * Lexer object for the parsed file.
     */
    private LexicalAnalyzer scanner;
    /**
     * Current symbol at the head of the word to be read. This corresponds to the look-ahead (of length 1).
     */
    private Symbol current;
    /**
     * Option to print only the rule number (false) or the full rule (true).
     */
    private boolean fullRuleDisplay=false;
    /**
     * Option to print the rules at all (false by default: in Part 3 only the LLVM code is printed).
     */
    private boolean ruleDisplay=false;
    /**
     * Width (in characters) of the widest left handside in a production rule.
     */
    private static final int widestNonTerm=13; // <Instruction>
    /**
     * Width (in characters) of the highest rule number.
     */
    private static final int log10ruleCard=2; // 37 rules

    /**
     * Creates a Parser object for the provided file and initialized the look-ahead.
     * 
     * @param source a FileReader object for the parsed file.
     * @throws IOException in case the lexing fails (syntax error).
     */
    public Parser(FileReader source) throws IOException{
        this.scanner = new LexicalAnalyzer(source);
        this.current = scanner.nextToken();
    }
    
    /* Display of the rules */
    /**
     * Returns a string of several spaces.
     * 
     * @param n the number of spaces.
     * @return a String containing n spaces.
     */
    private static String multispace(int n) {
        String res="";
        for (int i=0;i<n;i++) {
            res+=" ";
        };
        return res;
    }
    
    /**
     * Outputs the rule used in the LL descent.
     * 
     * @param rNum the rule number.
     * @param ruleLhs the left hand-side of the rule as a String.
     * @param ruleRhs the right hand-side of the rule as a String.
     * @param full a boolean specifying whether to write only the rule number (false) or the full rule (true).
     */
    private static void ruleOutput(int rNum, String ruleLhs,String ruleRhs, boolean full) {
        if (full) {
            System.out.println("   ["+rNum+"]"+
                multispace(1+log10ruleCard-String.valueOf(rNum).length())+ // Align left hand-sides regardless of number of digits in rule number
                ruleLhs+multispace(2+widestNonTerm-ruleLhs.length())+ // Align right hand-sides regardless of length of the left hand-side
                "→  "+ruleRhs);
        } else {
            System.out.print(rNum+" ");
        }
    }
    
    /**
     * Outputs the rule used in the LL descent, using the fullRuleDisplay value to set the option of full display or not.
     * 
     * @param rNum the rule number.
     * @param ruleLhs the left hand-side of the rule as a String.
     * @param ruleRhs the right hand-side of the rule as a String.
     */
    private void ruleOutput(int rNum, String ruleLhs,String ruleRhs) {
        // Part 3: only the LLVM code may be written on stdout, so the rules are printed only on demand.
        if (!this.ruleDisplay) {return;}
        ruleOutput(rNum,ruleLhs,ruleRhs,this.fullRuleDisplay);
    }

    /**
     * Enables the display of the rules (Part 2 behaviour). Disabled by default.
     */
    public void displayRules() {
        this.ruleDisplay=true;
    }
    
    /**
     * Sets the display option to "Full rules".
     */
    public void displayFullRules() {
        this.ruleDisplay=true;
        this.fullRuleDisplay=true;
    }
    
    /**
     * Sets the display option to "Rule numbers only".
     */
    public void displayRuleNumbers() {
        this.fullRuleDisplay=false;
    }

    /* Matching of terminals */
    /**
     * Advances in the input stream, consuming one token.
     * 
     * @throws IOException in case the lexing fails (syntax error).
     */
    private void consume() throws IOException{
        current = scanner.nextToken();
    }

    /**
     * Matches a (terminal) token from the head of the word.
     * 
     * @param token then LexicalUnit (terminal) to be matched.
     * @throws IOException in case the lexing fails (syntax error).
     * @throws ParseException in case the matching fails (syntax error): the next tolen is not the one to be matched.
     * @return a ParseTree made of a single leaf (the matched terminal).
     */
    private ParseTree match(LexicalUnit token) throws IOException, ParseException{
        if(!current.getType().equals(token)){
            // There is a parsing error
            throw new ParseException(current, Arrays.asList(token));
        }
        else {
            Symbol cur = current;
            consume();
            return new ParseTree(cur);
        }
    }
    
    /* Applying grammar rules */
    /**
     * Parses the file.
     * 
     * @return a ParseTree containing the parsed file structured by the grammar rules.
     * @throws IOException in case the lexing fails (syntax error).
     * @throws ParseException in case the parsing fails (syntax error).
     */
    public ParseTree parse() throws IOException, ParseException{
        // Program is the initial symbol of the grammar
        ParseTree pt = deriveS();
        // Nothing may follow the closing } of the program
        if (current.getType() != LexicalUnit.EOS) {
            throw new ParseException(current, Arrays.asList(LexicalUnit.EOS));
        }
        if (this.ruleDisplay && !this.fullRuleDisplay) {System.out.println();} // New line at the end of list of rules
        return pt;
    }
    
     /** 
     * @return a ParseTree with a &lt;S&gt; non-terminal at the root.
     * @throws IOException in case the lexing fails (syntax error).
     * @throws ParseException in case the parsing fails (syntax error).
     */
    private ParseTree deriveS() throws IOException, ParseException{
        switch (current.getType()) {
            case MAIN:
                ruleOutput(1, "<S>", " Main ( ) { <Code> }");
                return new ParseTree(NonTerminal.S, Arrays.asList(
                    match(LexicalUnit.MAIN),
                    match(LexicalUnit.LPAREN),
                    match(LexicalUnit.RPAREN),
                    match(LexicalUnit.LBRACK),
                    deriveCode(),
                    match(LexicalUnit.RBRACK)
                ));
            default:
                throw new ParseException(current,NonTerminal.Code,Arrays.asList(
                    LexicalUnit.MAIN
                ));
        }
    }
    /**
     * Treats a &lt;Code&gt; at the top of the stack.
     * 
     * @return a ParseTree with a &lt;Code&gt; non-terminal at the root.
     * @throws IOException in case the lexing fails (syntax error).
     * @throws ParseException in case the parsing fails (syntax error).
     */
    private ParseTree deriveCode() throws IOException, ParseException{
        switch (current.getType()) {
            case AROBASE:
            case IN:
            case VARNAME:
            case LOOP:
            case IF:
                ruleOutput(2, "<Code>", " <Instruction> <Code>");
                return new ParseTree(NonTerminal.Code, Arrays.asList(
                    deriveInstruction(),
                    deriveCode()
                ));
            case RBRACK:
                ruleOutput(3, "<Code>", " ɛ");
                return new ParseTree(NonTerminal.Code, Arrays.asList(
                    new ParseTree(LexicalUnit.EPSILON)
                ));
            default:
                throw new ParseException(current,NonTerminal.Instruction,Arrays.asList(
                    LexicalUnit.AROBASE, LexicalUnit.IN, LexicalUnit.VARNAME, LexicalUnit.LOOP, LexicalUnit.IF, LexicalUnit.RBRACK
                ));
        }
    }
    /**
     * Treats a &lt;Instruction&gt; at the top of the stack.
     * 
     * @return a ParseTree with a &lt;Instruction&gt; non-terminal at the root.
     * @throws IOException in case the lexing fails (syntax error).
     * @throws ParseException in case the parsing fails (syntax error).
     */
    private ParseTree deriveInstruction() throws IOException, ParseException{
        switch (current.getType()) {
            case VARNAME:
                ruleOutput(4, "<Instruction>", " <Assign> ;");
                return new ParseTree(NonTerminal.Instruction, Arrays.asList(
                    deriveAssign(),
                    match(LexicalUnit.SEMI)
                ));
            case LOOP:
                ruleOutput(5, "<Instruction>", " <Loop>");
                return new ParseTree(NonTerminal.Instruction, Arrays.asList(
                    deriveLoop()
                ));
            case IF:
                ruleOutput(6, "<Instruction>", " <If>");
                return new ParseTree(NonTerminal.Instruction, Arrays.asList(
                    deriveIf()
                ));
            case AROBASE:
                ruleOutput(7, "<Instruction>", " @ [VarName] ;");
                return new ParseTree(NonTerminal.Instruction, Arrays.asList(
                    match(LexicalUnit.AROBASE),
                    match(LexicalUnit.VARNAME),
                    match(LexicalUnit.SEMI)
                ));
            case IN:
                ruleOutput(8, "<Instruction>", " IN [VarName] ;");
                return new ParseTree(NonTerminal.Instruction, Arrays.asList(
                    match(LexicalUnit.IN),
                    match(LexicalUnit.VARNAME),
                    match(LexicalUnit.SEMI)
                ));
            default:
                throw new ParseException(current,NonTerminal.Assign,Arrays.asList(
                    LexicalUnit.VARNAME, LexicalUnit.LOOP, LexicalUnit.IF, LexicalUnit.AROBASE, LexicalUnit.IN
                ));
        }
    }
    /**
     * Treats a &lt;Assign&gt; at the top of the stack.
     * 
     * @return a ParseTree with a &lt;Assign&gt; non-terminal at the root.
     * @throws IOException in case the lexing fails (syntax error).
     * @throws ParseException in case the parsing fails (syntax error).
     */
    private ParseTree deriveAssign() throws IOException, ParseException{
        switch (current.getType()) {
            case VARNAME:
                ruleOutput(9, "<Assign>", " [VarName] := <ExprArith>");
                return new ParseTree(NonTerminal.Assign, Arrays.asList(
                    match(LexicalUnit.VARNAME),
                    match(LexicalUnit.ASSIGN),
                    deriveExprArith()
                ));
            default:
                throw new ParseException(current,NonTerminal.ExprArith,Arrays.asList(
                    LexicalUnit.VARNAME
                ));
        }
    }
    /**
     * Treats a &lt;ExprArith&gt; at the top of the stack.
     * 
     * @return a ParseTree with a &lt;ExprArith&gt; non-terminal at the root.
     * @throws IOException in case the lexing fails (syntax error).
     * @throws ParseException in case the parsing fails (syntax error).
     */
    private ParseTree deriveExprArith() throws IOException, ParseException{
        switch (current.getType()) {
            case MINUS:
            case NUMBER:
            case VARNAME:
            case LPAREN:
                ruleOutput(10, "<ExprArith>", " <Prod> <ExprArith'>");
                return new ParseTree(NonTerminal.ExprArith, Arrays.asList(
                    deriveProd(),
                    deriveExprArithPrime()
                ));
            default:
                throw new ParseException(current,NonTerminal.ExprArithPrime,Arrays.asList(
                    LexicalUnit.MINUS, LexicalUnit.NUMBER, LexicalUnit.VARNAME, LexicalUnit.LPAREN
                ));
        }
    }
    /**
     * Treats a &lt;ExprArith'&gt; at the top of the stack.
     * 
     * @return a ParseTree with a &lt;ExprArith'&gt; non-terminal at the root.
     * @throws IOException in case the lexing fails (syntax error).
     * @throws ParseException in case the parsing fails (syntax error).
     */
    private ParseTree deriveExprArithPrime() throws IOException, ParseException{
        switch (current.getType()) {
            case PLUS:
                ruleOutput(11, "<ExprArith'>", " + <Prod> <ExprArith'>");
                return new ParseTree(NonTerminal.ExprArithPrime, Arrays.asList(
                    match(LexicalUnit.PLUS),
                    deriveProd(),
                    deriveExprArithPrime()
                ));
            case MINUS:
                ruleOutput(12, "<ExprArith'>", " - <Prod> <ExprArith'>");
                return new ParseTree(NonTerminal.ExprArithPrime, Arrays.asList(
                    match(LexicalUnit.MINUS),
                    deriveProd(),
                    deriveExprArithPrime()
                ));
            case RPAREN:
            case EQUAL:
            case SMALEQ:
            case SMALLER:
            case SEMI:
            case AND:
            case OR:
            case RSQUARE:
                ruleOutput(13, "<ExprArith'>", " ɛ");
                return new ParseTree(NonTerminal.ExprArithPrime, Arrays.asList(
                    new ParseTree(LexicalUnit.EPSILON)
                ));
            default:
                throw new ParseException(current,NonTerminal.Prod,Arrays.asList(
                    LexicalUnit.PLUS, LexicalUnit.MINUS, LexicalUnit.RPAREN, LexicalUnit.EQUAL, LexicalUnit.SMALEQ, LexicalUnit.SMALLER, LexicalUnit.SEMI, LexicalUnit.AND, LexicalUnit.OR, LexicalUnit.RSQUARE
                ));
        }
    }
    /**
     * Treats a &lt;Prod&gt; at the top of the stack.
     * 
     * @return a ParseTree with a &lt;Prod&gt; non-terminal at the root.
     * @throws IOException in case the lexing fails (syntax error).
     * @throws ParseException in case the parsing fails (syntax error).
     */
    private ParseTree deriveProd() throws IOException, ParseException{
        switch (current.getType()) {
            case MINUS:
            case NUMBER:
            case VARNAME:
            case LPAREN:
                ruleOutput(14, "<Prod>", " <Atom> <Prod'>");
                return new ParseTree(NonTerminal.Prod, Arrays.asList(
                    deriveAtom(),
                    deriveProdPrime()
                ));
            default:
                throw new ParseException(current,NonTerminal.ProdPrime,Arrays.asList(
                    LexicalUnit.MINUS, LexicalUnit.NUMBER, LexicalUnit.VARNAME, LexicalUnit.LPAREN
                ));
        }
    }
    /**
     * Treats a &lt;Prod'&gt; at the top of the stack.
     * 
     * @return a ParseTree with a &lt;Prod'&gt; non-terminal at the root.
     * @throws IOException in case the lexing fails (syntax error).
     * @throws ParseException in case the parsing fails (syntax error).
     */
    private ParseTree deriveProdPrime() throws IOException, ParseException{
        switch (current.getType()) {
            case TIMES:
                ruleOutput(15, "<Prod'>", " * <Atom> <Prod'>");
                return new ParseTree(NonTerminal.ProdPrime, Arrays.asList(
                    match(LexicalUnit.TIMES),
                    deriveAtom(),
                    deriveProdPrime()
                ));
            case DIVIDE:
                ruleOutput(16, "<Prod'>", " / <Atom> <Prod'>");
                return new ParseTree(NonTerminal.ProdPrime, Arrays.asList(
                    match(LexicalUnit.DIVIDE),
                    deriveAtom(),
                    deriveProdPrime()
                ));
            case PLUS:
            case MINUS:
            case RPAREN:
            case EQUAL:
            case SMALEQ:
            case SMALLER:
            case SEMI:
            case AND:
            case OR:
            case RSQUARE:
                ruleOutput(17, "<Prod'>", " ɛ");
                return new ParseTree(NonTerminal.ProdPrime, Arrays.asList(
                    new ParseTree(LexicalUnit.EPSILON)
                ));
            default:
                throw new ParseException(current,NonTerminal.Atom,Arrays.asList(
                    LexicalUnit.TIMES, LexicalUnit.DIVIDE, LexicalUnit.PLUS, LexicalUnit.MINUS, LexicalUnit.RPAREN, LexicalUnit.EQUAL, LexicalUnit.SMALEQ, LexicalUnit.SMALLER, LexicalUnit.SEMI, LexicalUnit.AND, LexicalUnit.OR, LexicalUnit.RSQUARE
                ));
        }
    }
    /**
     * Treats a &lt;Atom&gt; at the top of the stack.
     * 
     * @return a ParseTree with a &lt;Atom&gt; non-terminal at the root.
     * @throws IOException in case the lexing fails (syntax error).
     * @throws ParseException in case the parsing fails (syntax error).
     */
    private ParseTree deriveAtom() throws IOException, ParseException{
        switch (current.getType()) {
            case MINUS:
                ruleOutput(18, "<Atom>", " - <Atom>");
                return new ParseTree(NonTerminal.Atom, Arrays.asList(
                    match(LexicalUnit.MINUS),
                    deriveAtom()
                ));
            case NUMBER:
                ruleOutput(19, "<Atom>", " [Number]");
                return new ParseTree(NonTerminal.Atom, Arrays.asList(
                    match(LexicalUnit.NUMBER)
                ));
            case VARNAME:
                ruleOutput(20, "<Atom>", " [VarName]");
                return new ParseTree(NonTerminal.Atom, Arrays.asList(
                    match(LexicalUnit.VARNAME)
                ));
            case LPAREN:
                ruleOutput(21, "<Atom>", " ( <ExprArith> )");
                return new ParseTree(NonTerminal.Atom, Arrays.asList(
                    match(LexicalUnit.LPAREN),
                    deriveExprArith(),
                    match(LexicalUnit.RPAREN)
                ));
            default:
                throw new ParseException(current,NonTerminal.If,Arrays.asList(
                    LexicalUnit.MINUS, LexicalUnit.NUMBER, LexicalUnit.VARNAME, LexicalUnit.LPAREN
                ));
        }
    }
    /**
     * Treats a &lt;If&gt; at the top of the stack.
     * 
     * @return a ParseTree with a &lt;If&gt; non-terminal at the root.
     * @throws IOException in case the lexing fails (syntax error).
     * @throws ParseException in case the parsing fails (syntax error).
     */
    private ParseTree deriveIf() throws IOException, ParseException{
        switch (current.getType()) {
            case IF:
                ruleOutput(22, "<If>", " If ( <Cond> ) { <Code> }");
                return new ParseTree(NonTerminal.If, Arrays.asList(
                    match(LexicalUnit.IF),
                    match(LexicalUnit.LPAREN),
                    deriveCond(),
                    match(LexicalUnit.RPAREN),
                    match(LexicalUnit.LBRACK),
                    deriveCode(),
                    match(LexicalUnit.RBRACK)
                ));
            default:
                throw new ParseException(current,NonTerminal.Cond,Arrays.asList(
                    LexicalUnit.IF
                ));
        }
    }
    /**
     * Treats a &lt;Cond&gt; at the top of the stack.
     * 
     * @return a ParseTree with a &lt;Cond&gt; non-terminal at the root.
     * @throws IOException in case the lexing fails (syntax error).
     * @throws ParseException in case the parsing fails (syntax error).
     */
    private ParseTree deriveCond() throws IOException, ParseException{
        switch (current.getType()) {
            case TRUE:
            case FALSE:
            case LSQUARE:
            case NEGATION:
            case MINUS:
            case NUMBER:
            case VARNAME:
            case LPAREN:
                ruleOutput(23, "<Cond>", " <And> <Cond'>");
                return new ParseTree(NonTerminal.Cond, Arrays.asList(
                    deriveAnd(),
                    deriveCondPrime()
                ));
            default:
                throw new ParseException(current,NonTerminal.CondPrime,Arrays.asList(
                    LexicalUnit.TRUE, LexicalUnit.FALSE, LexicalUnit.LSQUARE, LexicalUnit.NEGATION, LexicalUnit.MINUS, LexicalUnit.NUMBER, LexicalUnit.VARNAME, LexicalUnit.LPAREN
                ));
        }
    }
    /**
     * Treats a &lt;Cond'&gt; at the top of the stack.
     * 
     * @return a ParseTree with a &lt;Cond'&gt; non-terminal at the root.
     * @throws IOException in case the lexing fails (syntax error).
     * @throws ParseException in case the parsing fails (syntax error).
     */
    private ParseTree deriveCondPrime() throws IOException, ParseException{
        switch (current.getType()) {
            case OR:
                ruleOutput(24, "<Cond'>", " || <And> <Cond'>");
                return new ParseTree(NonTerminal.CondPrime, Arrays.asList(
                    match(LexicalUnit.OR),
                    deriveAnd(),
                    deriveCondPrime()
                ));
            case RPAREN:
            case RSQUARE:
                ruleOutput(25, "<Cond'>", " ɛ");
                return new ParseTree(NonTerminal.CondPrime, Arrays.asList(
                    new ParseTree(LexicalUnit.EPSILON)
                ));
            default:
                throw new ParseException(current,NonTerminal.And,Arrays.asList(
                    LexicalUnit.OR, LexicalUnit.RPAREN, LexicalUnit.RSQUARE
                ));
        }
    }
    /**
     * Treats a &lt;And&gt; at the top of the stack.
     * 
     * @return a ParseTree with a &lt;And&gt; non-terminal at the root.
     * @throws IOException in case the lexing fails (syntax error).
     * @throws ParseException in case the parsing fails (syntax error).
     */
    private ParseTree deriveAnd() throws IOException, ParseException{
        switch (current.getType()) {
            case TRUE:
            case FALSE:
            case LSQUARE:
            case NEGATION:
            case MINUS:
            case NUMBER:
            case VARNAME:
            case LPAREN:
                ruleOutput(26, "<And>", " <AtomCond> <And'>");
                return new ParseTree(NonTerminal.And, Arrays.asList(
                    deriveAtomCond(),
                    deriveAndPrime()
                ));
            default:
                throw new ParseException(current,NonTerminal.AndPrime,Arrays.asList(
                    LexicalUnit.TRUE, LexicalUnit.FALSE, LexicalUnit.LSQUARE, LexicalUnit.NEGATION, LexicalUnit.MINUS, LexicalUnit.NUMBER, LexicalUnit.VARNAME, LexicalUnit.LPAREN
                ));
        }
    }
    /**
     * Treats a &lt;And'&gt; at the top of the stack.
     * 
     * @return a ParseTree with a &lt;And'&gt; non-terminal at the root.
     * @throws IOException in case the lexing fails (syntax error).
     * @throws ParseException in case the parsing fails (syntax error).
     */
    private ParseTree deriveAndPrime() throws IOException, ParseException{
        switch (current.getType()) {
            case AND:
                ruleOutput(27, "<And'>", " && <AtomCond> <And'>");
                return new ParseTree(NonTerminal.AndPrime, Arrays.asList(
                    match(LexicalUnit.AND),
                    deriveAtomCond(),
                    deriveAndPrime()
                ));
            case OR:
            case RPAREN:
            case RSQUARE:
                ruleOutput(28, "<And'>", " ɛ");
                return new ParseTree(NonTerminal.AndPrime, Arrays.asList(
                    new ParseTree(LexicalUnit.EPSILON)
                ));
            default:
                throw new ParseException(current,NonTerminal.AtomCond,Arrays.asList(
                    LexicalUnit.AND, LexicalUnit.OR, LexicalUnit.RPAREN, LexicalUnit.RSQUARE
                ));
        }
    }
    /**
     * Treats a &lt;AtomCond&gt; at the top of the stack.
     * 
     * @return a ParseTree with a &lt;AtomCond&gt; non-terminal at the root.
     * @throws IOException in case the lexing fails (syntax error).
     * @throws ParseException in case the parsing fails (syntax error).
     */
    private ParseTree deriveAtomCond() throws IOException, ParseException{
        switch (current.getType()) {
            case TRUE:
                ruleOutput(29, "<AtomCond>", " TRUE");
                return new ParseTree(NonTerminal.AtomCond, Arrays.asList(
                    match(LexicalUnit.TRUE)
                ));
            case FALSE:
                ruleOutput(30, "<AtomCond>", " FALSE");
                return new ParseTree(NonTerminal.AtomCond, Arrays.asList(
                    match(LexicalUnit.FALSE)
                ));
            case LSQUARE:
                ruleOutput(31, "<AtomCond>", " [ <Cond> ]");
                return new ParseTree(NonTerminal.AtomCond, Arrays.asList(
                    match(LexicalUnit.LSQUARE),
                    deriveCond(),
                    match(LexicalUnit.RSQUARE)
                ));
            case NEGATION:
                ruleOutput(32, "<AtomCond>", " ! <AtomCond>");
                return new ParseTree(NonTerminal.AtomCond, Arrays.asList(
                    match(LexicalUnit.NEGATION),
                    deriveAtomCond()
                ));
            case MINUS:
            case NUMBER:
            case VARNAME:
            case LPAREN:
                ruleOutput(33, "<AtomCond>", " <ExprArith> <Comp> <ExprArith>");
                return new ParseTree(NonTerminal.AtomCond, Arrays.asList(
                    deriveExprArith(),
                    deriveComp(),
                    deriveExprArith()
                ));
            default:
                throw new ParseException(current,NonTerminal.Comp,Arrays.asList(
                    LexicalUnit.TRUE, LexicalUnit.FALSE, LexicalUnit.LSQUARE, LexicalUnit.NEGATION, LexicalUnit.MINUS, LexicalUnit.NUMBER, LexicalUnit.VARNAME, LexicalUnit.LPAREN
                ));
        }
    }
    /**
     * Treats a &lt;Comp&gt; at the top of the stack.
     * 
     * @return a ParseTree with a &lt;Comp&gt; non-terminal at the root.
     * @throws IOException in case the lexing fails (syntax error).
     * @throws ParseException in case the parsing fails (syntax error).
     */
    private ParseTree deriveComp() throws IOException, ParseException{
        switch (current.getType()) {
            case EQUAL:
                ruleOutput(34, "<Comp>", " ==");
                return new ParseTree(NonTerminal.Comp, Arrays.asList(
                    match(LexicalUnit.EQUAL)
                ));
            case SMALEQ:
                ruleOutput(35, "<Comp>", " <=");
                return new ParseTree(NonTerminal.Comp, Arrays.asList(
                    match(LexicalUnit.SMALEQ)
                ));
            case SMALLER:
                ruleOutput(36, "<Comp>", " <");
                return new ParseTree(NonTerminal.Comp, Arrays.asList(
                    match(LexicalUnit.SMALLER)
                ));
            default:
                throw new ParseException(current,NonTerminal.Loop,Arrays.asList(
                    LexicalUnit.EQUAL, LexicalUnit.SMALEQ, LexicalUnit.SMALLER
                ));
        }
    }
    /**
     * Treats a &lt;Loop&gt; at the top of the stack.
     * 
     * @return a ParseTree with a &lt;Loop&gt; non-terminal at the root.
     * @throws IOException in case the lexing fails (syntax error).
     * @throws ParseException in case the parsing fails (syntax error).
     */
    private ParseTree deriveLoop() throws IOException, ParseException{
        switch (current.getType()) {
            case LOOP:
                ruleOutput(37, "<Loop>", " LOOP ( <Cond> ) { <Code> }");
                return new ParseTree(NonTerminal.Loop, Arrays.asList(
                    match(LexicalUnit.LOOP),
                    match(LexicalUnit.LPAREN),
                    deriveCond(),
                    match(LexicalUnit.RPAREN),
                    match(LexicalUnit.LBRACK),
                    deriveCode(),
                    match(LexicalUnit.RBRACK)
                ));
            default:
                throw new ParseException(current,NonTerminal.Loop, Arrays.asList(
                    LexicalUnit.LOOP
                ));
        }
    }
/*
    private ParseTree nonterminal() throws IOException, ParseException{
        return new ParseTree(NonTerminal.TODO); // TODO
    }
*/
}
