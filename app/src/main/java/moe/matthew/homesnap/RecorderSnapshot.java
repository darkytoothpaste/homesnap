package moe.matthew.homesnap;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

record RecorderSnapshot(int incidents, List<Entry> entries) {
    record Entry(long time, String reason, String focus, boolean risk, List<String> roots) {
        String label(String root) {
            String[] fields = root.split(":", 3);
            if (fields.length != 3) return root;
            return switch (fields[1]) {
                case "2" -> fields[2].equals("com.teslacoilsw.launcher") ? "Nova" : "Home";
                case "3" -> "Recents";
                default -> fields[2].equals("moe.matthew.homesnap.dev") ? "HomeSnap" : fields[2];
            };
        }

        String stack(int limit) {
            StringBuilder result = new StringBuilder();
            for (int i = 0; i < Math.min(limit, roots.size()); i++) {
                String root = roots.get(i);
                if (i > 0) result.append('\n');
                result.append(i + 1).append(".  ").append(label(root));
                if (root.startsWith(focus + ":")) result.append("  ·  focused");
            }
            return result.toString();
        }
    }

    static RecorderSnapshot parse(InputStream input) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8));
        int count = Integer.parseInt(reader.readLine());
        List<Entry> rows = new ArrayList<>();
        for (String line; (line = reader.readLine()) != null;) {
            int index = line.indexOf(" roots=[");
            if (index < 0 || !line.endsWith("]")) throw new IOException();
            String[] fields = line.substring(0, index).split(" ");
            String focus = "";
            for (String field : fields) if (field.startsWith("focus=")) focus = field.substring(6);
            String tasks = line.substring(index + 8, line.length() - 1);
            rows.add(new Entry(Long.parseLong(fields[0]), fields[2], focus, line.contains(" risk=true "),
                    tasks.isEmpty() ? List.of() : Arrays.asList(tasks.split(", "))));
        }
        if (rows.isEmpty()) throw new IOException();
        Collections.reverse(rows);
        return new RecorderSnapshot(count, rows);
    }
}
