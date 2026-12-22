-- Idempotent reference data. Demo credentials are initialized by the app with a PBKDF2 hash.
INSERT OR IGNORE INTO airports VALUES
('DAD','Sân bay Quốc tế Đà Nẵng','Đà Nẵng','VN','Asia/Ho_Chi_Minh',1),
('HAN','Sân bay Quốc tế Nội Bài','Hà Nội','VN','Asia/Ho_Chi_Minh',1),
('SGN','Sân bay Quốc tế Tân Sơn Nhất','TP. Hồ Chí Minh','VN','Asia/Ho_Chi_Minh',1),
('PQC','Sân bay Quốc tế Phú Quốc','Phú Quốc','VN','Asia/Ho_Chi_Minh',1),
('CXR','Sân bay Quốc tế Cam Ranh','Nha Trang','VN','Asia/Ho_Chi_Minh',1),
('BKK','Sân bay Quốc tế Suvarnabhumi','Bangkok','TH','Asia/Ho_Chi_Minh',1),
('SIN','Sân bay Quốc tế Changi','Singapore','SG','Asia/Ho_Chi_Minh',1);
INSERT OR IGNORE INTO airlines VALUES
('VN','Vietnam Airlines','VN','Airbus A321',12,1),
('VJ','Vietjet Air','VN','Airbus A320',7,1),
('QH','Bamboo Airways','VN','Airbus A321',7,1);
INSERT OR IGNORE INTO routes(fromCode,toCode,durationMinutes,distanceKm,isActive) VALUES
('DAD','HAN',90,0,1),('HAN','SGN',130,0,1),('DAD','SGN',85,0,1),('SGN','PQC',60,0,1),('SGN','CXR',65,0,1);
