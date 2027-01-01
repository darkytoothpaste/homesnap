package moe.matthew.homesnap;

import static org.junit.Assert.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import java.nio.file.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;

public class RecorderTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    private Path stacks, events;
    private StackHistory history;
    private final StackHistory.Root home = new StackHistory.Root(1, 2, "com.teslacoilsw.launcher");
    private final StackHistory.Root recent = new StackHistory.Root(2, 3, "launcher");
    private final StackHistory.Root app = new StackHistory.Root(3, 1, "video");

    @Before public void start() throws Exception {
        stacks = tmp.newFolder().toPath();
        events = tmp.newFolder().toPath();
        history = new StackHistory(stacks);
        history.append(new StackHistory.State(List.of(home, recent), 1), "101 20 front generation=1 orientation=1");
    }

    private RecorderSnapshot read() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        RecorderFiles.send(stacks, events, false, bytes);
        return RecorderSnapshot.parse(new ByteArrayInputStream(bytes.toByteArray()));
    }

    @Test public void existingHistoryWithoutIncidents() throws Exception {
        assertEquals(0, read().incidents());
        assertEquals("1.  Nova  ·  focused\n2.  Recents", read().entries().get(0).stack(5));
    }

    @Test public void showsNewestFirstWithFocusAndRisk() throws Exception {
        history.append(new StackHistory.State(List.of(app, recent, home), 3), "202 21 focus");
        history.capture("suspected");
        RecorderSnapshot data = read();
        assertEquals(1, data.incidents());
        assertEquals(2, data.entries().size());
        assertTrue(data.entries().get(0).risk());
        assertEquals(202, data.entries().get(0).time());
        assertEquals("1.  video  ·  focused", data.entries().get(0).stack(1));
    }

    @Test public void zipContainsOnlyKnownFiles() throws Exception {
        Files.write(stacks.resolve("not-a-log"), "private".getBytes());
        Files.write(events.resolve("events.log"), "hello".getBytes());
        Files.write(events.resolve("previous.log"), "older".getBytes());
        history.capture("candidate");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        RecorderFiles.send(stacks, events, true, bytes);
        Map<String,String> contents = new HashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            for (ZipEntry item; (item = zip.getNextEntry()) != null;)
                contents.put(item.getName(), new String(zip.readAllBytes()));
        }
        assertEquals(Set.of("stacks.log","incident-count.log","incident-1.log",
                "events.log","previous.log"), contents.keySet());
        assertEquals("hello", contents.get("events.log"));
        assertTrue(contents.get("incident-1.log").contains("candidate"));
    }

    @Test(expected=IOException.class) public void missingStacksFailsExport() throws Exception {
        RecorderFiles.send(tmp.newFolder().toPath(), events, true, new ByteArrayOutputStream());
    }
}
