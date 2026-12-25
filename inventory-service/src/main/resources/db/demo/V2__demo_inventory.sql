INSERT INTO parts(name, reference, unit_price, stock_quantity, reserved_quantity, minimum_stock) VALUES
 ('Oil filter','OIL-01',12.50,7,0,2),
 ('Brake pads','BRK-01',45,3,1,2),
 ('Battery','BAT-01',99.90,1,0,1);
INSERT INTO reservations VALUES (1,1,1,'COMPLETED'), (2,2,1,'HELD');
