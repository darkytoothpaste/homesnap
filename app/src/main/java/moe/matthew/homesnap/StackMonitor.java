package moe.matthew.homesnap;

import android.app.TaskInfo;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import moe.matthew.homesnap.StackHistory.Root;
import moe.matthew.homesnap.StackHistory.State;

/** Event driven. Never perform binder queries or file I/O on HomeSnap's gesture path. */
final class StackMonitor {
    interface Restore { void home(int id) throws ReflectiveOperationException; }

    private final Object atm;
    private final Field type;
    private final Restore restore;
    private final Handler worker;
    private final AtomicBoolean queued = new AtomicBoolean();
    private final AtomicLong generation = new AtomicLong();
    private volatile int waitMs;
    private Method listRoots, focusedRoot;
    private int orientation;
    private StackHistory history;
    private State previous;
    private long previousGeneration;
    private boolean warned;
    volatile int recordingErrors;
    volatile long lastObservation;

    StackMonitor(Object atm, Field type, Restore restore) {
        this.atm = atm;
        this.type = type;
        this.restore = restore;
        HandlerThread thread = new HandlerThread("HomeSnap stacks");
        thread.start();
        worker = new Handler(thread.getLooper());
    }

    void configure(int delay) {
        waitMs = delay;
        generation.incrementAndGet();
        DiagnosticLog.event("recovery_wait_ms=" + delay);
        request("settings");
    }

    void front() { generation.incrementAndGet(); }

    void request(String reason) {
        if (!queued.compareAndSet(false, true)) return;
        worker.post(() -> {
            queued.set(false);
            try {
                observe(reason);
                lastObservation = System.currentTimeMillis();
                warned = false;
            } catch (Exception e) {
                recordingErrors++;
                lastObservation = -1;
                previous = null;
                if (!warned) DiagnosticLog.failure("stack", e);
                warned = true;
            }
        });
    }

    private State read() throws ReflectiveOperationException {
        if (listRoots == null) {
            focusedRoot = atm.getClass().getMethod("getFocusedRootTaskInfo");
            listRoots = atm.getClass().getMethod("getAllRootTaskInfosOnDisplay", int.class);
        }
        List<Root> roots = new ArrayList<>();
        for (Object item : (List<?>) listRoots.invoke(atm, 0)) {
            TaskInfo task = (TaskInfo) item;
            if (task.topActivity == null) continue;
            roots.add(new Root(task.taskId, type.getInt(task), task.topActivity.getPackageName()));
            if (roots.size() == 12) break;
        }
        TaskInfo focus = (TaskInfo) focusedRoot.invoke(atm);
        orientation = 0;
        if (focus != null) {
            try {
                orientation = ((android.content.res.Configuration)
                        TaskInfo.class.getField("configuration").get(focus)).orientation;
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Optional metadata. Keep the task order even if the OEM hides this field.
            }
        }
        return new State(roots, focus == null ? -1 : focus.taskId);
    }

    private void observe(String reason) throws Exception {
        long epoch = generation.get();
        State now = read();
        if (history == null) {
            Path dir = Path.of("/data/local/tmp/homesnap-dev4a");
            if (!Files.exists(dir, LinkOption.NOFOLLOW_LINKS))
                Files.createDirectory(dir, PosixFilePermissions.asFileAttribute(
                        PosixFilePermissions.fromString("rwx------")));
            history = new StackHistory(dir);
            DiagnosticLog.event("stack_ready");
        }
        String meta = System.currentTimeMillis() + " " + SystemClock.uptimeMillis()
                + " " + reason + " generation=" + epoch + " orientation=" + orientation;
        if (history.append(now, meta) && now.risk()) DiagnosticLog.event("stack_risk");
        State before = previous;
        boolean eligible = now.exposes(before) && previousGeneration == epoch;
        previous = now;
        previousGeneration = epoch;
        if (!eligible) return;
        int delay = waitMs;
        int id = history.capture(meta + " wait_ms=" + delay + " focus=" + now.focus());
        DiagnosticLog.event("suspected_exposure id=" + id);
        worker.postDelayed(() -> check(id, epoch, before, delay), delay == 0 ? 600 : delay);
    }

    private void check(int id, long epoch, State before, int delay) {
        try {
            State current = read();
            boolean matches = current.confirmed(before) && epoch == generation.get();
            DiagnosticLog.event("exposure_check id=" + id + " matches=" + matches
                    + " focus=" + current.focus());
            if (!current.mayRestore(before, delay, waitMs, epoch, generation.get())) return;
            int home = current.roots().get(1).id();
            restore.home(home);
            DiagnosticLog.event("experimental_restore id=" + id);
            worker.postDelayed(() -> {
                try {
                    DiagnosticLog.event("restore_check id=" + id + " home_focused=" + (read().focus() == home));
                } catch (Exception e) {
                    DiagnosticLog.failure("restore_check", e);
                }
            }, 700);
        } catch (Exception e) {
            DiagnosticLog.failure("exposure_check", e);
        }
    }
}
