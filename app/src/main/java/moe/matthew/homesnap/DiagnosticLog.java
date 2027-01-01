package moe.matthew.homesnap;

import android.os.SystemClock;
import android.util.Log;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Shell-side only. Never serialize a TaskInfo, package, exception message or window title. */
final class DiagnosticLog {
    interface Focus {
        int read() throws ReflectiveOperationException;
    }

    private static final ScheduledThreadPoolExecutor worker = new ScheduledThreadPoolExecutor(1, r -> {
        Thread t = new Thread(r, "HomeSnap diagnostics");
        t.setDaemon(true);
        return t;
    });
    private static final Semaphore slots = new Semaphore(512);
    private static final AtomicInteger dropped = new AtomicInteger();
    private static final Store store = new Store(Path.of("/data/local/tmp/homesnap-dev3"), 2 * 1024 * 1024);
    private static boolean warned;

    static void event(String detail) {
        at(SystemClock.uptimeMillis(), detail);
    }

    static void at(long uptime, String detail) {
        long wall = System.currentTimeMillis();
        enqueue(() -> write(wall, uptime, detail), 0);
    }

    static void failure(String stage, Throwable error) {
        Throwable cause = error.getCause();
        event(stage + "_error " + (cause == null ? error : cause).getClass().getName());
    }

    static void sample(long cancelTime, Focus focus) {
        enqueue(() -> {
            try {
                int type = focus.read();
                write(System.currentTimeMillis(), SystemClock.uptimeMillis(),
                        "focused_root cancel=" + cancelTime + " type=" + type);
            } catch (ReflectiveOperationException | RuntimeException e) {
                failure("focus", e);
            }
        }, Math.max(0, cancelTime + 700 - SystemClock.uptimeMillis()));
    }

    private static void enqueue(Runnable task, long delay) {
        if (!slots.tryAcquire()) {
            dropped.incrementAndGet();
            return;
        }
        try {
            worker.schedule(() -> {
                try {
                    task.run();
                } finally {
                    slots.release();
                }
            }, delay, TimeUnit.MILLISECONDS);
        } catch (RuntimeException e) {
            slots.release();
            dropped.incrementAndGet();
        }
    }

    private static void write(long wall, long uptime, String detail) {
        int lost = dropped.getAndSet(0);
        try {
            store.append(wall + " " + uptime + " " + detail + (lost == 0 ? "" : " dropped=" + lost));
            warned = false;
        } catch (IOException | RuntimeException e) {
            dropped.addAndGet(lost + 1);
            if (!warned) Log.e("HomeSnap", "Diagnostics unavailable", e);
            warned = true;
        }
    }

    // Only the worker writes. Close each append so a killed helper leaves readable history.
    static final class Store {
        private final Path directory;
        private final long limit;

        Store(Path directory, long limit) {
            this.directory = directory;
            this.limit = limit;
        }

        void append(String line) throws IOException {
            if (!Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) {
                Files.createDirectory(directory, PosixFilePermissions.asFileAttribute(
                        PosixFilePermissions.fromString("rwx------")));
            }
            if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("Invalid diagnostics directory");
            }
            Path current = directory.resolve("events.log");
            byte[] data = (line + "\n").getBytes(StandardCharsets.UTF_8);
            if (Files.exists(current, LinkOption.NOFOLLOW_LINKS) && Files.size(current) + data.length > limit) {
                Files.move(current, directory.resolve("previous.log"), StandardCopyOption.REPLACE_EXISTING);
            }
            Files.write(current, data, StandardOpenOption.CREATE, StandardOpenOption.APPEND,
                    LinkOption.NOFOLLOW_LINKS);
        }
    }
}
