DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'inventory') THEN
        CREATE ROLE inventory LOGIN PASSWORD 'inventory_demo';
    END IF;
END $$;

GRANT USAGE ON SCHEMA public TO inventory;
GRANT SELECT, DELETE ON public.parts TO inventory;
GRANT INSERT (name, reference, description, unit_price, stock_quantity, minimum_stock, created_at, updated_at),
      UPDATE (name, reference, description, unit_price, stock_quantity, minimum_stock, updated_at)
    ON public.parts TO inventory;
