package com.agenticsdlc.orchestrator.generation;

import com.agenticsdlc.orchestrator.model.TaskType;
import com.agenticsdlc.orchestrator.planning.PlanProposal;
import com.fasterxml.jackson.core.*;
import com.fasterxml.jackson.databind.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

final class TaskDraftCodec {
    private static final ObjectMapper JSON = new ObjectMapper(JsonFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(10).maxStringLength(50_000).build()).build())
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    record Patch(List<GeneratedArtifact.File> files,String notes) { Patch { files=List.copyOf(files); } }
    static Patch parse(String raw,TaskType type,Map<String,String> previous,Set<String> selected) {
        try {
            require(raw!=null && raw.getBytes(StandardCharsets.UTF_8).length<=220_000);
            var root=JSON.readTree(raw);require(root.isObject()&&root.size()==2&&root.has("files")&&root.has("notes"));
            var fs=root.get("files");require(fs.isArray()&&fs.size()<=20);
            String notes=string(root.get("notes"),1200);List<GeneratedArtifact.File> files=new ArrayList<>();Set<String> seen=new HashSet<>();
            for(var n:fs){require(n.isObject()&&n.size()==2&&n.has("path")&&n.has("content"));String p=string(n.get("path"),200),c=string(n.get("content"),50_000);
                require(ArtifactCodec.validPath(p)&&seen.add(p.toLowerCase(Locale.ROOT))&&allowed(type,p));
                require(c.chars().noneMatch(x->x<32&&x!='\t'&&x!='\r'&&x!='\n'));
                for(String old:previous.keySet())if(old.equalsIgnoreCase(p))require(old.equals(p)&&selected.contains(p));
                files.add(new GeneratedArtifact.File(p,c));
            }
            var result=new LinkedHashMap<>(previous);files.forEach(f->result.put(f.path(),f.content()));
            require(result.size()<=48&&result.values().stream().mapToLong(s->s.getBytes(StandardCharsets.UTF_8).length).sum()<=180_000);
            return new Patch(files,notes);
        }catch(Exception e){throw new IllegalArgumentException("Invalid or out-of-scope task patch");}
    }
    static Set<String> selection(String raw,Set<String> paths){
        try{require(raw!=null&&raw.length()<=6000);var n=JSON.readTree(raw);require(n.isObject()&&n.size()==1&&n.has("paths")&&n.get("paths").isArray());
            Set<String> result=new LinkedHashSet<>();for(var p:n.get("paths")){String s=string(p,200);require(paths.contains(s)&&result.add(s));}return result;
        }catch(Exception e){throw new IllegalArgumentException("Invalid context selection");}
    }
    static boolean allowed(TaskType type,String p){return switch(type){
        case IMPLEMENTATION -> true;
        case TESTING,SECURITY_VALIDATION -> p.startsWith("src/test/")||p.startsWith("docs/");
        case DOCUMENTATION -> p.equals("README.md")||p.startsWith("docs/");
        default -> false;
    };}
    static PlanProposal.Task next(List<PlanProposal.Task> tasks,Set<String> drafted){return tasks.stream().filter(t->t.type()!=TaskType.RELEASE_READINESS&&!drafted.contains(t.id())&&drafted.containsAll(t.dependsOn())).findFirst().orElse(null);}
    static String sha(String s){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
    private static String string(JsonNode n,int max){require(n!=null&&n.isTextual());String s=n.textValue();require(!s.isBlank()&&s.length()<=max&&s.indexOf('\0')<0);return s;}
    private static void require(boolean b){if(!b)throw new IllegalArgumentException();}
}
