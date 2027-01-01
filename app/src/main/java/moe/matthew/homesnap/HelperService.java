package moe.matthew.homesnap;

import android.app.ActivityManager;
import android.app.TaskInfo;
import android.app.TaskStackListener;
import android.os.Binder;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.SystemClock;
import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Runs as the shell uid in a process Shizuku starts.
 *
 * ColorOS keeps a third-party launcher's task hidden until its own home animation and a hardcoded
 * 500 ms scroll in the hidden recents view have ended. This ends the wait:
 * 1. An empty TRANSIT_SLEEP makes WM Shell cancel the recents transition and show the home task.
 * 2. ColorOS then moves recents above home. Recents is made translucent first, so home is not
 *    hidden and has nothing to redraw.
 * 3. The home root task is reordered back on top directly. A new transition would wait behind the
 *    sleep for about 120 ms, and without the translucent step this flashes black.
 *
 * This is an internal API used in an unintended way, so any update can break it. If this process
 * dies within the few milliseconds the flag is set, the flag stays until a later restore clears it,
 * which only keeps a hidden task alive behind recents.
 */
public final class HelperService extends Binder {
    private static final String TAG = "HomeSnap";
    // Shizuku's "destroy" call. Its docs give 16777114 for AIDL, which adds FIRST_CALL_TRANSACTION.
    private static final int TRANSACTION_DESTROY = 16777115;
    private static final int TRANSIT_SLEEP = 12;
    private static final int WINDOWING_MODE_UNDEFINED = 0;
    // Start at the original value until the app sends its saved preference.
    private volatile int cancelDelayMs = CancelDelay.DEFAULT_MS;
    private final AtomicInteger nextRequestId = new AtomicInteger();

    private final HomeGate gate = new HomeGate();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Object atm;
    private final Object organizer;
    private final Method startNewTransition;
    private final Method applyTransaction;
    private final Method getRootTaskInfo;
    private final Class<?> transaction;
    private final Method reorder;
    private final Method setForceTranslucent;
    private final Field tokenField;
    private final Field topActivityTypeField;

    // Written on binder threads, read on the handler thread.
    private volatile Object homeRootToken;
    private volatile Object recentsToken;

    private final Object cancelToken = new Object();
    private final Runnable clearTranslucent = this::clearTranslucent;

    private final StackMonitor monitor;

    public HelperService() throws ReflectiveOperationException {
        DiagnosticLog.event("helper_start dev=4b");
        atm = Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null);
        organizer = method(atm, "getWindowOrganizerController").invoke(atm);
        startNewTransition = method(organizer, "startNewTransition");
        applyTransaction = method(organizer, "applyTransaction");
        getRootTaskInfo = method(atm, "getRootTaskInfo");
        transaction = Class.forName("android.window.WindowContainerTransaction");
        Class<?> token = Class.forName("android.window.WindowContainerToken");
        reorder = transaction.getMethod("reorder", token, boolean.class, boolean.class);
        setForceTranslucent = transaction.getMethod("setForceTranslucent", token, boolean.class);
        tokenField = TaskInfo.class.getField("token");
        topActivityTypeField = TaskInfo.class.getField("topActivityType");

        monitor = new StackMonitor(atm, topActivityTypeField, this::restoreExposedHome);
        TaskStackListener listener = new TaskStackListener() {
            @Override
            public void onTaskMovedToFront(ActivityManager.RunningTaskInfo info) {
                monitor.front();
                onMovedToFront(info);
                monitor.request("front");
            }

            @Override public void onTaskStackChanged() { monitor.request("stack"); }
            @Override public void onTaskFocusChanged(int id, boolean focused) {
                if (focused) monitor.request("focus");
            }
            @Override public void onTaskRemoved(int id) {
                monitor.request("removed");
            }
        };
        method(atm, "registerTaskStackListener").invoke(atm, listener);
        monitor.request("start");
        Log.i(TAG, "listening");
        DiagnosticLog.event("listening");
    }

    @Override
    protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
        if (code == TRANSACTION_DESTROY) {
            System.exit(0);
        }
        if (code == RecorderBridge.READ) {
            return RecorderBridge.serve(data, reply, monitor);
        }
        if (code == CancelDelay.TRANSACTION_SET) {
            data.enforceInterface(CancelDelay.DESCRIPTOR);
            if (reply == null || data.dataAvail() != 8) return false;
            int value = data.readInt();
            if (!CancelDelay.valid(value)) return false;
            int wait = data.readInt();
            if (wait != 0 && (wait < 250 || wait > 2000)) return false;
            monitor.configure(wait);
            cancelDelayMs = value;
            DiagnosticLog.event("delay_applied delay_ms=" + value);
            reply.writeNoException();
            reply.writeInt(value);
            reply.writeInt(wait);
            return true;
        }
        return super.onTransact(code, data, reply, flags);
    }

    private void onMovedToFront(ActivityManager.RunningTaskInfo info) {
        HomeGate.Action action = HomeGate.Action.NONE;
        try {
            int activityType = topActivityTypeField.getInt(info);
            long frontTime = SystemClock.uptimeMillis();
            action = gate.onMovedToFront(activityType, frontTime);
            DiagnosticLog.at(frontTime, "front type=" + activityType + " action=" + action);
            Log.i(TAG, "front task=" + info.taskId + " type=" + activityType + " -> " + action);

            // Quick switch brings home up for a moment before the target app, so a later task wins.
            handler.removeCallbacksAndMessages(cancelToken);

            if (activityType == HomeGate.ACTIVITY_TYPE_RECENTS) {
                recentsToken = tokenField.get(info);
            }
            if (action == HomeGate.Action.CANCEL_ANIMATION) {
                // The launcher's own task sits inside the home root task, and that is what must move.
                Object homeRoot = getRootTaskInfo.invoke(atm, WINDOWING_MODE_UNDEFINED, HomeGate.ACTIVITY_TYPE_HOME);
                homeRootToken = tokenField.get(homeRoot);
                scheduleCancellation();
            } else if (action == HomeGate.Action.RESTORE_HOME) {
                handler.removeCallbacks(clearTranslucent);
                Object wct = newTransaction();
                reorder.invoke(wct, homeRootToken, true, true);
                setForceTranslucent.invoke(wct, recentsToken, false);
                applyTransaction.invoke(organizer, wct);
                DiagnosticLog.event("restore_applied front=" + frontTime);
            }
        } catch (ReflectiveOperationException e) {
            Log.e(TAG, action + " failed", e);
            DiagnosticLog.failure("front_" + action, e);
        }
    }

    private void restoreExposedHome(int expectedId) throws ReflectiveOperationException {
        TaskInfo home = (TaskInfo) getRootTaskInfo.invoke(atm, WINDOWING_MODE_UNDEFINED,
                HomeGate.ACTIVITY_TYPE_HOME);
        if (home == null || home.taskId != expectedId) throw new IllegalStateException();
        Object wct = newTransaction();
        reorder.invoke(wct, tokenField.get(home), true, true);
        applyTransaction.invoke(organizer, wct);
    }

    private void scheduleCancellation() {
        // Snapshot once. A subsequent change only applies to the next gesture.
        int delay = cancelDelayMs;
        int id = nextRequestId.incrementAndGet();
        long scheduled = SystemClock.uptimeMillis();
        long due = scheduled + delay;
        // Even zero goes through the handler. Never block the task listener on the transition.
        boolean queued = handler.postAtTime(() -> cancelAnimation(id, delay, due), cancelToken, due);
        DiagnosticLog.at(scheduled, (queued ? "cancel_scheduled" : "schedule_error")
                + " id=" + id + " delay_ms=" + delay + " due=" + due);
    }

    private void cancelAnimation(int id, int delay, long due) {
        try {
            // Recorded first: recents can come to the front before the call returns.
            long cancelTime = SystemClock.uptimeMillis();
            gate.onCanceled(cancelTime);
            // For when no restore follows, such as leaving recents for home. Must not beat a late restore.
            handler.postDelayed(clearTranslucent, HomeGate.RESTORE_WINDOW_MS);
            DiagnosticLog.at(cancelTime, "cancel_begin id=" + id + " delay_ms=" + delay
                    + " due=" + due);
            DiagnosticLog.sample(cancelTime, this::focusedRootType);

            Object wct = newTransaction();
            setForceTranslucent.invoke(wct, recentsToken, true);
            applyTransaction.invoke(organizer, wct);
            DiagnosticLog.event("translucent_applied");

            startNewTransition.invoke(organizer, TRANSIT_SLEEP, newTransaction());
            Log.i(TAG, "canceled");
            DiagnosticLog.event("cancel_returned");
        } catch (ReflectiveOperationException e) {
            Log.e(TAG, "cancel failed", e);
            DiagnosticLog.failure("cancel", e);
        }
    }

    private void clearTranslucent() {
        try {
            Object wct = newTransaction();
            setForceTranslucent.invoke(wct, recentsToken, false);
            applyTransaction.invoke(organizer, wct);
            Log.i(TAG, "cleared translucent");
            DiagnosticLog.event("fallback_clear_applied");
        } catch (ReflectiveOperationException e) {
            Log.e(TAG, "clear failed", e);
            DiagnosticLog.failure("clear", e);
        }
    }

    private int focusedRootType() throws ReflectiveOperationException {
        Object root = method(atm, "getFocusedRootTaskInfo").invoke(atm);
        return root == null ? -1 : topActivityTypeField.getInt(root);
    }

    private Object newTransaction() throws ReflectiveOperationException {
        return transaction.getConstructor().newInstance();
    }

    private static Method method(Object target, String name) {
        for (Method m : target.getClass().getMethods()) {
            if (m.getName().equals(name)) {
                return m;
            }
        }
        throw new IllegalStateException("No method " + name + " on " + target.getClass());
    }
}
