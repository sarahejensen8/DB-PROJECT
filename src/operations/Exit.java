package operations;

import storage.DatabaseEngine;

public class Exit implements Command {
    public boolean execute(DatabaseEngine database) {
        System.out.println("Goodbye.");
        return true;
    }
}

