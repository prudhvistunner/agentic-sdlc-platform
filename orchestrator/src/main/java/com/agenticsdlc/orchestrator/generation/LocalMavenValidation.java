package com.agenticsdlc.orchestrator.generation;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.w3c.dom.Element;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

@Component
public class LocalMavenValidation {
    record Result(String status,Integer exitCode,int tests,int failures,int errors,int skipped,String reason,String workspace,String outputTail) {}
    record Counts(int tests,int failures,int errors,int skipped) {}
    private final String mavenHome;
    private final String cache;
    private final int timeout;
    public LocalMavenValidation(@Value("${AGENTIC_VALIDATION_MAVEN_HOME:}") String mavenHome,
             @Value("${AGENTIC_VALIDATION_MAVEN_REPO:}") String cache,
             @Value("${AGENTIC_VALIDATION_TIMEOUT_SECONDS:600}") int timeout) {
        this.mavenHome=mavenHome; this.cache=cache; this.timeout=Math.max(30,Math.min(timeout,900));
    }
    boolean configured(){return !mavenHome.isBlank() && Files.isRegularFile(Path.of(mavenHome,"bin","m2.conf"));}
    Result run(UUID id,GeneratedArtifact artifact) { return run(id,artifact,false); }
    Result runSecurityProbe(UUID id,GeneratedArtifact artifact) { return run(id,artifact,true); }
    private Result run(UUID id,GeneratedArtifact artifact,boolean securityProbe) {
        Path workspace=null; Process process=null; ExecutorService reader=null; Tail tail=new Tail();
        try {
            workspace=Files.createTempDirectory("agentic-build-"+id+"-").toAbsolutePath();
            Path project=Files.createDirectory(workspace.resolve("project"));
            Path home=Files.createDirectory(workspace.resolve("home"));
            Path settings=workspace.resolve("settings.xml");
            Files.writeString(settings,"<settings xmlns=\"http://maven.apache.org/SETTINGS/1.0.0\"/>");
            for(var f:artifact.files()) {
                if(!ArtifactCodec.validPath(f.path())) throw new IOException("Invalid path");
                Path dest=project.resolve(f.path()); Files.createDirectories(dest.getParent()); Files.writeString(dest,f.content(),StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW);
            }
            Path maven=Path.of(mavenHome).toAbsolutePath().normalize();
            Path boot;
            try(var files=Files.list(maven.resolve("boot"))) {
                boot=files.filter(p->p.getFileName().toString().matches("plexus-classworlds-[A-Za-z0-9.\\-]+\\.jar")).findFirst().orElseThrow();
            }
            String java=Path.of(System.getProperty("java.home"),"bin",System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win")?"java.exe":"java").toString();
            String repo=cache.isBlank()?workspace.resolve("repository").toString():Path.of(cache).toAbsolutePath().normalize().toString();
            List<String> cmd=new ArrayList<>(List.of(java,"-Duser.home="+home,"-Dmaven.home="+maven,"-Dmaven.conf="+maven.resolve("conf"),"-Dclassworlds.conf="+maven.resolve("bin/m2.conf"),
                    "-Dmaven.multiModuleProjectDirectory="+project,"-cp",boot.toString(),"org.codehaus.plexus.classworlds.launcher.Launcher",
                    "-B","-ntp","-s",settings.toString(),"-gs",settings.toString(),"-Dmaven.repo.local="+repo,"-Dstyle.color=never","clean"));
            if(securityProbe) { cmd.add("-Dtest=IndependentSecurityProbeTest"); cmd.add("test"); } else cmd.add("verify");
            ProcessBuilder pb=new ProcessBuilder(cmd).directory(project.toFile()).redirectErrorStream(true);
            var env=pb.environment(); var original=new HashMap<>(env); env.clear();
            for(var entry:original.entrySet()) if(Set.of("SYSTEMROOT","WINDIR","PATH","PATHEXT","COMSPEC","TEMP","TMP","TMPDIR","LANG").contains(entry.getKey().toUpperCase(Locale.ROOT))) env.put(entry.getKey(),entry.getValue());
            env.put("HOME",home.toString()); env.put("USERPROFILE",home.toString()); env.put("JAVA_HOME",System.getProperty("java.home"));
            process=pb.start(); process.getOutputStream().close();
            Process running=process; reader=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"validation-output");t.setDaemon(true);return t;});
            Future<?> drained=reader.submit(()->{try(var in=running.getInputStream()){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1)tail.add(b,n);}catch(IOException ignored){}});
            if(!process.waitFor(timeout,TimeUnit.SECONDS)) { stop(process); return result("FAILED",null,new Counts(0,0,0,0),"TIMEOUT",workspace,tail); }
            drained.get(5,TimeUnit.SECONDS);
            int exit=process.exitValue(); Counts counts=reports(project.resolve("target/surefire-reports"));
            boolean pass=exit==0 && counts.tests()>counts.skipped() && counts.failures()==0 && counts.errors()==0 && counts.skipped()==0
                    && Files.isDirectory(project.resolve("target"))
                    && (!securityProbe || (counts.tests()==5 && Files.isRegularFile(project.resolve("target/surefire-reports/TEST-com.example.shortener.IndependentSecurityProbeTest.xml"))));
            return result(pass?"PASSED":"FAILED",exit,counts,pass?null:exit!=0?"MAVEN_EXIT":"TEST_EVIDENCE_INCOMPLETE",workspace,tail);
        } catch(InterruptedException e) { Thread.currentThread().interrupt(); return result("INTERRUPTED",null,new Counts(0,0,0,0),"INTERRUPTED",workspace,tail); }
        catch(Exception e) { return result("FAILED",null,new Counts(0,0,0,0),"VALIDATION_ERROR_"+e.getClass().getSimpleName(),workspace,tail); }
        finally { if(process!=null && process.isAlive())stop(process); if(reader!=null)reader.shutdownNow(); }
    }
    private static Result result(String status,Integer exit,Counts c,String reason,Path workspace,Tail tail) {
        return new Result(status,exit,c.tests(),c.failures(),c.errors(),c.skipped(),reason,workspace==null?null:workspace.toString(),tail.text());
    }
    private static void stop(Process process){process.descendants().forEach(ProcessHandle::destroyForcibly);process.destroyForcibly();}
    static Counts reports(Path dir) throws Exception {
        int tests=0,failures=0,errors=0,skipped=0;
        if(!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS))return new Counts(0,0,0,0);
        var factory=DocumentBuilderFactory.newInstance(); factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD,""); factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA,"");
        try(var stream=Files.list(dir)) {
            var paths=stream.filter(p->p.getFileName().toString().startsWith("TEST-") && p.toString().endsWith(".xml")).limit(201).toList();
            if(paths.size()>200)throw new IOException("Too many reports");
            for(Path p:paths) {
                if(!Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS) || Files.size(p)>2_000_000)throw new IOException("Invalid report");
                Element e=factory.newDocumentBuilder().parse(p.toFile()).getDocumentElement();
                if(!e.getTagName().equals("testsuite"))throw new IOException("Invalid report root");
                tests=Math.addExact(tests,number(e,"tests"));failures=Math.addExact(failures,number(e,"failures"));errors=Math.addExact(errors,number(e,"errors"));skipped=Math.addExact(skipped,number(e,"skipped"));
            }
        }
        return new Counts(tests,failures,errors,skipped);
    }
    private static int number(Element e,String name) throws IOException {int n=Integer.parseInt(e.getAttribute(name));if(n<0)throw new IOException("Invalid count");return n;}
    private static final class Tail {
        private final byte[] data=new byte[16000];private int next,size;
        synchronized void add(byte[] b,int n){for(int i=0;i<n;i++){data[next]=b[i];next=(next+1)%data.length;size=Math.min(size+1,data.length);}}
        synchronized String text(){byte[] copy=new byte[size];int start=(next-size+data.length)%data.length;for(int i=0;i<size;i++)copy[i]=data[(start+i)%data.length];return new String(copy,StandardCharsets.UTF_8).replaceAll("[\\p{Cntrl}&&[^\\r\\n\\t]]", "");}
    }
}
