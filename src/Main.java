import java.io.FileReader;
import java.io.FileWriter;
import java.io.FileNotFoundException;
import java.io.IOException;


public class Main {
    public static void main(String[] args) {
        if (args.length < 1) {
            System.err.println("Usage: java -jar part3.jar [FILE]");
            System.exit(1);
        }
        try (FileReader reader = new FileReader(args[0])) {
            LexicalAnalyzer scanner = new LexicalAnalyzer(reader);
            Parser parser = new Parser(scanner);
            System.out.print(parser.parse());
        } catch (IOException e) {
            System.err.println("Cannot read file: " + e.getMessage());
            System.exit(1);
        } catch (RuntimeException e) {
            System.err.println(e.getMessage());
            System.exit(1);
        }

    }
}
