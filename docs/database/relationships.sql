-- Audit relationship and integrity checks for local SQLite.
PRAGMA foreign_key_check;
SELECT 'orphan passengers' AS check_name, COUNT(*) AS rows FROM passengers p LEFT JOIN accounts a ON a.id=p.owner WHERE a.id IS NULL;
SELECT 'orphan bookings' AS check_name, COUNT(*) AS rows FROM bookings b LEFT JOIN accounts a ON a.id=b.owner WHERE a.id IS NULL;
SELECT 'orphan routes' AS check_name, COUNT(*) AS rows FROM routes r LEFT JOIN airports a ON a.code=r.fromCode LEFT JOIN airports b ON b.code=r.toCode WHERE a.code IS NULL OR b.code IS NULL;
SELECT 'orphan managed flights' AS check_name, COUNT(*) AS rows FROM managed_flights f LEFT JOIN airlines a ON a.code=f.airlineCode LEFT JOIN routes r ON r.id=f.routeId WHERE a.code IS NULL OR r.id IS NULL;
