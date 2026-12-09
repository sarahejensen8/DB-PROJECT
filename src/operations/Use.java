package operations;

import storage.DatabaseEngine;
import java.io.IOException;

/** Selects the database that later commands will use. */
public class Use implements Command {
    private final String name;
    public Use(String name) { this.name = name; }
    public boolean execute(DatabaseEngine database) throws IOException {
        database.useDatabase(name);
        System.out.println("Using database: " + name);
        return false;
    }
}

