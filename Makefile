default: build

jflex:
	jflex src/LexicalAnalyzer.flex -d src/

build: jflex
	mkdir -p bin
	javac -d bin -cp src/ src/*.java
	jar cfe dist/part3.jar Main -C bin .
	# javadoc -private src/*.java -d doc/javadoc

run:
	java -jar dist/part3.jar test/Euclid.sel > output/euclid.ll
	llvm-as output/euclid.ll -o output/euclid.bc && lli output/euclid.bc

clean:
	rm bin/*.class
	rm output/*

all: build testing
