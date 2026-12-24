package edu.shop.notifications;

import java.util.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
class Api {
    private final JdbcTemplate db;

    Api(JdbcTemplate db) {
        this.db = db;
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<?> error(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode())
            .body(Map.of("code", e.getStatusCode().value(), "message", e.getReason()));
    }

    @GetMapping("/health")
    String health() {
        return "ok";
    }

    record Notice(String status) {}

    @PutMapping("/messages/{id}")
    synchronized void send(@PathVariable UUID id, @RequestBody Notice notice) {
        var existing = db.queryForList("SELECT status FROM messages WHERE order_id=?",String.class,id);
        if (!existing.isEmpty()) {
            if (!existing.getFirst().equals(notice.status()))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Message changed");
            return;
        }
        if (!"paid".equals(notice.status()) && !"cancelled".equals(notice.status()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid status");
        db.update("INSERT INTO messages VALUES(?,?)", id,notice.status());
        System.out.println("demo: заказ " + id + " — " + notice.status());
    }

    @GetMapping("/messages")
    List<Map<String,Object>> list() {
        return db.queryForList("SELECT * FROM messages");
    }
}
