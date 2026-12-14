# Guide : génération de code LLVM (Partie 3)

Fiche de référence pour comprendre et recoder `src/CodeGenerator.java`.
Cherche l'instruction qui te pose problème dans la [section 3](#3-les-instructions-llvm-une-par-une).

---

## Sommaire

1. [Vue d'ensemble : du fichier .sel au programme qui tourne](#1-vue-densemble)
2. [Les bases de LLVM IR](#2-les-bases-de-llvm-ir)
3. [Les instructions LLVM, une par une](#3-les-instructions-llvm-une-par-une)
4. [Traduction Sel → LLVM (les motifs)](#4-traduction-sel--llvm-les-motifs)
5. [Structure de CodeGenerator.java](#5-structure-de-codegeneratorjava)
6. [Priorité et associativité : le paramètre `left`](#6-priorité-et-associativité--le-paramètre-left)
7. [`&&` / `||` paresseux et l'instruction `phi`](#7--et--paresseux-et-linstruction-phi)
8. [Exemple complet commenté : Euclide](#8-exemple-complet-commenté--euclide)
9. [Erreurs fréquentes de llvm-as](#9-erreurs-fréquentes-de-llvm-as)
10. [Tester son code](#10-tester-son-code)
11. [Antisèche examen](#11-antisèche-examen)

---

## 1. Vue d'ensemble

```
fichier.sel ──Lexer──▶ tokens ──Parser──▶ ParseTree ──CodeGenerator──▶ LLVM IR (stdout)
                                                                         │
                                                  llvm-as ──▶ .bc ──▶ lli (exécution)
```

- Le **lexer** et le **parser** (parties 1 et 2) sont déjà faits : `parser.parse()` renvoie le `ParseTree`.
- La **partie 3** = parcourir ce `ParseTree` et écrire le code LLVM correspondant.
- `Main` affiche **uniquement** le code LLVM sur stdout (les erreurs vont sur stderr).

---

## 2. Les bases de LLVM IR

### 2.1 Structure d'un fichier `.ll`

```llvm
; un commentaire commence par ;
@.fmt_print = private unnamed_addr constant [4 x i8] c"%d\0A\00"   ; variable globale (constante)

declare i32 @printf(ptr, ...)        ; fonction externe (de la librairie C)

define i32 @main() {                 ; définition d'une fonction
entry:                               ; label du premier bloc
  %t1 = add i32 1, 2                 ; une instruction
  ret i32 0                          ; fin de la fonction (return 0)
}
```

### 2.2 Les noms

| Préfixe | Signification | Exemple |
|---|---|---|
| `@` | global : fonctions, constantes globales | `@main`, `@printf`, `@.fmt_print` |
| `%` | local : registres, variables locales, labels | `%t1`, `%var_a`, `%loop_cond_1` |

- Un **label** s'écrit `nom:` quand on le définit, et `label %nom` quand on y saute.
- Les registres **non nommés** (`%1`, `%2`, ...) doivent se suivre **sans trou** (labels compris) → c'est piégeux.
  On utilise donc des **noms** (`%t1`, `%t2`, ...) : plus de contrainte d'ordre, juste l'unicité.

### 2.3 Les types utilisés

| Type | Signification | Utilisé pour |
|---|---|---|
| `i32` | entier 32 bits | toutes les valeurs Sel (nombres, variables) |
| `i1` | booléen (1 bit) : `true` / `false` | résultats des conditions (`icmp`, `&&`, ...) |
| `i8` | octet (caractère) | les chaînes de format de printf/scanf |
| `ptr` | pointeur (adresse mémoire) | adresse d'une variable (`alloca`), des chaînes |
| `[4 x i8]` | tableau de 4 octets | la chaîne `"%d\n\0"` |

> `ptr` = syntaxe « pointeurs opaques », LLVM ≥ 15. Dans les anciennes versions on écrivait `i32*` / `i8*`.

### 2.4 SSA : chaque registre n'est assigné qu'UNE fois

LLVM est en forme **SSA** (*Static Single Assignment*) :

```llvm
%t1 = add i32 1, 2
%t1 = add i32 %t1, 3     ; ❌ INTERDIT : %t1 est déjà défini
%t2 = add i32 %t1, 3     ; ✅
```

Conséquence : une **variable Sel** (qui change de valeur, ex. `i := i + 1` dans une boucle) ne peut **pas** être un registre.
On la met donc **en mémoire** : `alloca` réserve une case, `store` écrit dedans, `load` relit. La case peut être réécrite autant de fois qu'on veut.
(L'énoncé l'impose d'ailleurs : « stored in a memory location, not simply in an LLVM variable ».)

### 2.5 Blocs de base (*basic blocks*)

- Une fonction = une suite de **blocs**. Chaque bloc commence par un **label** et se termine par **exactement une** instruction de fin : `br` ou `ret`.
- Pas de « chute » d'un bloc dans le suivant : même si le bloc suivant est juste en dessous, il faut un `br label %suivant`.
- Le premier bloc (`entry`) ne peut pas être la cible d'un `br`.

---

## 3. Les instructions LLVM, une par une

### `alloca` : réserver une case mémoire

```llvm
%var_a = alloca i32
```
Réserve la place pour un `i32` sur la pile de `main`. `%var_a` est **l'adresse** (type `ptr`), pas la valeur.
→ Une fois par variable Sel, au début de `main` (sinon, dans une boucle, on réserverait de la mémoire à chaque tour).

### `store` : écrire en mémoire

```llvm
store i32 5, ptr %var_a          ; a := 5
store i32 %t3, ptr %var_a        ; a := (valeur dans %t3)
```
Syntaxe : `store <type> <valeur>, ptr <adresse>`. Ne produit pas de registre (pas de `%x =` devant).

### `load` : lire en mémoire

```llvm
%t4 = load i32, ptr %var_a       ; %t4 = valeur actuelle de a
```
Syntaxe : `<reg> = load <type>, ptr <adresse>`. À faire **à chaque lecture** de la variable (sa valeur peut avoir changé).

### `add`, `sub`, `mul`, `sdiv` : arithmétique

```llvm
%t5 = add  i32 %t4, 1            ; %t4 + 1
%t6 = sub  i32 %t5, %t2          ; %t5 - %t2
%t7 = mul  i32 2, %t6            ; 2 * %t6
%t8 = sdiv i32 %t7, 3            ; %t7 / 3 (division entière signée, tronquée vers 0)
```
- `sdiv` = *signed* division (`udiv` serait non signée → faux pour les négatifs).
- Les deux opérandes peuvent être des registres ou des constantes.

### Moins unaire : `sub 0, x`

```llvm
%t9 = sub i32 0, %t8             ; -%t8
```
Il n'y a pas d'instruction « neg » pour les entiers : `-x` = `0 - x`.

### `icmp` : comparer deux entiers → `i1`

```llvm
%t10 = icmp eq  i32 %t4, 3       ; a == 3
%t11 = icmp sle i32 %t4, 3       ; a <= 3   (signed less or equal)
%t12 = icmp slt i32 %t4, 3       ; a <  3   (signed less than)
```
| Sel | prédicat | | Sel | prédicat |
|---|---|---|---|---|
| `==` | `eq` | | `<` | `slt` |
| `<=` | `sle` | | (`!=`, `>`, `>=`) | (`ne`, `sgt`, `sge`) |

Le résultat est un `i1` (pas un `i32` !).

### `xor ... true` : négation `!`

```llvm
%t13 = xor i1 %t12, true         ; !%t12
```
`x xor 1` inverse le bit. (Alternative : `icmp eq i1 %t12, false`.)

### `and i1`, `or i1` : version simple (non paresseuse) de `&&` et `||`

```llvm
%t14 = and i1 %t10, %t11
%t15 = or  i1 %t10, %t11
```
Calcule les deux côtés. Notre projet utilise la version paresseuse (section 7), mais celle-ci donne le même résultat tant que la partie droite ne fait pas de division par zéro → plus simple à l'examen.

### `br` : saut

```llvm
br label %loop_cond_1                                   ; saut inconditionnel
br i1 %t12, label %if_then_1, label %if_end_1           ; si %t12 vrai → if_then_1, sinon → if_end_1
```
Termine obligatoirement un bloc. La condition doit être un `i1`.

### `phi` : choisir une valeur selon le bloc d'où l'on vient

```llvm
%t16 = phi i1 [ false, %entry ], [ %t11, %and_rhs_1 ]
```
« Si on est arrivé ici depuis `entry`, `%t16 = false` ; si on est arrivé depuis `and_rhs_1`, `%t16 = %t11` ».
- Doit être **au début** d'un bloc (avant toute autre instruction).
- Il faut une entrée pour **chaque** bloc qui saute vers ce bloc, avec le **nom exact** du bloc.

### `call` : appeler une fonction

```llvm
%t17 = call i32 (ptr, ...) @printf(ptr @.fmt_print, i32 %t4)     ; printf("%d\n", a)
%t18 = call i32 (ptr, ...) @scanf(ptr @.fmt_read, ptr %var_a)     ; scanf("%d", &a)
```
- `(ptr, ...)` = signature de la fonction (car printf/scanf ont un nombre variable d'arguments).
- `printf` reçoit la **valeur** (`i32 %t4`), `scanf` reçoit **l'adresse** (`ptr %var_a`) car il écrit dedans.
- Elles renvoient un `i32` qu'on ignore (mais on doit quand même le nommer `%tN =`).

### `ret` : fin de la fonction

```llvm
ret i32 0                         ; return 0 (code de sortie du programme)
```

### Les chaînes de format et les `declare`

```llvm
@.fmt_print = private unnamed_addr constant [4 x i8] c"%d\0A\00"   ; "%d\n" + fin de chaîne
@.fmt_read  = private unnamed_addr constant [3 x i8] c"%d\00"      ; "%d"   + fin de chaîne

declare i32 @printf(ptr, ...)
declare i32 @scanf(ptr, ...)
```
- `\0A` = retour à la ligne (`\n`), `\00` = caractère de fin de chaîne. Le compte `[4 x i8]` = `%`,`d`,`\n`,`\0`.
- `private unnamed_addr constant` : constante visible seulement dans ce fichier.
- `declare` : la fonction existe ailleurs (librairie C), `lli` la trouvera.

---

## 4. Traduction Sel → LLVM (les motifs)

### Variables (une seule fois, au début de `main`)

```llvm
%var_a = alloca i32
store i32 0, ptr %var_a          ; valeur par défaut 0 (une variable jamais assignée vaut 0)
```

### Affectation `a := <expr>;`

```llvm
  ... code qui calcule <expr> dans %tX ...
  store i32 %tX, ptr %var_a
```

### Affichage `@a;`

```llvm
  %t1 = load i32, ptr %var_a
  %t2 = call i32 (ptr, ...) @printf(ptr @.fmt_print, i32 %t1)
```

### Lecture `IN a;`

```llvm
  %t1 = call i32 (ptr, ...) @scanf(ptr @.fmt_read, ptr %var_a)
```

### `If (<cond>) { <code> }`

```llvm
  ... calcul de <cond> dans %c ...
  br i1 %c, label %if_then_1, label %if_end_1
if_then_1:
  ... <code> ...
  br label %if_end_1
if_end_1:
  ... (suite du programme)
```

### `LOOP (<cond>) { <code> }`

```llvm
  br label %loop_cond_1            ; on doit d'abord fermer le bloc courant
loop_cond_1:                       ; la condition est REcalculée à chaque tour
  ... calcul de <cond> dans %c ...
  br i1 %c, label %loop_body_1, label %loop_end_1
loop_body_1:
  ... <code> ...
  br label %loop_cond_1            ; retour au test
loop_end_1:
  ... (suite du programme)
```

### Expressions

| Sel | LLVM |
|---|---|
| `5` | rien à émettre : l'opérande est la constante `5` |
| `a` | `%t = load i32, ptr %var_a` |
| `x + y` | `%t = add i32 X, Y` |
| `x - y` | `%t = sub i32 X, Y` |
| `x * y` | `%t = mul i32 X, Y` |
| `x / y` | `%t = sdiv i32 X, Y` |
| `-x` | `%t = sub i32 0, X` |
| `(x)` | rien : on génère juste `x` |

### Conditions

| Sel | LLVM |
|---|---|
| `TRUE` / `FALSE` | constantes `true` / `false` (type `i1`) |
| `x == y` | `%t = icmp eq i32 X, Y` |
| `x <= y` | `%t = icmp sle i32 X, Y` |
| `x < y` | `%t = icmp slt i32 X, Y` |
| `!c` | `%t = xor i1 C, true` |
| `[c]` | rien : on génère juste `c` |
| `c1 && c2` | paresseux avec `br` + `phi` (section 7), ou simplement `and i1 C1, C2` |
| `c1 \|\| c2` | paresseux avec `br` + `phi` (section 7), ou simplement `or i1 C1, C2` |

---

## 5. Structure de CodeGenerator.java

### 5.1 Le principe

**Une méthode par non-terminal**, exactement comme le Parser, mais au lieu de lire des tokens elle lit un nœud du `ParseTree` et écrit du LLVM.

- Les **instructions** (`code`, `instruction`, `assign`, `ifInstr`, `loop`) ne renvoient rien : elles écrivent.
- Les **expressions/conditions** renvoient un `String` = **l'opérande qui contient le résultat** :
  un registre (`"%t5"`) ou une constante (`"3"`, `"true"`). L'appelant colle ce texte dans sa propre instruction.

### 5.2 Les attributs

| Attribut | Rôle |
|---|---|
| `StringBuilder allocas` | les `alloca` + `store 0` des variables, collés au début de `main` |
| `StringBuilder code` | toutes les autres instructions |
| `Set<String> variables` | les variables déjà déclarées (pour ne faire l'`alloca` qu'une fois) |
| `int tmpCounter` | compteur pour `%t1`, `%t2`, ... |
| `int labelCounter` | compteur pour `if_then_1`, `loop_cond_2`, ... |
| `String currentBlock` | label du bloc en cours d'écriture (nécessaire pour `phi`) |

### 5.3 Les utilitaires

| Méthode | Rôle |
|---|---|
| `emit("...")` | ajoute `"  ..."` + retour à la ligne dans `code` |
| `label("x")` | écrit `x:` et met `currentBlock = "x"` |
| `newTmp()` | renvoie un nouveau nom `%tN` |
| `var(leaf)` | renvoie `%var_NOM` ; la 1re fois, ajoute `alloca` + `store 0` dans `allocas` |
| `isEpsilon(t)` | vrai si le 1er enfant de `t` est ε (règle `X → ε`) |

### 5.4 La carte des méthodes (avec les indices des enfants)

```
generate(S)             S → Main ( ) { Code }             ⇒ code(child 4)
code(t)                 Code → Instruction Code | ε        ⇒ boucle jusqu'à ε
instruction(t)          Instruction → Assign ; | Loop | If | @ VarName ; | IN VarName ;
assign(t)               Assign → VarName := ExprArith      ⇒ child 0 = var, child 2 = expr
ifInstr(t)              If → If ( Cond ) { Code }          ⇒ child 2 = cond, child 5 = code
loop(t)                 Loop → LOOP ( Cond ) { Code }      ⇒ child 2 = cond, child 5 = code

exprArith(t)            ExprArith → Prod ExprArith'
exprArithPrime(t,left)  ExprArith' → + Prod ExprArith' | - Prod ExprArith' | ε
prod(t)                 Prod → Atom Prod'
prodPrime(t,left)       Prod' → * Atom Prod' | / Atom Prod' | ε
atom(t)                 Atom → - Atom | Number | VarName | ( ExprArith )

cond(t)                 Cond → And Cond'
condPrime(t,left)       Cond' → || And Cond' | ε
and(t)                  And → AtomCond And'
andPrime(t,left)        And' → && AtomCond And' | ε
atomCond(t)             AtomCond → TRUE | FALSE | [ Cond ] | ! AtomCond | ExprArith Comp ExprArith
```

Accès au ParseTree :

| Code | Signification |
|---|---|
| `t.child(i)` | i-ème enfant (à partir de 0) |
| `t.is(NonTerminal.Assign)` | le nœud est-il `<Assign>` ? |
| `t.is(LexicalUnit.PLUS)` | le nœud est-il le terminal `+` ? |
| `leaf.getLabel().getValue()` | nom de la variable (`String`) ou valeur du nombre (`Integer`) |

---

## 6. Priorité et associativité : le paramètre `left`

### La priorité vient de la grammaire

`exprArith` appelle `prod` qui appelle `atom` : un `*` est toujours calculé « plus bas » qu'un `+`, donc avant.
Pareil pour les conditions : `&&` (dans `and`) est calculé avant `||` (dans `cond`).

### L'associativité à gauche vient du paramètre `left`

La grammaire LL(1) découpe `10 - 3 - 2` en `10 (- 3 (- 2 ε))` : la structure « penche à droite ».
Si on calculait naïvement l'arbre, on obtiendrait `10 - (3 - 2) = 9` ❌ au lieu de `(10 - 3) - 2 = 5` ✅.

Solution : on passe **ce qui a déjà été calculé** à gauche en paramètre, et on combine **avant** de descendre :

```java
String exprArithPrime(ParseTree t, String left) {
    if (isEpsilon(t)) return left;                       // plus d'opérateur : fini
    String op = t.child(0).is(LexicalUnit.PLUS) ? "add" : "sub";
    String right = prod(t.child(1));
    String result = newTmp();
    emit(result + " = " + op + " i32 " + left + ", " + right);
    return exprArithPrime(t.child(2), result);           // le résultat devient le nouveau left
}
```

Trace de `x := 10 - 3 - 2;` :

```
exprArith
├── prod → atom → "10"
└── exprArithPrime(left = "10")
    ├── right = "3"         ⇒ émet  %t1 = sub i32 10, 3
    └── exprArithPrime(left = "%t1")
        ├── right = "2"     ⇒ émet  %t2 = sub i32 %t1, 2
        └── exprArithPrime(left = "%t2") → ε → renvoie "%t2"
assign ⇒ émet  store i32 %t2, ptr %var_x
```

Même schéma pour `prodPrime` (`*`, `/`), `condPrime` (`||`) et `andPrime` (`&&`).

---

## 7. `&&` et `||` paresseux et l'instruction `phi`

« Paresseux » (*short-circuit*) : dans `a && b`, si `a` est faux on ne calcule pas `b` (comme en C/Java).
Utile si `b` peut planter, ex. `x == 0 || 10 / x < 2`.

### `a && b`

```llvm
  ; ... calcul de a dans %a (bloc courant = BLOC_A) ...
  br i1 %a, label %and_rhs_1, label %and_end_1     ; a faux → on saute directement à la fin
and_rhs_1:
  ; ... calcul de b dans %b (peut créer d'autres blocs ; le dernier = BLOC_B) ...
  br label %and_end_1
and_end_1:
  %t = phi i1 [ false, %BLOC_A ], [ %b, %BLOC_B ]  ; venu de A ⇒ a était faux ⇒ false ; venu de B ⇒ b
```

### `a || b` : pareil en inversant

```llvm
  br i1 %a, label %or_end_1, label %or_rhs_1       ; a vrai → fin directe
or_rhs_1:
  ...
  br label %or_end_1
or_end_1:
  %t = phi i1 [ true, %BLOC_A ], [ %b, %BLOC_B ]
```

### Pourquoi `currentBlock` ?

Le `phi` doit citer le **nom exact** des blocs prédécesseurs.
- `BLOC_A` = le bloc courant **juste avant** le premier `br` (ce n'est pas forcément `entry` : on peut être dans une boucle, un if...).
- `BLOC_B` = le bloc courant **après** avoir calculé `b` (si `b` contient lui-même un `&&`, il a créé de nouveaux blocs !).

C'est pour ça que `label()` met à jour `currentBlock` et qu'on le lit au bon moment.

---

## 8. Exemple complet commenté : Euclide

```
Main() {
   IN a;
   IN b;
   LOOP (0 < b) {
      c := b;
      LOOP (b <= a) {
         a := a - b;
      }
      b := a;
      a := c;
   }
   @a;
}
```

```llvm
@.fmt_print = private unnamed_addr constant [4 x i8] c"%d\0A\00"
@.fmt_read = private unnamed_addr constant [3 x i8] c"%d\00"

declare i32 @printf(ptr, ...)
declare i32 @scanf(ptr, ...)

define i32 @main() {
entry:
  %var_a = alloca i32                         ; ── variables : une case mémoire chacune
  store i32 0, ptr %var_a
  %var_b = alloca i32
  store i32 0, ptr %var_b
  %var_c = alloca i32
  store i32 0, ptr %var_c
  %t1 = call i32 (ptr, ...) @scanf(ptr @.fmt_read, ptr %var_a)   ; IN a;
  %t2 = call i32 (ptr, ...) @scanf(ptr @.fmt_read, ptr %var_b)   ; IN b;
  br label %loop_cond_1                       ; ── LOOP (0 < b)
loop_cond_1:
  %t3 = load i32, ptr %var_b
  %t4 = icmp slt i32 0, %t3                   ; 0 < b
  br i1 %t4, label %loop_body_1, label %loop_end_1
loop_body_1:
  %t5 = load i32, ptr %var_b                  ; c := b;
  store i32 %t5, ptr %var_c
  br label %loop_cond_2                       ; ── LOOP (b <= a)
loop_cond_2:
  %t6 = load i32, ptr %var_b
  %t7 = load i32, ptr %var_a
  %t8 = icmp sle i32 %t6, %t7                 ; b <= a
  br i1 %t8, label %loop_body_2, label %loop_end_2
loop_body_2:
  %t9 = load i32, ptr %var_a                  ; a := a - b;
  %t10 = load i32, ptr %var_b
  %t11 = sub i32 %t9, %t10
  store i32 %t11, ptr %var_a
  br label %loop_cond_2                       ; retour au test de la boucle interne
loop_end_2:
  %t12 = load i32, ptr %var_a                 ; b := a;
  store i32 %t12, ptr %var_b
  %t13 = load i32, ptr %var_c                 ; a := c;
  store i32 %t13, ptr %var_a
  br label %loop_cond_1                       ; retour au test de la boucle externe
loop_end_1:
  %t14 = load i32, ptr %var_a                 ; @a;
  %t15 = call i32 (ptr, ...) @printf(ptr @.fmt_print, i32 %t14)
  ret i32 0
}
```

---

## 9. Erreurs fréquentes de llvm-as

| Message (en gros) | Cause | Correction |
|---|---|---|
| `multiple definition of local value named '%t1'` | registre assigné deux fois (SSA) | compteur `newTmp()` |
| `expected instruction opcode` après un label | bloc précédent pas terminé | ajouter `br label %...` avant le label |
| `instruction expected to be numbered '%5'` | registres non nommés `%1 %2` avec un trou | utiliser des noms `%tN` |
| `'%t3' defined with type 'i1' but expected 'i32'` | mélange `i1` / `i32` | condition = `i1`, nombre = `i32` |
| `PHI node entries do not match predecessors` | mauvais nom de bloc dans `phi` | lire `currentBlock` au bon moment |
| `use of undefined value '%var_x'` | variable sans `alloca` | passer par `var()` |
| `entry block cannot have predecessors` | `br label %entry` | ne jamais sauter vers `entry` |
| `expected type` sur `ptr` | LLVM trop vieux (< 15) | écrire `i32*` / `i8*` |

---

## 10. Tester son code

Dans **WSL** (LLVM n'est pas installé sous Windows) :

```bash
cd /mnt/c/Users/lsjv2/VSCode/compilerF403
make                                        # compile → dist/part3.jar
java -jar dist/part3.jar test/00-euclid.sel > euclid.ll
llvm-as euclid.ll -o euclid.bc              # vérifie la syntaxe (llvm-as-16 dans ton WSL)
lli euclid.bc                               # exécute (lli-16) : taper 48 puis 18 → affiche 6
```

Ou directement : `make testing` (Euclide) / `make testing-all` (tous les tests passent-ils llvm-as ?).

Tests utiles qui **affichent** un résultat :

| Fichier | Sortie attendue |
|---|---|
| `test/10-arith-semantics.sel` | `14 12 2 6 20 3 4 -3` |
| `test/11-cond-semantics.sel` | `0 2 3 5 6` |
| `test/12-loop-input.sel` (entrées 10 puis 5) | `55 120` |

---

## 11. Antisèche examen

1. **En-tête** : 2 chaînes de format + `declare printf/scanf` + `define i32 @main() { entry:` ... `ret i32 0 }`.
2. **Variables** : `alloca` + `store 0` une fois au début ; `store` pour écrire, `load` pour lire.
3. **Une méthode par non-terminal**, mêmes indices d'enfants que la grammaire.
4. Instructions → `void` ; expressions/conditions → `String` (le registre du résultat).
5. Règles `X'` : paramètre `left`, on combine **puis** on descend → associativité à gauche.
6. Compteurs → noms uniques (`%tN`, labels `if_then_N`...).
7. **Chaque bloc finit par `br` ou `ret`.**
8. `i32` pour les nombres, `i1` pour les conditions. `sdiv` (pas `udiv`), `slt`/`sle` (pas `ult`/`ule`).
9. Manque de temps → `and i1` / `or i1` au lieu du `phi`.
