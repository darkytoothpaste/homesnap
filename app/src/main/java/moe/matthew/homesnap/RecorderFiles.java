package moe.matthew.homesnap;

import java.io.*;
import java.nio.file.*;
import java.util.zip.*;

final class RecorderFiles {
    static final Path STACKS = Path.of("/data/local/tmp/homesnap-dev4a");
    static final Path EVENTS = Path.of("/data/local/tmp/homesnap-dev3");
    private static final String STACK_FILE = "stacks.log";
    private static final String COUNT_FILE = "incident-count.log";

    private static InputStream open(Path dir, String name) throws IOException {
        if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) throw new IOException();
        return Files.newInputStream(dir.resolve(name), LinkOption.NOFOLLOW_LINKS);
    }

    static void send(Path stacks, Path events, boolean export, OutputStream destination)
            throws IOException {
        if (!export) {
            if (Files.exists(stacks.resolve(COUNT_FILE), LinkOption.NOFOLLOW_LINKS)) {
                try (InputStream input = open(stacks, COUNT_FILE)) {
                    input.transferTo(destination);
                }
            } else destination.write(new byte[]{'0', 10});
            try (InputStream input = open(stacks, STACK_FILE)) {
                input.transferTo(destination);
            }
            return;
        }
        // Finish the ZIP without closing the pipe, so the caller can signal write errors.
        try (ZipOutputStream zip = new ZipOutputStream(new FilterOutputStream(destination) {
            @Override public void close() throws IOException { flush(); }
            @Override public void write(byte[] b, int off, int len) throws IOException {
                out.write(b, off, len);
            }
        })) {
            add(zip, stacks, STACK_FILE, true);
            add(zip, stacks, COUNT_FILE, false);
            add(zip, stacks, "origin.log", false);
            for (int i = 0; i < 8; i++) add(zip, stacks, "incident-" + i + ".log", false);
            add(zip, events, "previous.log", false);
            add(zip, events, "events.log", false);
        }
    }

    private static void add(ZipOutputStream zip, Path dir, String name, boolean required)
            throws IOException {
        if (!required && !Files.exists(dir.resolve(name), LinkOption.NOFOLLOW_LINKS)) return;
        try (InputStream input = open(dir, name)) {
            zip.putNextEntry(new ZipEntry(name));
            input.transferTo(zip);
            zip.closeEntry();
        }
    }
}
