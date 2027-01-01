package moe.matthew.homesnap;

/** Values accepted by the UI, diagnostic broadcast and Shizuku helper. */
final class CancelDelay {
    static final int DEFAULT_MS = 60;
    static final int MAX_MS = 60;
    static final int UNKNOWN = -1;
    static final int TRANSACTION_SET = 1;
    static final String DESCRIPTOR = "moe.matthew.homesnap.dev.CancelDelay";

    static boolean valid(int value) {
        return value >= 0 && value <= MAX_MS;
    }

    static int parse(String text) {
        if (text == null || !text.matches("[0-9]{1,2}")) return UNKNOWN;
        int value = Integer.parseInt(text);
        return valid(value) ? value : UNKNOWN;
    }

    private CancelDelay() {}
}
