package com.agenticsdlc.orchestrator.generation;

import com.agenticsdlc.orchestrator.ai.*;
import com.fasterxml.jackson.core.*;
import com.fasterxml.jackson.databind.*;
import org.springframework.stereotype.Component;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.zip.*;

@Component
public class ArtifactCodec {
    private static final int MAX_BYTES = 220_000;
    private static final int MAX_FILES = 48;
    private final ObjectMapper mapper = new ObjectMapper(JsonFactory.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(8).maxStringLength(50_000).build()).build())
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    public GeneratedArtifact parse(String raw, UUID correlation) {
        try {
            require(raw != null && raw.getBytes(StandardCharsets.UTF_8).length <= MAX_BYTES);
            JsonNode root = mapper.readTree(raw);
            fields(root, "files", "limitations");
            JsonNode files = root.get("files");
            require(files.isArray() && files.size() >= 4 && files.size() <= MAX_FILES);
            Set<String> paths = new HashSet<>();
            List<GeneratedArtifact.File> result = new ArrayList<>();
            int total = 0;
            boolean main = false, test = false;
            for (JsonNode item : files) {
                fields(item, "path", "content");
                String path = string(item.get("path"), 200);
                require(validPath(path) && paths.add(path.toLowerCase(Locale.ROOT)));
                String content = string(item.get("content"), 50_000);
                require(content.chars().noneMatch(c -> c < 32 && c != '\n' && c != '\r' && c != '\t'));
                total += content.getBytes(StandardCharsets.UTF_8).length;
                require(total <= MAX_BYTES);
                main |= path.startsWith("src/main/java/");
                test |= path.startsWith("src/test/java/");
                result.add(new GeneratedArtifact.File(path, content));
            }
            require(paths.contains("pom.xml") && paths.contains("readme.md") && main && test);
            JsonNode limitations = root.get("limitations");
            require(limitations.isArray() && limitations.size() <= 12);
            List<String> notes = new ArrayList<>();
            for (JsonNode n : limitations) notes.add(string(n, 500));
            return new GeneratedArtifact(result, notes);
        } catch (Exception e) {
            throw new AiExecutionException(AiFailureCategory.INVALID_RESPONSE, correlation, null);
        }
    }
    static boolean validPath(String path) {
        if (path == null || !path.matches("[A-Za-z0-9_/-]+(?:\\.[A-Za-z0-9_-]+)*")) return false;
        for (String segment : path.split("/", -1)) {
            if (segment.isEmpty() || segment.length() > 100 || segment.matches("(?i)(CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])(?:\\..*)?")) return false;
        }
        if (path.equals("pom.xml") || path.equals("README.md")) return true;
        return path.matches("src/(main|test)/java/(?:[A-Za-z0-9_]+/)+[A-Za-z0-9_]+\\.java")
                || path.matches("src/(main|test)/resources/(?:application(?:-[A-Za-z0-9_-]+)?\\.(?:yml|yaml|properties)|(?:schema|data)\\.sql)")
                || path.matches("docs/[A-Za-z0-9_-]+\\.md");
    }
    private static void fields(JsonNode n, String... names) {
        require(n != null && n.isObject() && n.size() == names.length);
        for (String name : names) require(n.has(name));
    }
    private static String string(JsonNode n, int max) {
        require(n != null && n.isTextual());
        String value = n.textValue();
        require(!value.isBlank() && value.length() <= max && value.indexOf('\0') < 0);
        return value;
    }
    private static void require(boolean b) { if (!b) throw new IllegalArgumentException("Invalid artifact format"); }
    String write(GeneratedArtifact a) {
        try { return mapper.writeValueAsString(a); }
        catch (Exception e) { throw new IllegalStateException("Artifact serialization failed", e); }
    }
    GeneratedArtifact read(String raw, UUID correlation) { return parse(raw, correlation); }
    public List<GeneratedArtifact.Identity> manifest(GeneratedArtifact artifact) {
        return artifact.files().stream().map(f -> {
            byte[] bytes = f.content().getBytes(StandardCharsets.UTF_8);
            try { return new GeneratedArtifact.Identity(f.path(), HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)), bytes.length); }
            catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
        }).toList();
    }
    byte[] zip(GeneratedArtifact artifact) {
        try (ByteArrayOutputStream buffer = new ByteArrayOutputStream(); ZipOutputStream out = new ZipOutputStream(buffer, StandardCharsets.UTF_8)) {
            for (var file : artifact.files()) {
                out.putNextEntry(new ZipEntry(file.path()));
                out.write(file.content().getBytes(StandardCharsets.UTF_8));
                out.closeEntry();
            }
            out.finish();
            return buffer.toByteArray();
        } catch (IOException e) { throw new IllegalStateException("Artifact packaging failed", e); }
    }
}
