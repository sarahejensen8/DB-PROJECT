package operations;

import storage.DatabaseEngine;
import java.io.IOException;

/** Runs CREATE DATABASE for the name supplied by the parser. */
public class CreateDatabaseCommand implements Command {
    private final String name;
    public CreateDatabaseCommand(String name) {
        this.name = name;
    }

    public boolean execute(DatabaseEngine database) throws IOException {
        database.createDatabase(name);
        System.out.println("Database created: " + name);
        return false;
    }
}
