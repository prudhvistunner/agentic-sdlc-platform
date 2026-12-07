package com.agenticsdlc.orchestrator.generation;

import com.agenticsdlc.orchestrator.exception.InvalidRequestException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;

final class ReviewedSource {
    private ReviewedSource() {}
    static GeneratedArtifact read(Path root,GeneratedArtifact baseline) {
        try {
            Path base=root.toAbsolutePath().normalize();
            if(!Files.isDirectory(base,LinkOption.NOFOLLOW_LINKS) || !base.toRealPath().equals(base)) throw new IOException();
            List<GeneratedArtifact.File> files=new ArrayList<>(); int total=0;
            for(var f:baseline.files()) {
                if(!ArtifactCodec.validPath(f.path())) throw new IOException();
                Path p=base.resolve(f.path()).normalize();
                if(!p.startsWith(base) || !p.toRealPath().equals(p) || !Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS)) throw new IOException();
                try(var in=Files.newInputStream(p,LinkOption.NOFOLLOW_LINKS)) {
                    byte[] bytes=in.readNBytes(50001);
                    if(bytes.length>50000 || (total+=bytes.length)>180000) throw new IOException();
                    String content=StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString();
                    if(content.isBlank() || content.chars().anyMatch(c->c<32 && c!='\n' && c!='\r' && c!='\t')) throw new IOException();
                    files.add(new GeneratedArtifact.File(f.path(),content));
                }
            }
            return new GeneratedArtifact(files,List.of("Operator-reviewed revision; source paths match original generation."));
        } catch(IOException | RuntimeException ex) { throw new InvalidRequestException("Cannot read bounded reviewed source; verify configured root and all generated file paths"); }
    }
    static String fingerprint(List<GeneratedArtifact.Identity> identities) {
        try {
            MessageDigest d=MessageDigest.getInstance("SHA-256");
            identities.stream().sorted(Comparator.comparing(GeneratedArtifact.Identity::path)).forEach(f->d.update((f.path()+"\n"+f.sha256()+"\n"+f.bytes()+"\n").getBytes(StandardCharsets.UTF_8)));
            return HexFormat.of().formatHex(d.digest());
        } catch(NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
}
