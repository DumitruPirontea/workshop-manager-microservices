DO $$
BEGIN
    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'repairs') THEN
        CREATE ROLE repairs LOGIN PASSWORD 'repairs_demo';
    END IF;
END $$;

GRANT USAGE ON SCHEMA public TO repairs;
GRANT SELECT, INSERT, UPDATE ON public.work_orders TO repairs;
GRANT SELECT, INSERT, DELETE ON public.work_order_parts TO repairs;
GRANT SELECT (id) ON public.vehicles TO repairs;
GRANT SELECT (id, unit_price, stock_quantity, reserved_quantity),
      UPDATE (stock_quantity, reserved_quantity, updated_at)
    ON public.parts TO repairs;
