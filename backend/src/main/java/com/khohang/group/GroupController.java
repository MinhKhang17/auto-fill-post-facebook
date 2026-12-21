package com.khohang.group;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Danh sách nhóm Facebook để đăng nhiều nhóm. */
@RestController
@RequestMapping("/api/groups")
public class GroupController {

    private final GroupService service;

    public GroupController(GroupService service) {
        this.service = service;
    }

    /** GET /api/groups?enabled=true — enabled=true chỉ trả nhóm đang bật. */
    @GetMapping
    public List<GroupDtos.Item> list(@RequestParam(name = "enabled", defaultValue = "false") boolean enabledOnly) {
        return service.list(enabledOnly);
    }

    /** POST /api/groups/import — extension gửi danh sách vừa quét. */
    @PostMapping("/import")
    public GroupDtos.ImportResult importScraped(@Valid @RequestBody GroupDtos.ImportRequest req) {
        return service.importScraped(req.groups());
    }

    @PutMapping("/{id}")
    public GroupDtos.Item update(@PathVariable Long id, @Valid @RequestBody GroupDtos.UpdateRequest req) {
        return service.update(id, req);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }

    /** POST /api/groups/{id}/posted — gọi sau khi người dùng đã bấm Đăng trong nhóm. */
    @PostMapping("/{id}/posted")
    public GroupDtos.Quota posted(@PathVariable Long id, @RequestBody(required = false) GroupDtos.PostedRequest req) {
        return service.markPosted(id, req == null ? null : req.productId());
    }

    /** GET /api/groups/quota — giới hạn mỗi ngày và khoảng nghỉ giữa hai nhóm. */
    @GetMapping("/quota")
    public GroupDtos.Quota quota() {
        return service.quota();
    }
}
