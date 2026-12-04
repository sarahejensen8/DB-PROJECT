package operations;

import storage.DatabaseEngine;
import java.io.IOException;

/** A parsed statement that can be executed by the database engine. */
public interface Command {
    /** Return true to stop the command loop. */
    boolean execute(DatabaseEngine database) throws IOException;
}
