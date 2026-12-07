package com.agenticsdlc.orchestrator.governance;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
@Component
public class OperatorAccess {
    private final String token;
    public OperatorAccess(@Value("${agentic.governance.token:}") String token) { this.token=token; }
    public boolean configured(){ return token.length()>=32 && token.length()<=256 && !token.isBlank(); }
    public boolean permits(String presented){
        return configured() && presented!=null && presented.length()<=256 && MessageDigest.isEqual(
            token.getBytes(StandardCharsets.UTF_8), presented.getBytes(StandardCharsets.UTF_8));
    }
}
