package input;

import operations.Command;
import storage.DatabaseEngine;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintStream;

/** Reads complete semicolon-terminated commands, including multi-line input. */
public class CommandReader {
    private final BufferedReader input;
    private final DatabaseEngine database;
    private final StringBuilder pending = new StringBuilder();
    private boolean exited;
    private final PrintStream output;

    public CommandReader(BufferedReader input, DatabaseEngine database) {
        this(input, database, System.out);
    }

    public CommandReader(BufferedReader input, DatabaseEngine database, PrintStream output) {
        this.input = input;
        this.database = database;
        this.output = output;
    }

    public void run() throws IOException {
        String line;
        while (!exited && (line = input.readLine()) != null) {
            for (int i = 0; i < line.length() && !exited; i++) {
                char ch = line.charAt(i);
                pending.append(ch);
                if (ch == ';' && !insideQuotedString(pending)) executePending();
            }
            if (!exited && pending.length() > 0) pending.append('\n');
        }
        if (!exited && pending.toString().trim().length() > 0) {
            output.println("Error: command is missing a terminating semicolon.");
        }
    }

    public boolean isExited() {
        return exited;
    }

    private void executePending() {
        String commandText = pending.toString().trim();
        pending.setLength(0);
        try {
            Command command = new Parser(commandText).parseCommand();
            exited = command.execute(database);
        } catch (IllegalArgumentException | IllegalStateException e) {
            output.println("Error: " + e.getMessage());
        } catch (IOException e) {
            output.println("I/O error: " + e.getMessage());
        }
    }

    private static boolean insideQuotedString(CharSequence text) {
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '"') quoted = !quoted;
        }
        return quoted;
    }
}
