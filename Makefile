FILE ?= test/Euclid.sel

.PHONY: all lexer run llvm tree doc clean

all:
	mkdir -p bin dist
	javac -d bin src/*.java
	jar cfe dist/part3.jar Main -C bin .

lexer:
	jflex -d src src/LexicalAnalyzer.flex

run:
	java -jar dist/part3.jar $(FILE)

llvm:
	java -jar dist/part3.jar $(FILE) > out.ll
	llvm-as out.ll -o out.bc
	lli out.bc

tree:
	java -jar dist/part3.jar -wt arbre.tex $(FILE)

doc:
	javadoc -private -d doc src/*.java

clean:
	rm -rf bin dist/part3.jar arbre.tex out.ll out.bc