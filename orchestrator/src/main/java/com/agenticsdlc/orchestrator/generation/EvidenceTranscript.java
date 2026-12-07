package com.agenticsdlc.orchestrator.generation;

import com.agenticsdlc.orchestrator.exception.InvalidRequestException;
import java.util.*;
import java.util.regex.*;

/** Parses only the local LoadGenerator's documented six-line output. No commands are executed. */
final class EvidenceTranscript {
    record Result(int requests,int completed,int redirects,int notFound,int unexpected,double redirectP95) {
        boolean mixedPassed(int links,int rps,int seconds) {
            return links>=100_000 && rps>=100 && seconds>=60 && completed==requests && unexpected==0
                    && redirects>0 && redirectP95<100.0;
        }
    }
    private static final String NUM="([0-9]{1,10}(?:\\.[0-9]{1,6})?)";
    private static final Pattern COUNTS=Pattern.compile("requests=(\\d{1,9}) completed=(\\d{1,9})");
    private static final Pattern LAT=Pattern.compile("p50="+NUM+" ms p95="+NUM+" ms p99="+NUM+" ms max="+NUM+" ms");
    private static final Pattern STATUS=Pattern.compile("(-?\\d{1,3})=(\\d{1,9})");
    static Result parse(String transcript,int rps,int seconds) {
        if(transcript==null || transcript.length()>4000 || rps<1 || rps>1000 || seconds<1 || seconds>300) throw invalid();
        String[] lines=transcript.strip().split("\\R");
        if(lines.length!=6) throw invalid();
        Matcher c=match(COUNTS,lines[0]); int requests=Integer.parseInt(c.group(1)), completed=Integer.parseInt(c.group(2));
        if(requests!=rps*seconds || completed<1 || completed>requests) throw invalid();
        String row=lines[1].strip();
        if(!row.startsWith("statuses={") || !row.endsWith("}")) throw invalid();
        Map<Integer,Integer> statuses=new HashMap<>(); long count=0;
        for(String pair:row.substring(10,row.length()-1).split(",",-1)) {
            Matcher s=match(STATUS,pair); int code=Integer.parseInt(s.group(1)), n=Integer.parseInt(s.group(2));
            if((code!=-1 && (code<100 || code>599)) || n<1 || statuses.putIfAbsent(code,n)!=null) throw invalid();
            count+=n;
        }
        if(count!=requests) throw invalid();
        Matcher l=match(LAT,lines[2]); double p50=Double.parseDouble(l.group(1)),p95=Double.parseDouble(l.group(2)),p99=Double.parseDouble(l.group(3)),max=Double.parseDouble(l.group(4));
        if(!(p50<=p95 && p95<=p99 && p99<=max)) throw invalid();
        int unexpected=Integer.parseInt(match(Pattern.compile("unexpected responses=(\\d{1,9})"),lines[3]).group(1));
        double redirect=Double.parseDouble(match(Pattern.compile("redirect-only p95="+NUM+" ms"),lines[4]).group(1));
        int ok=statuses.getOrDefault(302,0), missing=statuses.getOrDefault(404,0);
        if(unexpected!=requests-completed || ok<1 || redirect>max || completed>ok+missing) throw invalid();
        boolean passed=unexpected==0 && completed==requests && redirect<100.0;
        if(!lines[5].strip().equals("p95 and response correctness target: "+(passed?"MET":"NOT MET"))) throw invalid();
        return new Result(requests,completed,ok,missing,unexpected,redirect);
    }
    private static Matcher match(Pattern p,String s){Matcher m=p.matcher(s.strip());if(!m.matches())throw invalid();return m;}
    private static InvalidRequestException invalid(){return new InvalidRequestException("Invalid or internally inconsistent LoadGenerator transcript");}
}
