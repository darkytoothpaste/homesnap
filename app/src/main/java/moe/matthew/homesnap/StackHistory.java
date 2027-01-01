package moe.matthew.homesnap;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Confined to the stack worker. File order is observation order, even across clock changes. */
final class StackHistory {
    record Root(int id, int type, String pkg) {
        @Override public String toString() { return id + ":" + type + ":" + pkg; }
    }

    record State(List<Root> roots, int focus) {
        boolean starts(int a, int b) {
            return roots.size() >= 2 && roots.get(0).type == a && roots.get(1).type == b;
        }

        boolean risk() {
            return starts(1, 3) && roots.size() >= 3 && roots.get(2).type == 2;
        }

        boolean exposes(State previous) {
            return previous != null && previous.risk() && starts(3, 2)
                    && roots.subList(0, 2).equals(previous.roots.subList(1, 3));
        }

        boolean confirmed(State previous) {
            return exposes(previous) && focus == roots.get(0).id
                    && roots.stream().noneMatch(r -> r.id == previous.roots.get(0).id);
        }

        boolean mayRestore(State previous, int scheduled, int configured, long epoch, long latest) {
            return scheduled >= 250 && scheduled <= 2000 && scheduled == configured
                    && epoch == latest && confirmed(previous);
        }

        String key() { return "risk=" + risk() + " roots=" + roots; }
    }

    private final Path dir;
    private final Deque<String> history = new ArrayDeque<>();
    private int incidents;

    StackHistory(Path dir) throws IOException {
        this.dir = dir;
        if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) throw new IOException();
        Path path = dir.resolve("stacks.log");
        if (Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            for (String line : Files.readAllLines(path)) {
                history.add(line);
                if (history.size() > 100) history.removeFirst();
            }
        }
        Path count = dir.resolve("incident-count.log");
        if (Files.isRegularFile(count, LinkOption.NOFOLLOW_LINKS))
            incidents = Integer.parseInt(Files.readAllLines(count).get(0).trim());
    }

    boolean append(State state, String metadata) throws IOException {
        if (!history.isEmpty() && history.getLast().endsWith(" " + state.key())) return false;
        boolean entering = state.risk() && (history.isEmpty() || !history.getLast().contains(" risk=true "));
        List<String> next = new ArrayList<>(history);
        if (next.size() == 100) next.remove(0);
        next.add(metadata + " focus=" + state.focus + " " + state.key());
        if (entering) save("origin.log", next);
        save("stacks.log", next);
        history.clear();
        history.addAll(next);
        return true;
    }

    int capture(String detail) throws IOException {
        int id = incidents + 1;
        List<String> lines = new ArrayList<>();
        lines.add("incident=" + id + " " + detail);
        Path origin = dir.resolve("origin.log");
        if (Files.isRegularFile(origin, LinkOption.NOFOLLOW_LINKS)) {
            lines.add("origin");
            lines.addAll(Files.readAllLines(origin));
        }
        lines.add("recent");
        lines.addAll(history);
        save("incident-" + (id % 8) + ".log", lines);
        save("incident-count.log", List.of(Integer.toString(id)));
        return incidents = id;
    }

    private void save(String name, List<String> lines) throws IOException {
        Path tmp = dir.resolve(name + ".tmp");
        Files.write(tmp, lines, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING, LinkOption.NOFOLLOW_LINKS);
        Files.move(tmp, dir.resolve(name), StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING);
    }
}
