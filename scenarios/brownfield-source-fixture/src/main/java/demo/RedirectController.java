package demo;

import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
public class RedirectController {
    private final LinkService links;
    public RedirectController(LinkService links) { this.links = links; }

    @GetMapping("/{code}")
    public ResponseEntity<Void> redirect(@PathVariable String code) {
        String destination = links.resolve(code);
        return destination == null ? ResponseEntity.notFound().build()
                : ResponseEntity.status(302).location(URI.create(destination)).build();
    }
}
