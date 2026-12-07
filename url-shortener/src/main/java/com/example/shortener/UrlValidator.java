package com.example.shortener;

import java.net.URI;
import java.net.URISyntaxException;
import org.springframework.stereotype.Component;

@Component
public class UrlValidator {

    public static final int MAX_LENGTH = 2048;

    public void validate(String url) {
        if (url == null || url.isBlank()) {
            throw new InvalidRequestException("url is required");
        }
        if (url.length() > MAX_LENGTH) {
            throw new InvalidRequestException("url exceeds " + MAX_LENGTH + " characters");
        }
        URI uri;
        try {
            uri = new URI(url);
        } catch (URISyntaxException e) {
            throw new InvalidRequestException("url is not a valid URL");
        }
        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
            throw new InvalidRequestException("only http and https URLs are allowed");
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw new InvalidRequestException("url must contain a host");
        }
        if (uri.getUserInfo() != null) {
            throw new InvalidRequestException("credentials in url are not allowed");
        }
    }
}
