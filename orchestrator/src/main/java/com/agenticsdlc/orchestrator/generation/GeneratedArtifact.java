package com.agenticsdlc.orchestrator.generation;

import java.util.List;

public record GeneratedArtifact(List<File> files, List<String> limitations) {
    public GeneratedArtifact { files = List.copyOf(files); limitations = List.copyOf(limitations); }
    public record File(String path, String content) { }
    public record Identity(String path, String sha256, int bytes) { }
}
