import java.util.List;
import java.util.Set;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.io.IOException;

public class CodeGenerator {
    // private ParseTree tree;

    // public CodeGenerator(ParseTree parse){
    //     this.tree= parse;
    // }

    private final StringBuilder out = new StringBuilder();
    private int regCount = 0;
    private int labelCount =0;
    private final Set<String> vars = new LinkedHashSet<>();


    private static final String HEADER = """
    ;;
    @.strR = private unnamed_addr constant [3 x i8] c"%d\\00", align 1
    @.strP = private unnamed_addr constant [4 x i8] c"%d\\0A\\00", align 1

    declare i32 @scanf(i8*, ...)
    declare i32 @printf(i8*, ...)

    define i32 @readInt() {
      %1 = alloca i32, align 4
      %2 = call i32 (i8*, ...) @scanf(i8* getelementptr inbounds ([3 x i8], [3 x i8]* @.strR, i32 0, i32 0), i32* %1)
      %3 = load i32, i32* %1, align 4
      ret i32 %3
    }

    define void @println(i32 %x) {
      %1 = call i32 (i8*, ...) @printf(i8* getelementptr inbounds ([4 x i8], [4 x i8]* @.strP, i32 0, i32 0), i32 %x)
      ret void
    }

    """
    ;;

    public CodeGenerator(){

    }
    private String var(String name){
        return "%v_" + name;
    }

    private String newReg(){
        regCount += 1;
        return "%t" + regCount;
    }
    private int newLabId(){
        labelCount +=1;
        return labelCount;
    }
    private void collectVars(ParseTree tree){
        Symbol symbol = tree.getSymbol();
        if(symbol.isTerminal() && symbol.getType() == LexicalUnit.VARNAME){
            vars.add(symbol.getValue().toString());
        }
        for(int i=0 ; i< tree.getChildren().size(); i++){
            collectVars(tree.getChildren().get(i));
        }


    }


    /**

     * [1]  <Program>     → Main ( ) { <Code> }

     */    

    public String generate(ParseTree tree ){
        out.append(HEADER);

        out.append("define i32 @main() {\n");
        out.append("entry:\n");
        collectVars(tree);
        for(String v : vars){
            out.append(var(v)+"= alloca i32 \n");
            out.append("store i32 0 , i32*"+ var(v)+" \n");
        }



        ParseTree nodecode = tree.getChildren().get(4); // [Main, (, ), {, <Code> , }] where <Code> est un arbre avec aussi des enfants
        genCode(nodecode);

        out.append(" ret i32 0\n");
        out.append(" }\n");
        

        return out.toString();

    }
    /**
     * [2]  <Code>        → <Instruction> <Code>
     * [3]                → ε
   */
    private void genCode(ParseTree nodecode){
        List<ParseTree> chdn_code = nodecode.getChildren();
        
        if(chdn_code.isEmpty()){  // ε-case
            return;
        }
        
        genInstru(chdn_code.get(0)); // INSTRUCTIONS
        genCode(chdn_code.get(1));  // CODE
    }

    /**
     * [4]  <Instruction> → <Assign> ;
     * [5]                → <Loop>
     * [6]                → <If>
     * [7]                → @ [VarName] ;
     * [8]                → IN [VarName] ;

     */    

    private void genInstru(ParseTree nodeinstru){

        List<ParseTree> chdn_instru = nodeinstru.getChildren();
        ParseTree first = chdn_instru.get(0);
        if(first.getSymbol().isNonTerminal()){ 
            switch( first.getChildren().get(0).getSymbol().getType()){
                case VARNAME:
                    ParseTree nodeAssign = first;
                    genAssign(nodeAssign);
                    break;

                case LOOP:
                    ParseTree nodeLoop = first;
                    genLoop(nodeLoop);

                break;
                case IF:
                    ParseTree nodeIf = first;
                    genIf(nodeIf);

                break;
                default: 
                    throw new RuntimeException("Unexpected :" + first.getSymbol().getValue());
            }
        }
        
        else {

            String nameVar = chdn_instru.get(1).getSymbol().getValue().toString();                    
            String reg= newReg();
            switch(first.getSymbol().getType()){

                

                case AROBASE: //PRINT: @ [VarName] ;
                    // String nameVar = "%v_"+chdn_instru.get(1).getSymbol().getValue().toString();
                   
                    // out.append(reg+"=load i32, i32* "+nameVar+"\n");
                    out.append(reg+"=load i32, i32* "+var(nameVar)+"\n");                    
                    out.append("call void @println(i32 "+ reg+") \n");
                    break; 


                case IN:  // initialisé un registre pour stocké une variable : IN [VarName] ;
                    
                    out.append(reg+"=call i32 @readInt()\n");
                    out.append("store i32 "+reg+",i32* "+var(nameVar)+"\n");
                    break;



                default: 
                    throw new RuntimeException("Unexpected :" + first.getSymbol().getValue());
            }

            
          
            


        }


    }

    /**
    
     * [9]  <Assign>      → [VarName] := <ExprArith>
  
     */


    private void genAssign(ParseTree nodeAssign){
        List<ParseTree> chdn_assign = nodeAssign.getChildren();
        String nameVar = chdn_assign.get(0).getSymbol().getValue().toString();
        String exprArith = genExprArith(chdn_assign.get(2));
        out.append("store i32 "+exprArith+", i32* "+ var(nameVar)+" \n");



    }

        /**
   
     * [10] <ExprArith>   → <Prod> <ExprArith'>
      */

    private String genExprArith(ParseTree nodeExprArith){ // -x*2 + 3
        List<ParseTree> chdn_exprArith = nodeExprArith.getChildren();

        // HEAD: <Prod> //
        String left = genProd(chdn_exprArith.get(0)); //-x*2





        // TAIL <ExprArith'> // +3
    /**
     * [11] <ExprArith'>  → + <Prod> <ExprArith'>
     * [12]               → - <Prod> <ExprArith'>
     * [13]               → ε
     */
        List<ParseTree> chdn_ExprArithPrime = chdn_exprArith.get(1).getChildren();

       
        while(!chdn_ExprArithPrime.isEmpty()){
            Symbol firstChild = chdn_ExprArithPrime.get(0).getSymbol();
            String value = genProd(chdn_ExprArithPrime.get(1));
            String reg = newReg();

            switch (firstChild.getType()){
                
                case PLUS: 
                    out.append(reg + "= add i32 " +left+ ", " + value + "\n ");
                    left = reg;
                    chdn_ExprArithPrime = chdn_ExprArithPrime.get(2).getChildren();
                    break;


                case MINUS:
                    out.append(reg + "= sub i32 " +left+ ", " + value + "\n ");
                    left = reg;
                    chdn_ExprArithPrime = chdn_ExprArithPrime.get(2).getChildren();
                    break;

                default:
                    throw new RuntimeException("Unexepcted :" + firstChild.getType());



            }
    }

        if ( chdn_ExprArithPrime.isEmpty()){
            return left;
        }


        
        return left;


    }

    /**
     * [14] <Prod>        → <None> <Prod'>

     */
    private String genProd(ParseTree nodeProd){ // Return -x*2
        List<ParseTree> chdn_prod = nodeProd.getChildren();

            // HEAD : <None> //
        String left = genNone(chdn_prod.get(0)); // -x : je reçois un registre avec -x stocké




            // TAIL : <Prod'> // *2
            //ici je dois savoir c'est quoi le lexical unit du 1er enfant du 2e enfant de nodeProd(prod')

            /** [15] <Prod'>       → * <None> <Prod'>
             * [16]               → / <None> <Prod'>
             * [17]               → ε
            */
        List<ParseTree> chdn_prodPrime = chdn_prod.get(1).getChildren();

        while (!chdn_prodPrime.isEmpty()){
        Symbol first_prodPrime = chdn_prodPrime.get(0).getSymbol();
        String value = genNone(chdn_prodPrime.get(1));
        String reg = newReg();
        switch (first_prodPrime.getType()){
            case TIMES:
                out.append(reg + "= mul i32 "+ left+ ", "+ value + "\n ");
                left = reg ;
                chdn_prodPrime = chdn_prodPrime.get(2).getChildren();
                break;

            case DIVIDE:
                out.append(reg + "= sdiv i32 "+ left+ ", "+ value + "\n ");
                left = reg;
                chdn_prodPrime = chdn_prodPrime.get(2).getChildren();
                break;

            default:
                throw new RuntimeException("Unexpected "+ first_prodPrime.getType());
        }

    }
        if (chdn_prodPrime.isEmpty()){
            return left;

        }        

        return left;


    }
    /** 
     * [18] <None>        → - <None>
     * [19]               → <Atom>
     */
    private String genNone(ParseTree nodeNone){
        List<ParseTree> chdn_none = nodeNone.getChildren();
        switch ( chdn_none.size()){
        // case 1 children => none-> Atome
            case 1:
                String varAtom = genAtom(chdn_none.get(0));

                return varAtom;

        // case 2 children => none -> -none => -Atom 
            case 2:
                String varAtom1 = genNone(chdn_none.get(1));
                String reg = newReg();
                out.append(reg+ "= sub i32 0 , "+ varAtom1 + " \n" );
                return reg;

            default:
                throw new RuntimeException("unexpected size: "+ chdn_none.size());

            
        // genAtom() // x

        }

    }
    /**
     * [20] <Atom>        → [VarName]
     * [21]               → [Number]
     * [22]               → ( <ExprArith> )
     */

    private String genAtom(ParseTree nodeAtom){
        
        ParseTree first = nodeAtom.getChildren().get(0);
        String reg = newReg();
        switch (first.getSymbol().getType()){
            case VARNAME:
                
                String nameVar = first.getSymbol().getValue().toString();
                out.append(reg + "= load i32, i32* "+ var(nameVar)+ " \n");
                return reg; 



            case NUMBER:
                String number = first.getSymbol().getValue().toString();
                
                return number;
                


            case LPAREN:
                String exprArith = genExprArith(nodeAtom.getChildren().get(1));
            
                return exprArith;
                

            default:
                throw new RuntimeException("unexpected : "+ first.getSymbol().getType().toString());

                


        }

    }

    /**
     * [23] <If>          → If ( <Cond> ) { <Code> }
     */
    private void genIf(ParseTree nodeIf){
        List<ParseTree> chdn_if = nodeIf.getChildren();
        String cond = genCond(chdn_if.get(2));
        int ID = newLabId();
        out.append("br i1 " + cond + ", label %ifyes_"+ID + ", label %ifno_"+ID + " \n");
        out.append("ifyes_"+ID+": \n");
        genCode(chdn_if.get(5));

        out.append("br label %ifno_"+ID+ " \n ");

        out.append("ifno_"+ID+": \n");        



    }

    private String genCond(ParseTree nodeCond){ // (a>b)&&(b>c) &&.. || (a<b)&&(c<b) &&.. ||..

        List<ParseTree> chdn_cond = nodeCond.getChildren();

        //HEAD : AND 
        String left = genAnd(chdn_cond.get(0)); //(a>b)&&(b>c)
        //TAIL : CondPrime
        List<ParseTree> chdn_condPrime = chdn_cond.get(1).getChildren(); // || (a<b)&&(c<b)
        while (!chdn_condPrime.isEmpty()){
            String reg = newReg();
            String value = genAnd(chdn_condPrime.get(1));
            out.append(reg+ "= or i1 "+left + ", "+value + " \n" );
            left=reg;
            chdn_condPrime = chdn_condPrime.get(2).getChildren();
        }

        return left;
    }

    private String genAnd(ParseTree nodeAnd){
        List<ParseTree> chdn_and = nodeAnd.getChildren();
        // HEAD :NOPE
        String left = genNope(chdn_and.get(0)); //(a>b)
        // TAIL : AND'
        List<ParseTree> chdn_andPrime = chdn_and.get(1).getChildren();
        while(!chdn_andPrime.isEmpty()){
            Symbol first = chdn_andPrime.get(0).getSymbol();
            String reg = newReg();
            String value = genNope(chdn_andPrime.get(1));
            out.append(reg + "= and i1" + left+", " + value + " \n " );
            left = reg;
            chdn_andPrime = chdn_andPrime.get(2).getChildren();

            }
            return left;

        }

        
    

    private String genNope(ParseTree nodeNope){
        List<ParseTree> chdn_nope = nodeNope.getChildren();
        String reg= newReg();

        switch(chdn_nope.size()){
            case 1:
                reg = genAtome2(chdn_nope.get(0));
                return reg;

            case 2: // nope => !nope => atome2


            String varNope = genNope(chdn_nope.get(1));
            out.append(reg + "= xor i1 "+ varNope + ", true \n");
            return reg;
            

            default :
                throw new RuntimeException("unexcpected size :" + chdn_nope.size() );
        }




    }


    private String genAtome2(ParseTree nodeAtome2){
        List<ParseTree> chdn_atome2 = nodeAtome2.getChildren();
        Symbol first = chdn_atome2.get(0).getSymbol();
        String reg = newReg();
        switch(chdn_atome2.size()){
            case 1:
                if(first.getType()== LexicalUnit.FALSE){
                    
                    return "false";
                }
                else {
                  
                    return "true";
                }
            case 3:
                if(first.getType() == LexicalUnit.LSQUARE){
                    return genCond(chdn_atome2.get(1));
                }
                else{
                    String exp1 = genExprArith(chdn_atome2.get(0));
                    String comp = genComp(chdn_atome2.get(1));
                    String exp2 = genExprArith(chdn_atome2.get(2));
                    out.append(reg+ "=icmp " + comp + " i32 " + exp1+", " + exp2+ " \n");
                    return reg;
                }
            default:
                throw new RuntimeException("Unexpected size :" + chdn_atome2.size());

        }



    }
    private String genComp(ParseTree nodeComp){
        List<ParseTree> chdn_comp = nodeComp.getChildren();
        switch(chdn_comp.get(0).getSymbol().getType()){
            case EQUAL:
                return "eq";
            case SMALEQ:
                return "sle";
            case SMALLER:
                return "slt";
            default:
                throw new RuntimeException("unexpected :"+ chdn_comp.get(0).getSymbol().getType());
        }
    }


    /**
     * [39] <Loop>        → LOOP ( <Cond> ) { <Code> }
     */

    private void genLoop(ParseTree nodeLoop){
        List<ParseTree> chdn_loop = nodeLoop.getChildren();
        int ID = newLabId();
    
        out.append("br label %loop_"+ID+ " \n");
        out.append("loop_"+ID+": \n");
        String cond = genCond(chdn_loop.get(2));
        out.append("br i1 " + cond + ", label %if_yes"+ID +", label %if_no" +ID + "\n");
        out.append("if_yes"+ID+":  \n");
        genCode(chdn_loop.get(5));
        out.append("br label %loop_"+ID + " \n");
        out.append("if_no"+ID+":  \n");


    }




}



