-- SkyTrip Room v3 reference schema (SQLite, not a remote SQL service).
PRAGMA foreign_keys = ON;

CREATE TABLE accounts(id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, email TEXT NOT NULL, phone TEXT NOT NULL, secret TEXT NOT NULL, birth TEXT NOT NULL, gender TEXT NOT NULL, nationality TEXT NOT NULL, avatar TEXT NOT NULL, role TEXT NOT NULL DEFAULT 'USER', isActive INTEGER NOT NULL DEFAULT 1);
CREATE UNIQUE INDEX index_accounts_email ON accounts(email);
CREATE UNIQUE INDEX index_accounts_phone ON accounts(phone);
CREATE TABLE passengers(id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, owner INTEGER NOT NULL, name TEXT NOT NULL, birth TEXT NOT NULL, gender TEXT NOT NULL, nationality TEXT NOT NULL, documentType TEXT NOT NULL, document TEXT NOT NULL, FOREIGN KEY(owner) REFERENCES accounts(id) ON UPDATE NO ACTION ON DELETE CASCADE);
CREATE INDEX index_passengers_owner ON passengers(owner);
CREATE TABLE bookings(code TEXT NOT NULL PRIMARY KEY, owner INTEGER NOT NULL, attempt TEXT NOT NULL, status TEXT NOT NULL, createdAt INTEGER NOT NULL, payload TEXT NOT NULL, FOREIGN KEY(owner) REFERENCES accounts(id) ON UPDATE NO ACTION ON DELETE CASCADE);
CREATE INDEX index_bookings_owner ON bookings(owner);
CREATE UNIQUE INDEX index_bookings_attempt ON bookings(attempt);
CREATE TABLE alerts(id TEXT NOT NULL PRIMARY KEY, owner INTEGER NOT NULL, type TEXT NOT NULL, title TEXT NOT NULL, message TEXT NOT NULL, time INTEGER NOT NULL, bookingCode TEXT, coupon TEXT, FOREIGN KEY(owner) REFERENCES accounts(id) ON UPDATE NO ACTION ON DELETE CASCADE);
CREATE INDEX index_alerts_owner ON alerts(owner);
CREATE TABLE airports(code TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, city TEXT NOT NULL, country TEXT NOT NULL, timezone TEXT NOT NULL, isActive INTEGER NOT NULL);
CREATE TABLE airlines(code TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, country TEXT NOT NULL, aircraft TEXT NOT NULL, carryOnKg INTEGER NOT NULL, isActive INTEGER NOT NULL);
CREATE TABLE routes(id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, fromCode TEXT NOT NULL, toCode TEXT NOT NULL, durationMinutes INTEGER NOT NULL, distanceKm INTEGER NOT NULL, isActive INTEGER NOT NULL, FOREIGN KEY(fromCode) REFERENCES airports(code) ON UPDATE NO ACTION ON DELETE RESTRICT, FOREIGN KEY(toCode) REFERENCES airports(code) ON UPDATE NO ACTION ON DELETE RESTRICT);
CREATE UNIQUE INDEX index_routes_fromCode_toCode ON routes(fromCode,toCode);
CREATE INDEX index_routes_toCode ON routes(toCode);
CREATE TABLE managed_flights(id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, flightNumber TEXT NOT NULL, airlineCode TEXT NOT NULL, routeId INTEGER NOT NULL, departure TEXT NOT NULL, arrival TEXT NOT NULL, price INTEGER NOT NULL, totalSeats INTEGER NOT NULL, status TEXT NOT NULL, FOREIGN KEY(airlineCode) REFERENCES airlines(code) ON UPDATE NO ACTION ON DELETE RESTRICT, FOREIGN KEY(routeId) REFERENCES routes(id) ON UPDATE NO ACTION ON DELETE RESTRICT);
CREATE UNIQUE INDEX index_managed_flights_flightNumber_departure ON managed_flights(flightNumber,departure);
CREATE INDEX index_managed_flights_routeId ON managed_flights(routeId);
CREATE INDEX index_managed_flights_airlineCode ON managed_flights(airlineCode);
CREATE INDEX index_managed_flights_status ON managed_flights(status);
CREATE TABLE activity_logs(id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, actorId INTEGER, actorName TEXT NOT NULL, actorRole TEXT NOT NULL, action TEXT NOT NULL, targetType TEXT NOT NULL, targetId TEXT NOT NULL, createdAt INTEGER NOT NULL, summary TEXT NOT NULL, FOREIGN KEY(actorId) REFERENCES accounts(id) ON UPDATE NO ACTION ON DELETE SET NULL);
CREATE INDEX index_activity_logs_actorId ON activity_logs(actorId);
CREATE INDEX index_activity_logs_createdAt ON activity_logs(createdAt);
CREATE INDEX index_activity_logs_targetType_targetId ON activity_logs(targetType,targetId);
