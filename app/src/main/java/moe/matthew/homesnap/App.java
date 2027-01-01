package moe.matthew.homesnap;

import android.app.Application;
import android.content.ComponentName;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.SystemClock;
import android.util.Log;

import rikka.shizuku.Shizuku;

/** Keeps the helper running whenever it is switched on and Shizuku is available. */
public final class App extends Application {
    interface StateListener {
        void onStateChanged();
    }

    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_DELAY = "cancel_delay_ms";
    // Often while waiting, so the helper returns soon after Shizuku does following a reboot.
    private static final long CHECK_WHILE_WAITING_MS = 60_000;
    private static final long CHECK_WHILE_RUNNING_MS = 15 * 60_000;

    private SharedPreferences prefs;
    private Shizuku.UserServiceArgs helperArgs;
    private final HelperRecovery recovery = new HelperRecovery(Shizuku::getBinder,
            () -> Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED);
    private HelperConnection connection;
    private IBinder helperBinder;
    IBinder diagnosticHelper() {
        return status() == HelperRecovery.Status.ON ? helperBinder : null;
    }
    private int confirmedDelay = CancelDelay.UNKNOWN;
    private StateListener stateListener;

    // Ignore callbacks belonging to a previous Shizuku server.
    private final class HelperConnection implements ServiceConnection {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            if (this != connection) return;
            forgetHelper();
            if (binder != null && binder.pingBinder()) helperBinder = binder;
            recovery.onHelperConnectionChanged(helperBinder != null);
            applySettingsIfNeeded();
            onStateChanged();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            if (this != connection) return;
            forgetHelper();
            recovery.onHelperConnectionChanged(false);
            // Shizuku removes the old connection from its cache after this callback returns.
            getMainExecutor().execute(() -> {
                if (this == connection && isEnabled()) sync();
            });
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences("homesnap", MODE_PRIVATE);
        helperArgs = new Shizuku.UserServiceArgs(new ComponentName(this, HelperService.class))
                .daemon(true) // Keeps running when ColorOS kills this app.
                .processNameSuffix("helper")
                .version(BuildConfig.VERSION_CODE);

        Shizuku.addBinderReceivedListenerSticky(() -> {
            IBinder binder = Shizuku.getBinder();
            if (binder == null) return;
            if (recovery.onShizukuBinderChanged(binder)) {
                forgetHelper();
                connection = new HelperConnection();
            }
            sync();
        });
        Shizuku.addBinderDeadListener(() -> {
            if (Shizuku.getBinder() != null) return; // A newer server already arrived.
            recovery.onShizukuBinderChanged(null);
            forgetHelper();
            connection = null;
            onStateChanged();
        });
        Shizuku.addRequestPermissionResultListener((requestCode, grantResult) -> sync());
    }

    boolean isEnabled() {
        return prefs.getBoolean(KEY_ENABLED, false);
    }

    boolean autoRestore() {
        return prefs.getBoolean("restore_exposed_recents", false);
    }

    int restoreWait() {
        int wait = prefs.getInt("restore_wait_ms", 600);
        return wait >= 250 && wait <= 2000 ? wait : 600;
    }

    void configureRestore(boolean enabled, int wait) {
        if (wait < 250 || wait > 2000) return;
        prefs.edit().putBoolean("restore_exposed_recents", enabled)
                .putInt("restore_wait_ms", wait).apply();
        confirmedDelay = CancelDelay.UNKNOWN;
        sync();
    }

    int savedDelayMs() {
        int value = prefs.getInt(KEY_DELAY, CancelDelay.DEFAULT_MS);
        return CancelDelay.valid(value) ? value : CancelDelay.DEFAULT_MS;
    }

    int activeDelayMs() {
        return status() == HelperRecovery.Status.ON ? confirmedDelay : CancelDelay.UNKNOWN;
    }

    void setDelayMs(int delay) {
        if (!CancelDelay.valid(delay)) throw new IllegalArgumentException("Delay outside 0–60 ms");
        prefs.edit().putInt(KEY_DELAY, delay).apply();
        // An explicit Apply must get a fresh acknowledgement, even for the same value.
        confirmedDelay = CancelDelay.UNKNOWN;
        if (isEnabled()) sync();
        else if (stateListener != null) stateListener.onStateChanged();
    }

    private void forgetHelper() {
        helperBinder = null;
        confirmedDelay = CancelDelay.UNKNOWN;
    }

    // The helper lives in another process and may outlive this Application.
    private void applySettingsIfNeeded() {
        if (helperBinder == null || status() != HelperRecovery.Status.ON) return;
        int delay = savedDelayMs();
        if (confirmedDelay == delay) return;
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(CancelDelay.DESCRIPTOR);
            data.writeInt(delay);
            data.writeInt(autoRestore() ? restoreWait() : 0);
            if (!helperBinder.transact(CancelDelay.TRANSACTION_SET, data, reply, 0)) return;
            reply.readException();
            if (reply.dataAvail() == 8 && reply.readInt() == delay
                    && reply.readInt() == (autoRestore() ? restoreWait() : 0)) confirmedDelay = delay;
        } catch (RemoteException | RuntimeException failure) {
            Log.w("HomeSnap", "Helper did not confirm delay", failure);
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    void setEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply();
        recovery.onUserToggle(enabled, stateListener != null);
        sync();
    }

    HelperRecovery.Status status() {
        return recovery.status(isEnabled());
    }

    void setStateListener(StateListener listener) {
        stateListener = listener;
        if (listener == null) recovery.onActivityPaused();
    }

    void sync() {
        boolean enabled = isEnabled();
        HelperRecovery.Action action = HelperRecovery.Action.NONE;
        try {
            action = recovery.nextAction(enabled, SystemClock.elapsedRealtime());
            switch (action) {
                case REQUEST_PERMISSION -> Shizuku.requestPermission(0);
                case BIND -> Shizuku.bindUserService(helperArgs, connection);
                case UNBIND -> {
                    Shizuku.unbindUserService(helperArgs, connection, true);
                    forgetHelper();
                    recovery.onHelperUnbound();
                }
                case NONE -> { }
            }
        } catch (RuntimeException failure) {
            recovery.onShizukuFailure(action, failure);
            String operation = action == HelperRecovery.Action.NONE ? "permission check" : action.name();
            Log.w("HomeSnap", "Shizuku failed during " + operation, failure);
        }
        applySettingsIfNeeded();
        onStateChanged();
    }

    private void onStateChanged() {
        if (isEnabled()) {
            boolean running = status() == HelperRecovery.Status.ON;
            HelperCheckJob.schedule(this, running ? CHECK_WHILE_RUNNING_MS : CHECK_WHILE_WAITING_MS);
        } else {
            HelperCheckJob.cancel(this);
        }
        if (stateListener != null) {
            stateListener.onStateChanged();
        }
    }
}
