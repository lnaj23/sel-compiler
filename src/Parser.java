import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

public class Parser {

    // true for LLVM >= 15 (opaque pointers)
    private static final boolean OPAQUE = false;

    private final LexicalAnalyzer scanner;
    private Symbol current;

    private final StringBuilder body = new StringBuilder();
    private final StringBuilder allocas = new StringBuilder();
    private final Set<String> vars = new HashSet<>();
    private int tmp = 0;
    private int lbl = 0;

    public Parser(LexicalAnalyzer scanner) {
        this.scanner = scanner;
        advance();
    }

    private void advance() {
        try {
            current = scanner.nextToken();
        } catch (IOException e) {
            throw new RuntimeException("Scanner error: " + e.getMessage());
        }
    }

    private LexicalUnit current() {
        return current.getType();
    }

        private String match(LexicalUnit expected) {
        if (current() != expected) {
            throw new RuntimeException(
                "Syntax error at line " + current.getLine()
                + ": expected " + expected + " but got " + current());
        }
        String val = String.valueOf(current.getValue());
        advance();
        return val;
    }

    private RuntimeException unexpected() {
        return new RuntimeException(
            "Syntax error at line " + current.getLine()
            + ": unexpected token '" + current.getValue() + "'");
    }

    private String newReg() { return "%" + (++tmp); }

    private void emit(String s) { body.append("  ").append(s).append("\n"); }

    private void label(String l) { body.append(l).append(":\n"); }

    private void declare(String v) {
        if (vars.add(v)) allocas.append("  %").append(v).append(" = alloca i32\n");
    }

    private String intPtr() { return OPAQUE ? "ptr" : "i32*"; }

    private String fmtArg(String name, int len) {
        if (OPAQUE) return "ptr @" + name;
        return "i8* getelementptr inbounds ([" + len + " x i8], [" + len + " x i8]* @" + name + ", i32 0, i32 0)";
    }

    private String header() {
        String p = OPAQUE ? "ptr" : "i8*";
        return "declare i32 @printf(" + p + ", ...)\n"
             + "declare i32 @scanf(" + p + ", ...)\n"
             + "@.fmtP = private constant [4 x i8] c\"%d\\0A\\00\"\n"
             + "@.fmtS = private constant [3 x i8] c\"%d\\00\"\n\n";
    }

        // returns the full LLVM IR
    public String parse() {
        parseS();
        if (current() != LexicalUnit.EOS) {
            throw new RuntimeException("Syntax error: unexpected token '" + current.getValue() + "'");
        }
        return header()
             + "define i32 @main() {\n"
             + "entry:\n"
             + allocas
             + body
             + "  ret i32 0\n"
             + "}\n";
    }

    private void parseS() {
        match(LexicalUnit.MAIN);
        match(LexicalUnit.LPAREN);
        match(LexicalUnit.RPAREN);
        match(LexicalUnit.LBRACK);
        parseCode();
        match(LexicalUnit.RBRACK);
    }

    private void parseCode() {
        switch (current()) {
            case VARNAME:
            case IF:
            case LOOP:
            case AROBASE:
            case IN:
                parseInstruction();
                parseCode();
                break;
            default:
                break;
        }
    }

    private void parseInstruction() {
        switch (current()) {
            case VARNAME:
                parseAssign();
                match(LexicalUnit.SEMI);
                break;
            case IF:
                parseIf();
                break;
            case LOOP:
                parseLoop();
                break;
            case AROBASE: {
                match(LexicalUnit.AROBASE);
                String v = match(LexicalUnit.VARNAME);
                match(LexicalUnit.SEMI);
                declare(v);
                String r = newReg();
                emit(r + " = load i32, " + intPtr() + " %" + v);
                String c = newReg();
                emit(c + " = call i32 (" + (OPAQUE ? "ptr" : "i8*") + ", ...) @printf("
                     + fmtArg(".fmtP", 4) + ", i32 " + r + ")");
                break;
            }
            case IN: {
                match(LexicalUnit.IN);
                String v = match(LexicalUnit.VARNAME);
                match(LexicalUnit.SEMI);
                declare(v);
                String c = newReg();
                emit(c + " = call i32 (" + (OPAQUE ? "ptr" : "i8*") + ", ...) @scanf("
                     + fmtArg(".fmtS", 3) + ", " + intPtr() + " %" + v + ")");
                break;
            }
            default:
                throw unexpected();
        }
    }

    private void parseAssign() {
        String v = match(LexicalUnit.VARNAME);
        match(LexicalUnit.ASSIGN);
        String val = parseExprArith();
        declare(v);
        emit("store i32 " + val + ", " + intPtr() + " %" + v);
    }

    private void parseIf() {
        int id = ++lbl;
        match(LexicalUnit.IF);
        match(LexicalUnit.LPAREN);
        String c = parseCond();
        match(LexicalUnit.RPAREN);
        match(LexicalUnit.LBRACK);
        emit("br i1 " + c + ", label %if.then" + id + ", label %if.end" + id);
        label("if.then" + id);
        parseCode();
        match(LexicalUnit.RBRACK);
        emit("br label %if.end" + id);
        label("if.end" + id);
    }

    private void parseLoop() {
        int id = ++lbl;
        match(LexicalUnit.LOOP);
        match(LexicalUnit.LPAREN);
        emit("br label %loop.cond" + id);
        label("loop.cond" + id);
        String c = parseCond();
        match(LexicalUnit.RPAREN);
        match(LexicalUnit.LBRACK);
        emit("br i1 " + c + ", label %loop.body" + id + ", label %loop.end" + id);
        label("loop.body" + id);
        parseCode();
        match(LexicalUnit.RBRACK);
        emit("br label %loop.cond" + id);
        label("loop.end" + id);
    }

    private String parseExprArith() {
        String left = parseTerm();
        return parseExprArithP(left);
    }

    private String parseExprArithP(String left) {
        String op;
        switch (current()) {
            case PLUS:  match(LexicalUnit.PLUS);  op = "add"; break;
            case MINUS: match(LexicalUnit.MINUS); op = "sub"; break;
            default: return left;
        }
        String right = parseTerm();
        String r = newReg();
        emit(r + " = " + op + " i32 " + left + ", " + right);
        return parseExprArithP(r);
    }

    private String parseTerm() {
        String left = parseFactor();
        return parseTermP(left);
    }

    private String parseTermP(String left) {
        String op;
        switch (current()) {
            case TIMES:  match(LexicalUnit.TIMES);  op = "mul";  break;
            case DIVIDE: match(LexicalUnit.DIVIDE); op = "sdiv"; break;
            default: return left;
        }
        String right = parseFactor();
        String r = newReg();
        emit(r + " = " + op + " i32 " + left + ", " + right);
        return parseTermP(r);
    }

    private String parseFactor() {
        switch (current()) {
            case VARNAME: {
                String v = match(LexicalUnit.VARNAME);
                declare(v);
                String r = newReg();
                emit(r + " = load i32, " + intPtr() + " %" + v);
                return r;
            }
            case NUMBER:
                return match(LexicalUnit.NUMBER);
            case LPAREN: {
                match(LexicalUnit.LPAREN);
                String e = parseExprArith();
                match(LexicalUnit.RPAREN);
                return e;
            }
            case MINUS: {
                match(LexicalUnit.MINUS);
                String f = parseFactor();
                String r = newReg();
                emit(r + " = sub i32 0, " + f);
                return r;
            }
            default:
                throw unexpected();
        }
    }

    private String parseCond() {
        String left = parseCondAnd();
        return parseCondP(left);
    }

    private String parseCondP(String left) {
        if (current() != LexicalUnit.OR) return left;
        match(LexicalUnit.OR);
        String right = parseCondAnd();
        String r = newReg();
        emit(r + " = or i1 " + left + ", " + right);
        return parseCondP(r);
    }

    private String parseCondAnd() {
        String left = parseCondAtom();
        return parseCondAndP(left);
    }

    private String parseCondAndP(String left) {
        if (current() != LexicalUnit.AND) return left;
        match(LexicalUnit.AND);
        String right = parseCondAtom();
        String r = newReg();
        emit(r + " = and i1 " + left + ", " + right);
        return parseCondAndP(r);
    }

    private String parseCondAtom() {
        switch (current()) {
            case FALSE:
                match(LexicalUnit.FALSE);
                return "0";
            case TRUE:
                match(LexicalUnit.TRUE);
                return "1";
            case LSQUARE: {
                match(LexicalUnit.LSQUARE);
                String c = parseCond();
                match(LexicalUnit.RSQUARE);
                return c;
            }
            case NEGATION: {
                match(LexicalUnit.NEGATION);
                String c = parseCondAtom();
                String r = newReg();
                emit(r + " = xor i1 " + c + ", 1");
                return r;
            }
            case VARNAME:
            case NUMBER:
            case MINUS:
            case LPAREN: {
                String a = parseExprArith();
                String pred = parseComp();
                String b = parseExprArith();
                String r = newReg();
                emit(r + " = icmp " + pred + " i32 " + a + ", " + b);
                return r;
            }
            default:
                throw unexpected();
        }
    }

    private String parseComp() {
        switch (current()) {
            case EQUAL:   match(LexicalUnit.EQUAL);   return "eq";
            case SMALEQ:  match(LexicalUnit.SMALEQ);  return "sle";
            case SMALLER: match(LexicalUnit.SMALLER); return "slt";
            default:
                throw unexpected();
        }
    }
}
