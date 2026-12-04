package operations;

import storage.DatabaseEngine;
import java.io.IOException;

public class UseDatabaseCommand implements Command {
    private final String name;
    public UseDatabaseCommand(String name) { this.name = name; }
    public boolean execute(DatabaseEngine database) throws IOException {
        database.useDatabase(name);
        System.out.println("Using database: " + name);
        return false;
    }
}
