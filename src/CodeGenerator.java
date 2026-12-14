import java.util.HashSet;
import java.util.Set;

/**
 * Generates LLVM IR code directly from the {@link ParseTree} of a Sel program.
 *
 * There is one method per non-terminal, like in the {@link Parser}: each method reads a node of the
 * parse tree, writes the corresponding LLVM instructions and returns the register (or constant) that
 * holds the result.
 *
 * <ul>
 *   <li>Each Sel variable is stored in memory: one <code>alloca i32</code> per variable, named
 *       <code>%var_NAME</code>, written at the beginning of <code>@main</code> and initialised to 0.</li>
 *   <li>Arithmetic expressions are computed on <code>i32</code>, conditions on <code>i1</code>.</li>
 *   <li>Temporary registers are named <code>%tN</code> and labels <code>kind_N</code>, with N a counter,
 *       so that every name is unique.</li>
 *   <li>The rules X' (ExprArith', Prod', Cond', And') receive the result of the left part as an argument,
 *       so that the operators are left associative: a - b - c is computed as (a - b) - c.</li>
 *   <li><code>&amp;&amp;</code> and <code>||</code> are lazy (short-circuit evaluation), like in C/Java.</li>
 *   <li>Printing and reading use <code>printf</code> and <code>scanf</code> from the C library.</li>
 * </ul>
 */
public class CodeGenerator {

    /** The alloca/store instructions of the variables, put at the beginning of @main. */
    private final StringBuilder allocas = new StringBuilder();
    /** The generated code of the body of @main. */
    private final StringBuilder code = new StringBuilder();
    /** The Sel variables that already have a memory location. */
    private final Set<String> variables = new HashSet<>();
    /** Counter for the temporary registers %tN. */
    private int tmpCounter = 0;
    /** Counter for the labels. */
    private int labelCounter = 0;
    /**
     * Label of the basic block being written. Needed for the phi instructions of &amp;&amp; and ||, which
     * must know from which block the control comes.
     */
    private String currentBlock = "entry";

    /** Creates a code generator. */
    public CodeGenerator() {
    }

    /**
     * Generates the complete LLVM module for a program.
     *
     * @param tree the parse tree, rooted in &lt;S&gt;.
     * @return the LLVM IR code, accepted by llvm-as.
     */
    public String generate(ParseTree tree) {
        // <S> -> Main ( ) { <Code> } : only <Code> (child 4) produces code
        code(tree.child(4));

        return "@.fmt_print = private unnamed_addr constant [4 x i8] c\"%d\\0A\\00\"\n"
             + "@.fmt_read = private unnamed_addr constant [3 x i8] c\"%d\\00\"\n\n"
             + "declare i32 @printf(ptr, ...)\n"
             + "declare i32 @scanf(ptr, ...)\n\n"
             + "define i32 @main() {\n"
             + "entry:\n"
             + allocas
             + code
             + "  ret i32 0\n"
             + "}\n";
    }

    /* ------------------------------------------------------------------ */
    /* Helpers                                                             */
    /* ------------------------------------------------------------------ */

    /**
     * Returns the LLVM pointer to the memory location of a Sel variable. The first time a variable is
     * seen, its alloca (and its initialisation to 0) is added at the beginning of @main.
     *
     * @param leaf a [VarName] leaf.
     * @return the LLVM pointer name, e.g. %var_a.
     */
    private String var(ParseTree leaf) {
        String name = "%var_" + leaf.getLabel().getValue();
        if (variables.add(name)) {
            allocas.append("  ").append(name).append(" = alloca i32\n");
            allocas.append("  store i32 0, ptr ").append(name).append('\n');
        }
        return name;
    }

    /** @return a fresh temporary register name. */
    private String newTmp() {
        return "%t" + (++tmpCounter);
    }

    /**
     * Writes one instruction.
     *
     * @param instruction the instruction (without indentation).
     */
    private void emit(String instruction) {
        code.append("  ").append(instruction).append('\n');
    }

    /**
     * Starts a new basic block.
     *
     * @param label the label of the block.
     */
    private void label(String label) {
        code.append(label).append(":\n");
        currentBlock = label;
    }

    /**
     * Tells whether a X' node is the rule X' -&gt; ε.
     *
     * @param t a node.
     * @return true iff its only child is ε.
     */
    private static boolean isEpsilon(ParseTree t) {
        return t.child(0).is(LexicalUnit.EPSILON);
    }

    /* ------------------------------------------------------------------ */
    /* Instructions                                                        */
    /* ------------------------------------------------------------------ */

    /**
     * &lt;Code&gt; -&gt; &lt;Instruction&gt; &lt;Code&gt; | ε
     *
     * @param t a &lt;Code&gt; node.
     */
    private void code(ParseTree t) {
        while (!isEpsilon(t)) {
            instruction(t.child(0));
            t = t.child(1);
        }
    }

    /**
     * &lt;Instruction&gt; -&gt; &lt;Assign&gt; ; | &lt;Loop&gt; | &lt;If&gt; | @ [VarName] ; | IN [VarName] ;
     *
     * @param t an &lt;Instruction&gt; node.
     */
    private void instruction(ParseTree t) {
        ParseTree first = t.child(0);
        if (first.is(NonTerminal.Assign)) {
            assign(first);
        } else if (first.is(NonTerminal.If)) {
            ifInstr(first);
        } else if (first.is(NonTerminal.Loop)) {
            loop(first);
        } else if (first.is(LexicalUnit.AROBASE)) {
            // @ [VarName] ;
            String value = newTmp();
            emit(value + " = load i32, ptr " + var(t.child(1)));
            emit(newTmp() + " = call i32 (ptr, ...) @printf(ptr @.fmt_print, i32 " + value + ")");
        } else if (first.is(LexicalUnit.IN)) {
            // IN [VarName] ;
            emit(newTmp() + " = call i32 (ptr, ...) @scanf(ptr @.fmt_read, ptr " + var(t.child(1)) + ")");
        }
    }

    /**
     * &lt;Assign&gt; -&gt; [VarName] := &lt;ExprArith&gt;
     *
     * @param t an &lt;Assign&gt; node.
     */
    private void assign(ParseTree t) {
        String value = exprArith(t.child(2));
        emit("store i32 " + value + ", ptr " + var(t.child(0)));
    }

    /**
     * &lt;If&gt; -&gt; If ( &lt;Cond&gt; ) { &lt;Code&gt; }
     *
     * @param t an &lt;If&gt; node.
     */
    private void ifInstr(ParseTree t) {
        int n = ++labelCounter;
        String cond = cond(t.child(2));
        emit("br i1 " + cond + ", label %if_then_" + n + ", label %if_end_" + n);
        label("if_then_" + n);
        code(t.child(5));
        emit("br label %if_end_" + n);
        label("if_end_" + n);
    }

    /**
     * &lt;Loop&gt; -&gt; LOOP ( &lt;Cond&gt; ) { &lt;Code&gt; }
     *
     * @param t a &lt;Loop&gt; node.
     */
    private void loop(ParseTree t) {
        int n = ++labelCounter;
        emit("br label %loop_cond_" + n);
        label("loop_cond_" + n);
        String cond = cond(t.child(2));
        emit("br i1 " + cond + ", label %loop_body_" + n + ", label %loop_end_" + n);
        label("loop_body_" + n);
        code(t.child(5));
        emit("br label %loop_cond_" + n);
        label("loop_end_" + n);
    }

    /* ------------------------------------------------------------------ */
    /* Arithmetic expressions (result: an i32 register or constant)        */
    /* ------------------------------------------------------------------ */

    /**
     * &lt;ExprArith&gt; -&gt; &lt;Prod&gt; &lt;ExprArith'&gt;
     *
     * @param t an &lt;ExprArith&gt; node.
     * @return the i32 operand holding the value.
     */
    private String exprArith(ParseTree t) {
        return exprArithPrime(t.child(1), prod(t.child(0)));
    }

    /**
     * &lt;ExprArith'&gt; -&gt; + &lt;Prod&gt; &lt;ExprArith'&gt; | - &lt;Prod&gt; &lt;ExprArith'&gt; | ε
     *
     * @param t    an &lt;ExprArith'&gt; node.
     * @param left the value computed on the left of the operator.
     * @return the i32 operand holding the value.
     */
    private String exprArithPrime(ParseTree t, String left) {
        if (isEpsilon(t)) {
            return left;
        }
        String op = t.child(0).is(LexicalUnit.PLUS) ? "add" : "sub";
        String right = prod(t.child(1));
        String result = newTmp();
        emit(result + " = " + op + " i32 " + left + ", " + right);
        return exprArithPrime(t.child(2), result); // left associativity
    }

    /**
     * &lt;Prod&gt; -&gt; &lt;Atom&gt; &lt;Prod'&gt;
     *
     * @param t a &lt;Prod&gt; node.
     * @return the i32 operand holding the value.
     */
    private String prod(ParseTree t) {
        return prodPrime(t.child(1), atom(t.child(0)));
    }

    /**
     * &lt;Prod'&gt; -&gt; * &lt;Atom&gt; &lt;Prod'&gt; | / &lt;Atom&gt; &lt;Prod'&gt; | ε
     *
     * @param t    a &lt;Prod'&gt; node.
     * @param left the value computed on the left of the operator.
     * @return the i32 operand holding the value.
     */
    private String prodPrime(ParseTree t, String left) {
        if (isEpsilon(t)) {
            return left;
        }
        String op = t.child(0).is(LexicalUnit.TIMES) ? "mul" : "sdiv";
        String right = atom(t.child(1));
        String result = newTmp();
        emit(result + " = " + op + " i32 " + left + ", " + right);
        return prodPrime(t.child(2), result); // left associativity
    }

    /**
     * &lt;Atom&gt; -&gt; - &lt;Atom&gt; | [Number] | [VarName] | ( &lt;ExprArith&gt; )
     *
     * @param t an &lt;Atom&gt; node.
     * @return the i32 operand holding the value.
     */
    private String atom(ParseTree t) {
        ParseTree first = t.child(0);
        if (first.is(LexicalUnit.NUMBER)) {
            return first.getLabel().getValue().toString();
        } else if (first.is(LexicalUnit.VARNAME)) {
            String result = newTmp();
            emit(result + " = load i32, ptr " + var(first));
            return result;
        } else if (first.is(LexicalUnit.MINUS)) {
            String value = atom(t.child(1));
            String result = newTmp();
            emit(result + " = sub i32 0, " + value);
            return result;
        } else {
            // ( <ExprArith> )
            return exprArith(t.child(1));
        }
    }

    /* ------------------------------------------------------------------ */
    /* Conditions (result: an i1 register or constant)                     */
    /* ------------------------------------------------------------------ */

    /**
     * &lt;Cond&gt; -&gt; &lt;And&gt; &lt;Cond'&gt;
     *
     * @param t a &lt;Cond&gt; node.
     * @return the i1 operand holding the value.
     */
    private String cond(ParseTree t) {
        return condPrime(t.child(1), and(t.child(0)));
    }

    /**
     * &lt;Cond'&gt; -&gt; || &lt;And&gt; &lt;Cond'&gt; | ε
     * <p>
     * Lazy: if the left part is true, the right part is not computed.
     * <pre>
     *   br i1 left, label %end, label %rhs
     * rhs:
     *   right = ...
     *   br label %end
     * end:
     *   result = phi i1 [ true, %leftBlock ], [ right, %rightBlock ]
     * </pre>
     *
     * @param t    a &lt;Cond'&gt; node.
     * @param left the value computed on the left of the operator.
     * @return the i1 operand holding the value.
     */
    private String condPrime(ParseTree t, String left) {
        if (isEpsilon(t)) {
            return left;
        }
        int n = ++labelCounter;
        String leftBlock = currentBlock;
        emit("br i1 " + left + ", label %or_end_" + n + ", label %or_rhs_" + n);
        label("or_rhs_" + n);
        String right = and(t.child(1));
        String rightBlock = currentBlock;
        emit("br label %or_end_" + n);
        label("or_end_" + n);
        String result = newTmp();
        emit(result + " = phi i1 [ true, %" + leftBlock + " ], [ " + right + ", %" + rightBlock + " ]");
        return condPrime(t.child(2), result); // left associativity
    }

    /**
     * &lt;And&gt; -&gt; &lt;AtomCond&gt; &lt;And'&gt;
     *
     * @param t an &lt;And&gt; node.
     * @return the i1 operand holding the value.
     */
    private String and(ParseTree t) {
        return andPrime(t.child(1), atomCond(t.child(0)));
    }

    /**
     * &lt;And'&gt; -&gt; &amp;&amp; &lt;AtomCond&gt; &lt;And'&gt; | ε
     * <p>
     * Lazy: if the left part is false, the right part is not computed (same scheme as condPrime).
     *
     * @param t    an &lt;And'&gt; node.
     * @param left the value computed on the left of the operator.
     * @return the i1 operand holding the value.
     */
    private String andPrime(ParseTree t, String left) {
        if (isEpsilon(t)) {
            return left;
        }
        int n = ++labelCounter;
        String leftBlock = currentBlock;
        emit("br i1 " + left + ", label %and_rhs_" + n + ", label %and_end_" + n);
        label("and_rhs_" + n);
        String right = atomCond(t.child(1));
        String rightBlock = currentBlock;
        emit("br label %and_end_" + n);
        label("and_end_" + n);
        String result = newTmp();
        emit(result + " = phi i1 [ false, %" + leftBlock + " ], [ " + right + ", %" + rightBlock + " ]");
        return andPrime(t.child(2), result); // left associativity
    }

    /**
     * &lt;AtomCond&gt; -&gt; TRUE | FALSE | [ &lt;Cond&gt; ] | ! &lt;AtomCond&gt; | &lt;ExprArith&gt; &lt;Comp&gt; &lt;ExprArith&gt;
     *
     * @param t an &lt;AtomCond&gt; node.
     * @return the i1 operand holding the value.
     */
    private String atomCond(ParseTree t) {
        ParseTree first = t.child(0);
        if (first.is(LexicalUnit.TRUE)) {
            return "true";
        } else if (first.is(LexicalUnit.FALSE)) {
            return "false";
        } else if (first.is(LexicalUnit.LSQUARE)) {
            // [ <Cond> ]
            return cond(t.child(1));
        } else if (first.is(LexicalUnit.NEGATION)) {
            String value = atomCond(t.child(1));
            String result = newTmp();
            emit(result + " = xor i1 " + value + ", true");
            return result;
        } else {
            // <ExprArith> <Comp> <ExprArith>, with <Comp> -> == | <= | <
            String left = exprArith(t.child(0));
            String right = exprArith(t.child(2));
            ParseTree comp = t.child(1).child(0);
            String predicate = comp.is(LexicalUnit.EQUAL) ? "eq"
                             : comp.is(LexicalUnit.SMALEQ) ? "sle"
                             : "slt";
            String result = newTmp();
            emit(result + " = icmp " + predicate + " i32 " + left + ", " + right);
            return result;
        }
    }
}
