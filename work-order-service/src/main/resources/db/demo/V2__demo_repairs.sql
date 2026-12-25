INSERT INTO work_orders(vehicle_id, description, status, labor_cost, total_cost, completed_at) VALUES
 (1,'Oil filter replacement','COMPLETED',35,47.50,now()),
 (2,'Front brake service','IN_PROGRESS',60,105,NULL),
 (1,'Check battery','PENDING',15,15,NULL);
INSERT INTO work_order_parts(work_order_id, part_id, quantity, unit_price) VALUES (1,1,1,12.50),(2,2,1,45);
