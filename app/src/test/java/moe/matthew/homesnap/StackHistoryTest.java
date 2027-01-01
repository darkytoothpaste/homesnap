package moe.matthew.homesnap;

import static org.junit.Assert.*;
import java.nio.file.*;
import java.util.List;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import moe.matthew.homesnap.StackHistory.Root;
import moe.matthew.homesnap.StackHistory.State;

public class StackHistoryTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    Root home = new Root(1, 2, "home"), recents = new Root(2, 3, "overview");
    Root app = new Root(3, 1, "video");
    State risk = new State(List.of(app, recents, home), 3);
    State exposed = new State(List.of(recents, home), 2);

    @Test public void playbackAndRestartDoNotEvictHistory() throws Exception {
        Path dir = tmp.newFolder().toPath();
        StackHistory history = new StackHistory(dir);
        assertTrue(history.append(risk, "0"));
        for (int i = 1; i <= 500; i++) assertFalse(history.append(risk, i + " hours"));
        history = new StackHistory(dir);
        assertFalse(history.append(risk, "restart"));
        assertEquals(1, Files.readAllLines(dir.resolve("stacks.log")).size());
        assertTrue(history.append(exposed, "exit"));
    }

    @Test public void boundedHistoryAndPinnedOrigin() throws Exception {
        Path dir = tmp.newFolder().toPath();
        StackHistory history = new StackHistory(dir);
        history.append(risk, "original");
        for (int i = 4; i <= 120; i++)
            history.append(new State(List.of(app, recents, home, new Root(i, 1, "other")), 3), "" + i);
        history.append(exposed, "exit");
        List<String> lines = Files.readAllLines(dir.resolve("stacks.log"));
        assertEquals(100, lines.size());
        assertTrue(lines.get(99).startsWith("exit "));
        for (int i = 1; i <= 9; i++) assertEquals(i, new StackHistory(dir).capture("test"));
        assertEquals(8, dir.toFile().list((f,n) -> n.matches("incident-[0-7].log")).length);
        assertTrue(Files.readAllLines(dir.resolve("incident-1.log")).get(2).startsWith("original "));
    }

    @Test public void requiresOptInAndUninterruptedExposure() {
        assertFalse(exposed.mayRestore(risk, 0, 0, 2, 2));
        assertFalse(exposed.mayRestore(risk, 600, 0, 2, 2));
        assertFalse(exposed.mayRestore(risk, 600, 600, 2, 3));
        assertTrue(exposed.mayRestore(risk, 600, 600, 2, 2));
        assertFalse(new State(List.of(recents, home, app), 2).confirmed(risk));
        assertFalse(new State(List.of(recents, home), 1).confirmed(risk));
        assertFalse(exposed.confirmed(new State(List.of(app, home, recents), 3)));
        assertFalse(exposed.confirmed(null));
    }
}
