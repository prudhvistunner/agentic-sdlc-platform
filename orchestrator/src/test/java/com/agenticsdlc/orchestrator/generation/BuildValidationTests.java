package com.agenticsdlc.orchestrator.generation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class BuildValidationTests {
    @TempDir Path root;
    @Test void fingerprintIsOrderIndependentAndContentBound() {
        var codec=new ArtifactCodec();
        var a=new GeneratedArtifact.File("pom.xml","first");
        var b=new GeneratedArtifact.File("README.md","readme");
        var initial=ReviewedSource.fingerprint(codec.manifest(new GeneratedArtifact(List.of(a,b),List.of())));
        assertEquals(initial,ReviewedSource.fingerprint(codec.manifest(new GeneratedArtifact(List.of(b,a),List.of()))));
        assertNotEquals(initial,ReviewedSource.fingerprint(codec.manifest(new GeneratedArtifact(List.of(new GeneratedArtifact.File("pom.xml","second"),b),List.of()))));
    }
    @Test void reviewedSnapshotReadsOnlyBaselinePaths() throws Exception {
        Files.writeString(root.resolve("pom.xml"),"reviewed");
        Files.writeString(root.resolve("secret.txt"),"excluded");
        var snapshot=ReviewedSource.read(root,new GeneratedArtifact(List.of(new GeneratedArtifact.File("pom.xml","original")),List.of()));
        assertEquals(List.of(new GeneratedArtifact.File("pom.xml","reviewed")),snapshot.files());
        assertThrows(com.agenticsdlc.orchestrator.exception.InvalidRequestException.class,()->ReviewedSource.read(root,new GeneratedArtifact(List.of(new GeneratedArtifact.File("README.md","missing")),List.of())));
    }
    @Test void reportsAggregateActualSuiteCounts() throws Exception {
        Files.writeString(root.resolve("TEST-A.xml"),"<testsuite tests='3' failures='1' errors='0' skipped='0'/>");
        Files.writeString(root.resolve("TEST-B.xml"),"<testsuite tests='2' failures='0' errors='0' skipped='1'/>");
        assertEquals(new LocalMavenValidation.Counts(5,1,0,1),LocalMavenValidation.reports(root));
    }
    @Test void reportsRejectDtdAndAbsentEvidenceIsNotSuccess() throws Exception {
        assertEquals(new LocalMavenValidation.Counts(0,0,0,0),LocalMavenValidation.reports(root));
        Files.writeString(root.resolve("TEST-malicious.xml"),"<!DOCTYPE testsuite SYSTEM 'file:///untrusted'><testsuite tests='1' failures='0' errors='0' skipped='0'/>");
        assertThrows(Exception.class,()->LocalMavenValidation.reports(root));
    }
}
