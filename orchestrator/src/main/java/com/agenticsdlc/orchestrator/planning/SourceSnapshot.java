package com.agenticsdlc.orchestrator.planning;

import java.util.List;

/** Exact, operator-selected source evidence used for a brownfield proposal. */
public record SourceSnapshot(List<SourceFile> files) {
    public SourceSnapshot { files = List.copyOf(files); }
    public record SourceFile(String path, String sha256, String content) { }
    public record FileIdentity(String path, String sha256) { }
    public List<FileIdentity> identities() {
        return files.stream().map(f -> new FileIdentity(f.path(), f.sha256())).toList();
    }
}
