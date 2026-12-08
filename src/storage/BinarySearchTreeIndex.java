package storage;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A small persistent binary search tree from primary-key values to table-file offsets.
 * Keys are written in preorder so loading them in that order rebuilds the same BST.
 */

//TODO: Very AI Generated for times sake, apologies!

public final class BinarySearchTreeIndex {
    private static final int FILE_MAGIC = 0x42535449; // "BSTI"
    private static final int FILE_VERSION = 1;
    private static final int MAX_ENTRIES = 1_000_000;

    private final String keyType;
    private Node root;
    private int size;

    public BinarySearchTreeIndex(String keyType) {
        this.keyType = normalizeType(keyType);
    }

    public String getKeyType() { return keyType; }
    public int size() { return size; }

    /** Returns the record offset for a key, or null when that key is not indexed. */
    public Long find(Object key) {
        if ("NONE".equals(keyType)) return null;
        validateKey(key);
        Node current = root;
        while (current != null) {
            int comparison = compare(key, current.key);
            if (comparison == 0) return current.recordOffset;
            current = comparison < 0 ? current.left : current.right;
        }
        return null;
    }

    /** Adds a key and its record offset. Duplicate keys are rejected. */
    public void insert(Object key, long recordOffset) {
        if ("NONE".equals(keyType)) throw new IllegalStateException("This table has no primary-key index");
        if (recordOffset < 0) throw new IllegalArgumentException("Record offset cannot be negative");
        validateKey(key);
        root = insertNode(root, key, recordOffset);
    }

    /** Returns entries in key order, which is also the BST in-order traversal. */
    public List<Entry> inOrderEntries() {
        List<Entry> entries = new ArrayList<Entry>();
        addInOrder(root, entries);
        return entries;
    }

    /** Writes the index to a temporary file, then replaces the old index file. */
    public void save(Path file) throws IOException {
        Path temporary = file.resolveSibling(file.getFileName().toString() + ".tmp");
        try {
            try (RandomAccessFile output = new RandomAccessFile(temporary.toFile(), "rw")) {
                output.setLength(0);
                output.writeInt(FILE_MAGIC);
                output.writeInt(FILE_VERSION);
                output.writeUTF(keyType);
                output.writeInt(size);
                writePreorder(root, output);
            }
            try {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    /** Loads a saved index and verifies that its key type matches the table schema. */
    public static BinarySearchTreeIndex load(Path file, String expectedKeyType) throws IOException {
        String expected = normalizeType(expectedKeyType);
        try (RandomAccessFile input = new RandomAccessFile(file.toFile(), "r")) {
            if (input.readInt() != FILE_MAGIC) throw new IOException("Invalid BST index file: " + file);
            if (input.readInt() != FILE_VERSION) throw new IOException("Unsupported BST index version: " + file);
            String savedType = normalizeType(input.readUTF());
            if (!savedType.equals(expected)) throw new IOException("BST index type does not match table schema");
            int entryCount = input.readInt();
            if (entryCount < 0 || entryCount > MAX_ENTRIES) throw new IOException("Invalid BST index entry count");

            BinarySearchTreeIndex index = new BinarySearchTreeIndex(savedType);
            for (int i = 0; i < entryCount; i++) {
                Object key = readKey(input, savedType);
                long offset = input.readLong();
                try {
                    index.insert(key, offset);
                } catch (IllegalArgumentException e) {
                    throw new IOException("Invalid or duplicate key in BST index", e);
                }
            }
            if (index.size != entryCount) throw new IOException("BST index entry count is inconsistent");
            return index;
        }
    }

    private Node insertNode(Node node, Object key, long offset) {
        if (node == null) {
            size++;
            return new Node(key, offset);
        }
        int comparison = compare(key, node.key);
        if (comparison == 0) throw new IllegalArgumentException("Duplicate primary key: " + key);
        if (comparison < 0) node.left = insertNode(node.left, key, offset);
        else node.right = insertNode(node.right, key, offset);
        return node;
    }

    private void addInOrder(Node node, List<Entry> entries) {
        if (node == null) return;
        addInOrder(node.left, entries);
        entries.add(new Entry(node.key, node.recordOffset));
        addInOrder(node.right, entries);
    }

    private void writePreorder(Node node, RandomAccessFile output) throws IOException {
        if (node == null) return;
        writeKey(output, keyType, node.key);
        output.writeLong(node.recordOffset);
        writePreorder(node.left, output);
        writePreorder(node.right, output);
    }

    private void validateKey(Object key) {
        if (key == null) throw new IllegalArgumentException("Primary key cannot be null");
        if ("INTEGER".equals(keyType) && !(key instanceof Integer)) {
            throw new IllegalArgumentException("Index key must be an Integer");
        }
        if ("FLOAT".equals(keyType) && !(key instanceof Float)) {
            throw new IllegalArgumentException("Index key must be a Float");
        }
        if ("TEXT".equals(keyType) && !(key instanceof String)) {
            throw new IllegalArgumentException("Index key must be a String");
        }
    }

    private int compare(Object left, Object right) {
        if ("INTEGER".equals(keyType)) return ((Integer) left).compareTo((Integer) right);
        if ("FLOAT".equals(keyType)) return Float.compare((Float) left, (Float) right);
        return ((String) left).compareToIgnoreCase((String) right);
    }

    private static String normalizeType(String type) {
        if (type == null) throw new IllegalArgumentException("Index key type is required");
        String normalized = type.toUpperCase(Locale.ROOT);
        if (!normalized.equals("NONE") && !normalized.equals("INTEGER")
                && !normalized.equals("FLOAT") && !normalized.equals("TEXT")) {
            throw new IllegalArgumentException("Unsupported index key type: " + type);
        }
        return normalized;
    }

    private static void writeKey(RandomAccessFile output, String type, Object key) throws IOException {
        if ("INTEGER".equals(type)) output.writeInt((Integer) key);
        else if ("FLOAT".equals(type)) output.writeFloat((Float) key);
        else if ("TEXT".equals(type)) output.writeUTF((String) key);
    }

    private static Object readKey(RandomAccessFile input, String type) throws IOException {
        if ("INTEGER".equals(type)) return input.readInt();
        if ("FLOAT".equals(type)) return input.readFloat();
        if ("TEXT".equals(type)) return input.readUTF();
        throw new IOException("Index file has entries but no key type");
    }

    public static final class Entry {
        public final Object key;
        public final long recordOffset;
        private Entry(Object key, long recordOffset) {
            this.key = key;
            this.recordOffset = recordOffset;
        }
    }

    private static final class Node {
        private final Object key;
        private final long recordOffset;
        private Node left;
        private Node right;
        private Node(Object key, long recordOffset) {
            this.key = key;
            this.recordOffset = recordOffset;
        }
    }
}
