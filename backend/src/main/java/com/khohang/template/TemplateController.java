package com.khohang.template;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;

/** B6 B7 B8 B9 B10 */
@RestController
@RequestMapping("/api")
public class TemplateController {

    private final TemplateService service;

    public TemplateController(TemplateService service) {
        this.service = service;
    }

    /** B6 · GET /api/templates/shared */
    @GetMapping("/templates/shared")
    public List<TemplateDtos.Item> listShared() {
        return service.listShared();
    }

    /** B7 · POST /api/products/{productId}/templates */
    @PostMapping("/products/{productId}/templates")
    public ResponseEntity<TemplateDtos.Item> createForProduct(
            @PathVariable Long productId,
            @Valid @RequestBody TemplateDtos.SaveRequest req) {
        TemplateDtos.Item created = service.create(productId, req);
        return ResponseEntity.created(URI.create("/api/templates/" + created.id())).body(created);
    }

    /** B7b · POST /api/templates — mẫu dùng chung, productId để NULL. */
    @PostMapping("/templates")
    public ResponseEntity<TemplateDtos.Item> createShared(
            @Valid @RequestBody TemplateDtos.SaveRequest req) {
        TemplateDtos.Item created = service.create(null, req);
        return ResponseEntity.created(URI.create("/api/templates/" + created.id())).body(created);
    }

    /** B8 · PUT /api/templates/{id} */
    @PutMapping("/templates/{id}")
    public TemplateDtos.Item update(@PathVariable Long id,
                                    @Valid @RequestBody TemplateDtos.SaveRequest req) {
        return service.update(id, req);
    }

    /** B9 · DELETE /api/templates/{id} */
    @DeleteMapping("/templates/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }

    /** B10 · POST /api/templates/preview — nhận title ĐANG GÕ, chưa lưu. */
    @PostMapping("/templates/preview")
    public TemplateDtos.PreviewResponse preview(
            @Valid @RequestBody TemplateDtos.PreviewRequest req) {
        return service.preview(req);
    }
}
