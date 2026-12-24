package edu.shop.orders;

import java.util.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.client.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import java.sql.ResultSet;
import java.sql.SQLException;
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

    record Create(String request_id, int qty) {}
    record Order(UUID order_id, int qty, String status, long amount_minor, String reason, int version) {}
    record Reservation(boolean reserved, int price) {}
    record Payment(String status) {}

    private static final String STOCK = "http://127.0.0.1:8081";
    private static final String PAY = "http://127.0.0.1:8082/payments/";
    private static final String MSG = "http://127.0.0.1:8083/messages/";
    private static final Set<String> STATES = Set.of("draft","reserving","awaiting_payment",
        "payment_unknown","releasing","paid","cancelled");
    private final RestClient http = client();

    private RestClient client() {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(1000);
        factory.setReadTimeout(2000);
        return RestClient.builder().requestFactory(factory).build();
    }

    private Order read(ResultSet rs, int index) throws SQLException {
        return new Order(rs.getObject("id", UUID.class), rs.getInt("qty"), rs.getString("status"),
            rs.getLong("amount_minor"), rs.getString("reason"), rs.getInt("version"));
    }

    @GetMapping("/orders/{id}")
    Order get(@PathVariable UUID id) {
        return db.query("SELECT * FROM orders WHERE id=?",this::read,id).stream().findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,"Order not found"));
    }

    @GetMapping("/orders")
    List<Order> list(@RequestParam(defaultValue="") String status,
                     @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="10") int size) {
        if (page<0 || size<1 || size>50 || (!status.isEmpty() && !STATES.contains(status)))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid filter or page");
        return db.query("""
            SELECT * FROM orders WHERE (?='' OR status=?) ORDER BY seq DESC LIMIT ? OFFSET ?
            """,this::read,status,status,size,(long)page*size);
    }

    @PostMapping("/orders")
    synchronized ResponseEntity<Order> create(@RequestBody Create body) {
        if (body.qty()<1 || body.request_id()==null || body.request_id().isBlank())
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Check request_id and qty");
        var old = db.query("SELECT * FROM orders WHERE request_id=?",this::read,body.request_id());
        if (!old.isEmpty()) {
            if (old.getFirst().qty()!=body.qty()) throw conflict();
            return ResponseEntity.ok(old.getFirst());
        }
        UUID id = UUID.randomUUID();
        db.update("INSERT INTO orders(id,request_id,qty) VALUES(?,?,?)",id,body.request_id(),body.qty());
        return ResponseEntity.status(201).body(get(id));
    }

    private ResponseStatusException conflict() {
        return new ResponseStatusException(HttpStatus.CONFLICT,"Order conflict");
    }

    private Order move(Order o, String target, long amount, String reason) {
        int count = db.update("""
            UPDATE orders SET status=?, amount_minor=?, reason=?, version=version+1
            WHERE id=? AND status=? AND version=?
            """,target,amount,reason,o.order_id(),o.status(),o.version());
        Order current = get(o.order_id());
        if (count==0 && !current.status().equals(target)) throw conflict();
        System.out.println(o.order_id()+" "+current.status());
        return current;
    }

    @PostMapping("/orders/{id}/cancel")
    synchronized ResponseEntity<Order> cancel(@PathVariable UUID id) {
        Order o = get(id);
        if (o.status().equals("draft")) o = move(o,"cancelled",0,"customer_cancelled");
        if (!o.status().equals("cancelled")) throw conflict();
        return finish(o);
    }

    // В демо один экземпляр Orders. Повторный confirm продолжает с сохранённого шага.
    @PostMapping("/orders/{id}/confirm")
    synchronized ResponseEntity<Order> confirm(@PathVariable UUID id) {
        Order o = get(id);
        if (o.status().equals("cancelled")) throw conflict();
        try {
            if (o.status().equals("draft")) o = move(o,"reserving",0,null);
            if (o.status().equals("reserving")) {
                Reservation r = http.put().uri(STOCK+"/reservations/"+id).body(Map.of("qty",o.qty()))
                    .retrieve().body(Reservation.class);
                if (!r.reserved()) return finish(move(o,"cancelled",0,"out_of_stock"));
                o = move(o,"awaiting_payment",(long)o.qty()*r.price(),null);
            }
            if (o.status().equals("awaiting_payment") || o.status().equals("payment_unknown")) {
                Payment p = http.put().uri(PAY+id).body(Map.of("amount_minor",o.amount_minor()))
                    .retrieve().body(Payment.class);
                switch (p.status()) {
                    case "succeeded" -> o = move(o,"paid",o.amount_minor(),null);
                    case "declined" -> o = move(o,"releasing",o.amount_minor(),"payment_declined");
                    default -> throw new RestClientException("Unknown payment result");
                }
            }
            if (o.status().equals("releasing")) {
                http.delete().uri(STOCK+"/reservations/"+id).retrieve().toBodilessEntity();
                o = move(o,"cancelled",o.amount_minor(),o.reason());
            }
            return finish(o);
        } catch (RestClientException ex) {
            if (o.status().equals("awaiting_payment"))
                o = move(o,"payment_unknown",o.amount_minor(),"check_payment");
            return ResponseEntity.accepted().body(o);
        }
    }

    private ResponseEntity<Order> finish(Order o) {
        try {
            if (o.status().equals("paid"))
                http.put().uri(STOCK+"/shipments/"+o.order_id()).retrieve().toBodilessEntity();
            http.put().uri(MSG+o.order_id()).body(Map.of("status",o.status())).retrieve().toBodilessEntity();
            return ResponseEntity.ok(o);
        } catch (RestClientException ex) {
            return ResponseEntity.accepted().body(o);
        }
    }
}
