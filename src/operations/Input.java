package operations;

import input.CommandReader;
import storage.DatabaseEngine;
import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** Runs commands from a file and can redirect their output to another file. */
public class Input implements Command {
    private final String inputFileName;
    private final String outputFileName;

    public Input(String inputFileName, String outputFileName) {
        this.inputFileName = inputFileName;
        this.outputFileName = outputFileName;
    }

    @Override
    public boolean execute(DatabaseEngine database) throws IOException {
        Path inputFile = Paths.get(inputFileName);
        if (!Files.isRegularFile(inputFile)) {
            throw new IllegalArgumentException("Input file does not exist: " + inputFileName);
        }

        PrintStream output = System.out;
        if (outputFileName != null) {
            output = new PrintStream(new FileOutputStream(outputFileName), true,
                    StandardCharsets.UTF_8.name());
        }
        PrintStream originalOutput = System.out;
        if (outputFileName != null) System.setOut(output);
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(inputFile.toFile()),
                        StandardCharsets.UTF_8))) {
            CommandReader fileReader = new CommandReader(reader, database, output);
            fileReader.run();
            if (fileReader.isExited()) return true;
        } finally {
            if (outputFileName != null) {
                System.setOut(originalOutput);
                output.close();
            }
        }
        return false;
    }
}
