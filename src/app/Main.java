package app;

import input.CommandReader;
import storage.DatabaseEngine;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;

/** Application entry point. */
public class Main {
    public static void main(String[] args) throws IOException {
        DatabaseEngine database = new DatabaseEngine();
        CommandReader reader = new CommandReader(
                new BufferedReader(new InputStreamReader(System.in)), database);
        reader.run();
    }
}
