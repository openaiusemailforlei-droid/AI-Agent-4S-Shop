-- Synthetic pre-sales catalogue for local demonstrations only.
-- These entries are not official OEM pricing, inventory or availability statements.
CREATE TABLE IF NOT EXISTS sales.vehicle_model_catalog (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL REFERENCES iam.tenant(id),
    model_code VARCHAR(80) NOT NULL,
    brand VARCHAR(80) NOT NULL,
    model_name VARCHAR(120) NOT NULL,
    model_year INTEGER NOT NULL,
    trim_name VARCHAR(120) NOT NULL,
    body_style VARCHAR(40) NOT NULL,
    fuel_type VARCHAR(40) NOT NULL,
    seating_capacity INTEGER NOT NULL,
    feature_summary TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (tenant_id, model_code)
);

CREATE INDEX IF NOT EXISTS idx_vehicle_model_catalog_search
    ON sales.vehicle_model_catalog (tenant_id, status, model_name, model_year);

INSERT INTO sales.vehicle_model_catalog (
    tenant_id, model_code, brand, model_name, model_year, trim_name,
    body_style, fuel_type, seating_capacity, feature_summary
)
SELECT t.id, v.model_code, v.brand, v.model_name, v.model_year, v.trim_name,
       v.body_style, v.fuel_type, v.seating_capacity, v.feature_summary
FROM iam.tenant t
CROSS JOIN (VALUES
    ('CAMRY-2024', 'Toyota', 'Camry', 2024, '2.0 Luxury Demo', 'Sedan', 'Gasoline', 5,
     'Synthetic demo configuration: comfort-oriented sedan, driver assistance feature package.'),
    ('RAV4-2024', 'Toyota', 'RAV4', 2024, '2.0 Premium Demo', 'SUV', 'Gasoline', 5,
     'Synthetic demo configuration: compact SUV, flexible cargo space and family use.'),
    ('HIGHLANDER-2024', 'Toyota', 'Highlander', 2024, '2.5 Hybrid Demo', 'SUV', 'Hybrid', 7,
     'Synthetic demo configuration: three-row family SUV, hybrid powertrain.'),
    ('COROLLA-2024', 'Toyota', 'Corolla', 2024, '1.8 Comfort Demo', 'Sedan', 'Hybrid', 5,
     'Synthetic demo configuration: compact sedan, daily commuting and fuel efficiency.')
) AS v(model_code, brand, model_name, model_year, trim_name,
       body_style, fuel_type, seating_capacity, feature_summary)
WHERE t.tenant_code = 'DEMO-4S'
ON CONFLICT (tenant_id, model_code) DO NOTHING;
