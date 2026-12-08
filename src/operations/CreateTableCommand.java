//CREATE __ COMMAND
package operations;

import model.TableSchema;
import storage.DatabaseEngine;
import java.io.IOException;

public class CreateTableCommand implements Command {
    private final TableSchema schema;
    public CreateTableCommand(TableSchema schema) { 
        this.schema = schema; 
    }
    
    public boolean execute(DatabaseEngine database) throws IOException {
        database.createTable(schema);
        System.out.println("Table created: " + schema.name);
        return false;
    }
}
