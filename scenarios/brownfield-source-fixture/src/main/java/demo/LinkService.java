package demo;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class LinkService {
    private final Map<String, String> links = new ConcurrentHashMap<>();

    public void save(String code, String destination) {
        links.put(code, destination);
    }

    public String resolve(String code) {
        return links.get(code);
    }
}
