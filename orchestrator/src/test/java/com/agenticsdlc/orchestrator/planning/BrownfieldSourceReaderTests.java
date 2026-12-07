package com.agenticsdlc.orchestrator.planning;

import com.agenticsdlc.orchestrator.exception.InvalidRequestException;
import com.agenticsdlc.orchestrator.exception.InvalidStateTransitionException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;

class BrownfieldSourceReaderTests {
    @TempDir Path root;
    private static final String JAVA = "src/main/java/demo/LinkService.java";
    private void write(String path, String data) throws Exception {
        Path file = root.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, data);
    }
    @Test void readsExactSelectedSourceAndRecordsHash() throws Exception {
        write(JAVA, "class LinkService {}\n");
        write("pom.xml", "<project/>");
        write(".env", "not selected");
        var reader = new BrownfieldSourceReader(root.toString(), "pom.xml," + JAVA);
        var snapshot = reader.read();
        assertEquals(2, snapshot.files().size());
        assertEquals("class LinkService {}\n", snapshot.files().get(1).content());
        assertEquals(64, snapshot.files().get(1).sha256().length());
        assertEquals(snapshot, new PlanJson().readSnapshot(new PlanJson().write(snapshot)));
        write(JAVA, "class LinkService { int x; }\n");
        assertNotEquals(snapshot.identities(), reader.read().identities());
    }
    @Test void rejectsUnconfiguredOrUnsafePaths() throws Exception {
        write(JAVA, "class LinkService {}");
        assertThrows(InvalidStateTransitionException.class, () -> new BrownfieldSourceReader("", "").read());
        for (String invalid : new String[]{"../secret.java", ".env", "src/main/resources/application.yml", JAVA+","+JAVA, "pom.xml", "/"+JAVA})
            assertThrows(InvalidRequestException.class, () -> new BrownfieldSourceReader(root.toString(), invalid).read());
    }
    @Test void rejectsOversizedSourceRatherThanSilentlyTruncating() throws Exception {
        write(JAVA, "a".repeat(16001));
        assertThrows(InvalidRequestException.class, () -> new BrownfieldSourceReader(root.toString(), JAVA).read());
    }
}
