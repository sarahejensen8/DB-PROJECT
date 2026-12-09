package operations;

import storage.DatabaseEngine;
import java.io.IOException;

/** Common type for commands that can be run by the database engine. */
public interface Command {
    /** Return true to stop the command loop. */
    boolean execute(DatabaseEngine database) throws IOException;
}
