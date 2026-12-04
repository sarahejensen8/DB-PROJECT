package operations;

import storage.DatabaseEngine;
import java.io.IOException;

public class DescribeCommand implements Command {
    private final String tableName;
    public DescribeCommand(String tableName) { this.tableName = tableName; }
    public boolean execute(DatabaseEngine database) throws IOException {
        database.describe(tableName);
        return false;
    }
}
