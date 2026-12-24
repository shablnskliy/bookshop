CREATE TABLE stock (available INT NOT NULL CHECK(available >= 0));
INSERT INTO stock VALUES (3);
CREATE TABLE reservations (id UUID PRIMARY KEY, qty INT, status VARCHAR);
