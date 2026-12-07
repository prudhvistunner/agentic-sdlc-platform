package com.agenticsdlc.orchestrator.planning;

import com.agenticsdlc.orchestrator.exception.InvalidRequestException;
import com.agenticsdlc.orchestrator.exception.InvalidStateTransitionException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

@Component
public class BrownfieldSourceReader {
    private static final int MAX_FILES = 8;
    private static final int MAX_TOTAL_BYTES = 16000;
    private final String root;
    private final String selected;

    public BrownfieldSourceReader(@Value("${agentic.brownfield.root:}") String root,
            @Value("${agentic.brownfield.files:}") String selected) {
        this.root = root;
        this.selected = selected;
    }

    public SourceSnapshot read() {
        if (root.isBlank() || selected.isBlank())
            throw new InvalidStateTransitionException("Brownfield planning requires operator-selected source files");
        try {
            Path base = Path.of(root).toAbsolutePath().normalize();
            if (!Files.isDirectory(base, LinkOption.NOFOLLOW_LINKS) || !base.toRealPath().equals(base)) throw invalid();
            String[] names = selected.split(",", -1);
            if (names.length > MAX_FILES) throw invalid();
            Set<String> seen = new HashSet<>();
            List<SourceSnapshot.SourceFile> files = new ArrayList<>();
            int remaining = MAX_TOTAL_BYTES;
            boolean hasJava = false;
            for (String raw : names) {
                String name = raw.strip();
                if (name.length() > 240 || !name.matches("[A-Za-z0-9_./-]+") || name.startsWith("/")
                        || name.contains("..") || !seen.add(name)) throw invalid();
                boolean java = name.startsWith("src/main/java/") && name.endsWith(".java");
                if (!java && !name.equals("pom.xml")) throw invalid();
                Path path = base;
                for (Path part : Path.of(name)) {
                    path = path.resolve(part);
                    if (Files.isSymbolicLink(path)) throw invalid();
                }
                if (!path.normalize().startsWith(base) || !path.toRealPath().equals(path)
                        || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw invalid();
                byte[] bytes;
                try (var stream = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
                    bytes = stream.readNBytes(remaining + 1);
                }
                if (bytes.length == 0 || bytes.length > remaining) throw invalid();
                remaining -= bytes.length;
                String content = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
                if (content.isBlank() || content.indexOf('\0') >= 0) throw invalid();
                files.add(new SourceSnapshot.SourceFile(name, HexFormat.of().formatHex(
                        MessageDigest.getInstance("SHA-256").digest(bytes)), content));
                hasJava |= java;
            }
            if (!hasJava) throw invalid();
            return new SourceSnapshot(files);
        } catch (IOException | IllegalArgumentException | NoSuchAlgorithmException ex) {
            throw invalid();
        }
    }
    private static InvalidRequestException invalid() {
        return new InvalidRequestException("Invalid brownfield source selection, unreadable file, or source budget exceeded");
    }
}
