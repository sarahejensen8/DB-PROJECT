package operations;

import storage.DatabaseEngine;

/** Ends the command loop. */
public class Exit implements Command {
    public boolean execute(DatabaseEngine database) {
        System.out.println("Goodbye.");
        return true;
    }
}

