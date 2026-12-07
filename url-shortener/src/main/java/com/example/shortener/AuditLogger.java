package com.example.shortener;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
public class AuditLogger {

    public static final String LOGGER_NAME = "AUDIT";
    private static final Logger audit = LoggerFactory.getLogger(LOGGER_NAME);

    public void record(String action, String code, String outcome) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String actor = auth != null && auth.isAuthenticated() ? auth.getName() : "anonymous";
        record(actor, action, code, outcome);
    }

    public void record(String actor, String action, String code, String outcome) {
        audit.info("actor={} action={} code={} outcome={}", clean(actor), action, clean(code), outcome);
    }

    private static String clean(String value) {
        if (value == null) {
            return "-";
        }
        String s = value.length() > 32 ? value.substring(0, 32) : value;
        return s.replaceAll("[^A-Za-z0-9_.-]", "_");
    }
}
