package edu.shop.inventory;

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

    record Reserve(int qty) {}
    record Result(boolean reserved, int price) {}

    @GetMapping("/stock")
    Map<String,Integer> stock() {
        return Map.of("available", db.queryForObject("SELECT available FROM stock", Integer.class));
    }

    @Transactional
    @PutMapping("/reservations/{id}")
    public Result reserve(@PathVariable UUID id, @RequestBody Reserve body) {
        int qty = body.qty();
        if (qty < 1) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid qty");
        // Сериализуем операции по единственному товару.
        int available = db.queryForObject("SELECT available FROM stock FOR UPDATE", Integer.class);
        var rows = db.queryForList("SELECT * FROM reservations WHERE id=?", id);
        if (!rows.isEmpty()) {
            var row = rows.getFirst();
            if (!row.get("QTY").equals(qty))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Quantity changed");
            return new Result(Set.of("reserved","shipped").contains(row.get("STATUS")), 12500);
        }
        boolean ok = available >= qty;
        if (ok) db.update("UPDATE stock SET available=available-?", qty);
        db.update("INSERT INTO reservations VALUES(?,?,?)", id, qty, ok ? "reserved" : "rejected");
        System.out.println(id + " reserved=" + ok);
        return new Result(ok, 12500);
    }

    @Transactional
    @DeleteMapping("/reservations/{id}")
    public void release(@PathVariable UUID id) {
        db.queryForObject("SELECT available FROM stock FOR UPDATE", Integer.class);
        if (transition(id, "released")) {
            db.update("UPDATE stock SET available=available+(SELECT qty FROM reservations WHERE id=?)", id);
        }
    }

    @Transactional
    @PutMapping("/shipments/{id}")
    public void ship(@PathVariable UUID id) {
        transition(id, "shipped");
    }

    private boolean transition(UUID id, String target) {
        if (db.update("UPDATE reservations SET status=? WHERE id=? AND status='reserved'", target,id)==1) {
            System.out.println(id + " " + target);
            return true;
        }
        if (db.queryForObject("SELECT COUNT(*) FROM reservations WHERE id=? AND status=?", Integer.class,id,target)==0)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Invalid reservation");
        return false;
    }
}
