-- Deterministic, clearly synthetic records for local development and walkthroughs.
-- All records are scoped to the DEMO-4S tenant and must never be used as production data.

CREATE TABLE IF NOT EXISTS service.maintenance_plan (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES iam.tenant(id),
    model_code VARCHAR(80) NOT NULL,
    mileage_from_km INTEGER NOT NULL,
    mileage_to_km INTEGER NOT NULL,
    interval_months INTEGER NOT NULL,
    plan_name VARCHAR(160) NOT NULL,
    service_items TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (tenant_id, model_code, mileage_from_km)
);

INSERT INTO crm.customer (id, tenant_id, customer_no, full_name, phone, email)
SELECT '10000000-0000-4000-8000-000000000001'::uuid, id,
       'DEMO-CUST-001', '张先生（演示数据）', '000-0000-0000', 'demo@example.invalid'
FROM iam.tenant WHERE tenant_code = 'DEMO-4S'
ON CONFLICT (tenant_id, customer_no) DO NOTHING;

INSERT INTO vehicle.vehicle
    (id, tenant_id, customer_id, vin, plate_no, brand, model, model_year, trim_name, mileage_km)
SELECT '20000000-0000-4000-8000-000000000001'::uuid,
       t.id, c.id, 'DEMO-VIN-0000000001', 'DEMO-PLATE-01',
       'Toyota', 'Camry', 2024, '2.0 Luxury', 18000
FROM iam.tenant t
JOIN crm.customer c ON c.tenant_id = t.id AND c.customer_no = 'DEMO-CUST-001'
WHERE t.tenant_code = 'DEMO-4S'
ON CONFLICT (tenant_id, vin) DO NOTHING;

INSERT INTO service.repair_order
    (id, tenant_id, order_no, vehicle_id, status, diagnosis, estimated_amount)
SELECT '30000000-0000-4000-8000-000000000001'::uuid,
       t.id, 'DEMO-RO-0001', v.id, 'IN_PROGRESS',
       '演示维修记录：客户反馈冷车启动困难，等待技师检查。', 800.00
FROM iam.tenant t
JOIN vehicle.vehicle v ON v.tenant_id = t.id AND v.vin = 'DEMO-VIN-0000000001'
WHERE t.tenant_code = 'DEMO-4S'
ON CONFLICT (tenant_id, order_no) DO NOTHING;

INSERT INTO inventory.part
    (id, tenant_id, part_no, part_name, brand, unit_price, stock_qty)
SELECT '40000000-0000-4000-8000-000000000001'::uuid, id,
       'DEMO-OIL-001', '演示机油滤清器', 'Toyota', 85.00, 12
FROM iam.tenant WHERE tenant_code = 'DEMO-4S'
ON CONFLICT (tenant_id, part_no) DO NOTHING;

INSERT INTO service.maintenance_plan
    (tenant_id, model_code, mileage_from_km, mileage_to_km,
     interval_months, plan_name, service_items)
SELECT id, 'CAMRY-2024', 15000, 20000, 12,
       '凯美瑞 2024 常规保养（演示）',
       '机油及机油滤清器检查/更换；制动系统检查；轮胎及胎压检查；车辆安全检查'
FROM iam.tenant WHERE tenant_code = 'DEMO-4S'
ON CONFLICT (tenant_id, model_code, mileage_from_km) DO NOTHING;
