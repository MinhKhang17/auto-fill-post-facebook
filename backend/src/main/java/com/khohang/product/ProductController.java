package com.khohang.product;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;
import java.util.Map;

/** A2 · B1 B2 B3 B4 B5 */
@RestController
@RequestMapping("/api/products")
public class ProductController {

    private final ProductService service;

    public ProductController(ProductService service) {
        this.service = service;
    }

    /**
     * A2 · GET /api/products?status=READY&type=FOOD&q=com
     * Popup gọi với status=READY — khi đó chỉ trả sản phẩm vừa READY vừa qua readiness check.
     */
    @GetMapping
    public List<ProductDtos.ListItem> list(
            @RequestParam(required = false) ProductStatus status,
            @RequestParam(required = false) ProductType type,
            @RequestParam(required = false) String q) {
        return service.list(status, type, q);
    }

    /** B1 · GET /api/products/{id} */
    @GetMapping("/{id}")
    public ProductDtos.Detail get(@PathVariable Long id) {
        return service.get(id);
    }

    /** B2 · POST /api/products */
    @PostMapping
    public ResponseEntity<ProductDtos.Detail> create(@Valid @RequestBody ProductDtos.SaveRequest req) {
        ProductDtos.Detail created = service.create(req);
        return ResponseEntity.created(URI.create("/api/products/" + created.id())).body(created);
    }

    /** B3 · PUT /api/products/{id} */
    @PutMapping("/{id}")
    public ProductDtos.Detail update(@PathVariable Long id,
                                     @Valid @RequestBody ProductDtos.SaveRequest req) {
        return service.update(id, req);
    }

    /** B4 · DELETE /api/products/{id} — file ảnh chuyển sang _deleted, không xoá hẳn. */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }

    /** B5 · PUT /api/products/{id}/attributes — thay CẢ BỘ. */
    @PutMapping("/{id}/attributes")
    public Map<String, String> replaceAttributes(@PathVariable Long id,
                                                 @RequestBody Map<String, String> attrs) {
        return service.replaceAttributes(id, attrs);
    }
}
