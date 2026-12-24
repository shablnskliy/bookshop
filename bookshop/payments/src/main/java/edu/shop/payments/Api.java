package edu.shop.payments;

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

    record Charge(long amount_minor) {}
    record Result(String status) {}

    @Transactional
    @PutMapping("/payments/{id}")
    public Result pay(@PathVariable UUID id, @RequestBody Charge charge) {
        long amount = charge.amount_minor();
        if (amount <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid amount");
        var rows = db.queryForList("SELECT * FROM payments WHERE order_id=?", id);
        if (!rows.isEmpty()) {
            var row = rows.getFirst();
            if (!row.get("AMOUNT_MINOR").equals(amount))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Amount changed");
            return new Result((String) row.get("STATUS"));
        }
        db.update("INSERT INTO payments(id,order_id,amount_minor,status) VALUES(?,?,?,'pending')",
            UUID.randomUUID(),id,amount);
        String status = amount <= 25000 ? "succeeded" : "declined";
        int changed = db.update("""
            UPDATE payments SET status=?,version=version+1
            WHERE order_id=? AND status='pending' AND version=0
            """, status,id);
        if (changed != 1) throw new IllegalStateException("Payment conflict");
        System.out.println(id + " " + amount + " " + status);
        return new Result(status);
    }

    @GetMapping("/payments")
    List<Map<String,Object>> list() {
        return db.queryForList("SELECT * FROM payments");
    }
}
