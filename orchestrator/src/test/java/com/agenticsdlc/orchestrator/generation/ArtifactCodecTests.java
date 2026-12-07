package com.agenticsdlc.orchestrator.generation;

import com.agenticsdlc.orchestrator.ai.AiExecutionException;
import org.junit.jupiter.api.Test;
import java.io.ByteArrayInputStream;
import java.util.*;
import java.util.zip.ZipInputStream;
import static org.junit.jupiter.api.Assertions.*;

class ArtifactCodecTests {
    private final ArtifactCodec codec = new ArtifactCodec();
    private final UUID correlation = UUID.randomUUID();
    private static final String VALID = """
        {"files":[{"path":"pom.xml","content":"<project/>"},
        {"path":"README.md","content":"Unverified prototype"},
        {"path":"src/main/java/demo/App.java","content":"package demo; class App {}"},
        {"path":"src/test/java/demo/AppTest.java","content":"package demo; class AppTest {}"}],
        "limitations":["Not built"]}
        """;
    @Test void validatesAndArchivesExactContent() throws Exception {
        var artifact=codec.parse(VALID,correlation);
        assertEquals(artifact,codec.read(codec.write(artifact),correlation));
        assertEquals(4,codec.manifest(artifact).size());
        assertEquals(64,codec.manifest(artifact).get(0).sha256().length());
        try(var zip=new ZipInputStream(new ByteArrayInputStream(codec.zip(artifact)))) {
            for(var file:artifact.files()) {
                assertEquals(file.path(),zip.getNextEntry().getName());
                assertEquals(file.content(),new String(zip.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));
            }
            assertNull(zip.getNextEntry());
        }
    }
    @Test void rejectsUnsafePathsAndDuplicates() {
        for(String path:List.of("../pom.xml","C:/pom.xml","/pom.xml","src/main/java/demo/CON.java",".github/workflows/build.yml","src/main/java/demo/../App.java"))
            assertThrows(AiExecutionException.class,()->codec.parse(VALID.replace("src/main/java/demo/App.java",path),correlation));
        assertThrows(AiExecutionException.class,()->codec.parse(VALID.replace("src/test/java/demo/AppTest.java","src/main/java/demo/app.java"),correlation));
    }
    @Test void rejectsIncompleteOrAmbiguousArtifacts() {
        assertThrows(AiExecutionException.class,()->codec.parse(VALID.replace("README.md","docs/guide.md"),correlation));
        assertThrows(AiExecutionException.class,()->codec.parse(VALID+"{}",correlation));
        assertThrows(AiExecutionException.class,()->codec.parse(VALID.replace("\"limitations\":[","\"files\":[],\"limitations\":["),correlation));
    }
}
