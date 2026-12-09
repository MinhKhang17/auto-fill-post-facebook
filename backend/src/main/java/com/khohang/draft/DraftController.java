package com.khohang.draft;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

/** A3 A6 — hai endpoint quan trọng nhất. */
@RestController
@RequestMapping("/api/drafts")
public class DraftController {

    private final DraftService service;

    public DraftController(DraftService service) {
        this.service = service;
    }

    /**
     * A3 · GET /api/drafts?productId=1&imageCount=4
     * Một request trả đủ: variants + selected + pool. Không có request thứ hai.
     */
    @GetMapping
    public DraftDtos.DraftResponse build(@RequestParam Long productId,
                                         @RequestParam(required = false) Integer imageCount) {
        return service.build(productId, imageCount);
    }

    /**
     * A6 · POST /api/drafts/confirm
     * Thiếu endpoint này thì usedCount không bao giờ tăng và ảnh sẽ lặp lại.
     */
    @PostMapping("/confirm")
    public DraftDtos.ConfirmResponse confirm(@Valid @RequestBody DraftDtos.ConfirmRequest req) {
        return service.confirm(req);
    }
}
