package moe.matthew.homesnap;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Separate from RECOVER. Reports success only after the running helper replies. */
public final class DelayReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!(context.getPackageName() + ".SET_CANCEL_DELAY").equals(intent.getAction())) return;
        int delay = intent.getIntExtra("delay_ms", CancelDelay.UNKNOWN);
        if (!CancelDelay.valid(delay)) {
            setResult(2, "invalid delay", null);
            return;
        }
        App app = (App) context.getApplicationContext();
        app.setDelayMs(delay);
        if (app.activeDelayMs() == delay) {
            setResult(0, "applied=" + delay, null);
        } else {
            setResult(1, "pending=" + delay, null);
        }
    }
}
