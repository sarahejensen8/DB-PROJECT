package operations;

import storage.DatabaseEngine;

public class ExitCommand implements Command {
    public boolean execute(DatabaseEngine database) {
        System.out.println("Goodbye.");
        return true;
    }
}
