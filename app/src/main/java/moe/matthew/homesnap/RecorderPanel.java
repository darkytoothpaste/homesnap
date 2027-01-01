package moe.matthew.homesnap;

import android.app.*;
import android.content.Intent;
import android.net.Uri;
import android.os.IBinder;
import android.widget.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;

final class RecorderPanel {
    static final int EXPORT = 419;
    private static final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Activity activity;
    private final App app;
    private final TextView summary, stack;
    private final Button history, export;
    private int request;
    private boolean saving;

    RecorderPanel(Activity activity, App app, LinearLayout column) {
        this.activity = activity;
        this.app = app;
        summary = new TextView(activity);
        summary.setTextSize(16);
        summary.setLineSpacing(0, 1.25f);
        int gap = Math.round(12 * activity.getResources().getDisplayMetrics().density);
        summary.setPadding(0, gap, 0, gap);
        column.addView(summary);
        stack = new TextView(activity);
        stack.setPadding(0, 0, 0, gap);
        column.addView(stack);
        LinearLayout row = new LinearLayout(activity);
        history = new Button(activity);
        history.setText("View history");
        history.setEnabled(false);
        Button refresh = new Button(activity);
        refresh.setText("Refresh");
        refresh.setOnClickListener(v -> refresh());
        row.addView(history, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(refresh, new LinearLayout.LayoutParams(0, -2, 1));
        column.addView(row);
        export = new Button(activity);
        export.setText("Export diagnostic ZIP");
        export.setEnabled(false);
        export.setOnClickListener(v -> new AlertDialog.Builder(activity)
                .setTitle("Save private diagnostics?")
                .setMessage("The ZIP includes app package names, task IDs, navigation times and incident logs. Choose a private location.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Choose location", (dialog, button) -> {
                    Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip")
                            .putExtra(Intent.EXTRA_TITLE, "HomeSnap-" + new SimpleDateFormat(
                                    "yyyyMMdd-HHmmss", Locale.US).format(new Date()) + ".zip");
                    try { activity.startActivityForResult(intent, EXPORT); }
                    catch (android.content.ActivityNotFoundException e) { toast("No document picker available"); }
                }).show());
        column.addView(export);
    }

    private String time(long millis) {
        return new SimpleDateFormat("dd MMM HH:mm:ss.SSS", Locale.getDefault()).format(new Date(millis));
    }

    void refresh() {
        int id = ++request;
        IBinder helper = app.diagnosticHelper();
        history.setEnabled(false);
        export.setEnabled(helper != null && !saving);
        stack.setText("");
        summary.setText(helper == null ? "Recorder unavailable · Helper disconnected" : "Reading stack history…");
        if (helper == null) return;
        io.execute(() -> {
            try {
                RecorderBridge.Stream stream = RecorderBridge.read(helper, false);
                RecorderSnapshot snapshot;
                try (InputStream input = stream.input()) { snapshot = RecorderSnapshot.parse(input); }
                activity.runOnUiThread(() -> {
                    if (activity.isDestroyed() || request != id) return;
                    var latest = snapshot.entries().get(0);
                    String state = stream.observed() > 0 ? "Recording"
                            : stream.observed() < 0 ? "Stack recording error" : "Awaiting first observation";
                    summary.setText(state + "  ·  " + snapshot.entries().size() + " / 100 stacks"
                            + "\nLast change  ·  " + time(latest.time())
                            + "\nSuspected incidents  ·  " + snapshot.incidents()
                            + "\nStack errors this session  ·  " + stream.errors());
                    stack.setText("Latest recorded stack\n" + latest.stack(5)
                            + (latest.risk() ? "\nRecents above Home · possible exposure" : ""));
                    history.setEnabled(true);
                    history.setOnClickListener(v -> showHistory(snapshot));
                });
            } catch (Exception failure) {
                activity.runOnUiThread(() -> {
                    if (id == request && !activity.isDestroyed())
                        summary.setText("History unavailable · Try Refresh after a Home gesture ("
                                + failure.getClass().getSimpleName() + ")");
                });
            }
        });
    }

    private void showHistory(RecorderSnapshot snapshot) {
        String[] items = new String[snapshot.entries().size()];
        for (int i = 0; i < items.length; i++) {
            var entry = snapshot.entries().get(i);
            StringJoiner order = new StringJoiner(" → ");
            for (String root : entry.roots().subList(0, Math.min(3, entry.roots().size())))
                order.add(entry.label(root));
            items[i] = time(entry.time()) + (entry.risk() ? "  ·  Risk" : "") + "\n" + order;
        }
        ListView list = new ListView(activity);
        list.setAdapter(new ArrayAdapter<String>(activity, android.R.layout.simple_list_item_1, items) {
            @Override public android.view.View getView(int i, android.view.View reused, android.view.ViewGroup parent) {
                TextView row = (TextView) super.getView(i, reused, parent);
                row.setSingleLine(false);
                row.setTextSize(15);
                int inset = Math.round(14 * activity.getResources().getDisplayMetrics().density);
                row.setPadding(inset, inset, inset, inset);
                row.setLayoutParams(new android.widget.AbsListView.LayoutParams(-1, -2));
                return row;
            }
        });
        list.setOnItemClickListener((p, v, index, id) -> {
            var entry = snapshot.entries().get(index);
            new AlertDialog.Builder(activity).setTitle(time(entry.time()))
                    .setMessage(entry.reason() + "  ·  Focus ID " + entry.focus() + "\n\n"
                            + entry.stack(12) + "\n\n" + String.join("\n", entry.roots()))
                    .setPositiveButton("Close", null).show();
        });
        new AlertDialog.Builder(activity).setTitle("History · Newest first")
                .setView(list).setPositiveButton("Close", null).show();
    }

    void export(Uri uri) {
        IBinder helper = app.diagnosticHelper();
        if (helper == null) { toast("Helper disconnected. Please retry."); return; }
        saving = true;
        export.setEnabled(false);
        export.setText("Saving…");
        io.execute(() -> {
            boolean success = false;
            try (InputStream input = RecorderBridge.read(helper, true).input();
                    OutputStream output = app.getContentResolver().openOutputStream(uri)) {
                if (output == null || input.transferTo(output) == 0) throw new IOException();
                success = true;
            } catch (Exception e) { success = false; }
            toast(success ? "Diagnostic ZIP saved" : "Export failed. Discard any incomplete file and retry.");
            activity.runOnUiThread(() -> {
                if (activity.isDestroyed()) return;
                saving = false;
                export.setText("Export diagnostic ZIP");
                refresh();
            });
        });
    }

    private void toast(String message) {
        activity.runOnUiThread(() -> Toast.makeText(app, message, Toast.LENGTH_LONG).show());
    }
}
