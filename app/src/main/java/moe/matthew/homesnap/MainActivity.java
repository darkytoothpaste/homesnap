package moe.matthew.homesnap;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

public final class MainActivity extends Activity implements App.StateListener {
    private App app;
    private TextView status;
    private RecorderPanel panel;
    private TextView delayStatus;
    private EditText delayInput;
    private int displayedDelay = CancelDelay.UNKNOWN;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        app = (App) getApplication();

        Switch toggle = new Switch(this);
        toggle.setText("Skip the wait on the home gesture");
        toggle.setChecked(app.isEnabled());
        toggle.setOnCheckedChangeListener((view, checked) -> app.setEnabled(checked));

        status = new TextView(this);
        TextView title = new TextView(this);
        title.setText("Cancellation delay");
        title.setTextSize(21);
        delayStatus = new TextView(this);
        delayInput = new EditText(this);
        delayInput.setId(android.R.id.edit);
        delayInput.setSingleLine(true);
        delayInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        delayInput.setHint("0–60 ms");
        title.setLabelFor(delayInput.getId());
        delayInput.setImeOptions(EditorInfo.IME_ACTION_DONE);
        delayInput.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            applyInput();
            return false;
        });
        Button apply = new Button(this);
        apply.setText("Apply");
        apply.setOnClickListener(view -> applyInput());
        Button reset = new Button(this);
        reset.setText("Reset to 60 ms");
        reset.setOnClickListener(view -> saveDelay(CancelDelay.DEFAULT_MS));
        LinearLayout controls = new LinearLayout(this);
        controls.addView(delayInput, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        controls.addView(apply);
        TextView help = new TextView(this);
        help.setText("Choose a whole number from 0 to 60 ms. Changes apply to the next gesture. "
                + "Short delays may interrupt quick switching between apps.");

        int padding = Math.round(24 * getResources().getDisplayMetrics().density);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(padding, padding, padding, padding);
        column.addView(toggle);
        column.addView(status);
        title.setPadding(0, padding, 0, padding / 3);
        column.addView(title);
        column.addView(delayStatus);
        column.addView(controls);
        column.addView(reset);
        help.setPadding(0, padding / 2, 0, 0);
        column.addView(help);

        TextView history = new TextView(this);
        history.setPadding(0, padding, 0, padding / 3);
        history.setTextSize(21);
        history.setText("Recents diagnostics");
        column.addView(history);
        TextView info = new TextView(this);
        info.setText("While HomeSnap is on, the helper saves the last 100 distinct task stacks "
                + "locally, including package names and task IDs. Suspected incidents are saved separately.");
        column.addView(info);
        panel = new RecorderPanel(this, app, column);
        Switch restore = new Switch(this);
        restore.setText("Automatically return Home (experimental)");
        restore.setChecked(app.autoRestore());
        restore.setOnCheckedChangeListener((v, on) -> app.configureRestore(on, app.restoreWait()));
        column.addView(restore);
        TextView warning = new TextView(this);
        warning.setText("Leave off for observation. Enabling this may interrupt intentional Recents use.");
        column.addView(warning);
        EditText wait = new EditText(this);
        wait.setInputType(InputType.TYPE_CLASS_NUMBER);
        wait.setText(Integer.toString(app.restoreWait()));
        wait.setContentDescription("Recovery wait in milliseconds");
        column.addView(wait);
        Button save = new Button(this);
        save.setText("Save recovery wait (250–2000 ms)");
        save.setOnClickListener(v -> {
            int value;
            try {
                value = Integer.parseInt(wait.getText().toString());
            } catch (NumberFormatException e) {
                value = -1;
            }
            if (value < 250 || value > 2000) {
                wait.setError("Enter 250 to 2000 ms");
                return;
            }
            app.configureRestore(restore.isChecked(), value);
            wait.clearFocus();
        });
        column.addView(save);

        FrameLayout root = new FrameLayout(this);
        root.setFitsSystemWindows(true);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(column);
        root.addView(scroll);
        setContentView(root);
    }

    private void applyInput() {
        int delay = CancelDelay.parse(delayInput.getText().toString());
        if (!CancelDelay.valid(delay)) {
            delayInput.setError("Enter a whole number from 0 to 60");
            return;
        }
        saveDelay(delay);
    }

    private void saveDelay(int delay) {
        displayedDelay = CancelDelay.UNKNOWN;
        app.setDelayMs(delay);
    }

    @Override
    protected void onResume() {
        super.onResume();
        app.setStateListener(this);
        app.sync();
    }

    @Override
    protected void onPause() {
        super.onPause();
        app.setStateListener(null);
    }

    @Override
    protected void onActivityResult(int request, int result, android.content.Intent data) {
        super.onActivityResult(request, result, data);
        if (request == RecorderPanel.EXPORT && result == RESULT_OK && data != null
                && data.getData() != null) panel.export(data.getData());
    }

    @Override
    public void onStateChanged() {
        status.setText(statusText());
        panel.refresh();
        int saved = app.savedDelayMs();
        if (displayedDelay != saved) {
            delayInput.setError(null);
            delayInput.setText(Integer.toString(saved));
            delayInput.setSelection(delayInput.length());
            displayedDelay = saved;
        }
        delayStatus.setText(app.activeDelayMs() == saved
                ? "Active delay  ·  " + saved + " ms"
                : "Saved " + saved + " ms  ·  Waiting for the helper");
    }

    private String statusText() {
        return switch (app.status()) {
            case OFF -> "Off.";
            case STOP_UNCONFIRMED -> "Could not confirm the helper stopped. Reopen HomeSnap when Shizuku is ready.";
            case WAITING_FOR_SHIZUKU -> "Waiting for Shizuku. Check that it is running and connected.";
            case PERMISSION_REQUIRED -> "Allow HomeSnap when Shizuku asks. If it doesn't ask, allow it in the Shizuku app.";
            case STARTING -> "Starting...";
            case ON -> "On.";
        };
    }
}
