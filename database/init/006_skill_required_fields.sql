-- Required business context used by the Agent parameter-validation graph node.
ALTER TABLE agent.skill_definition
    ADD COLUMN IF NOT EXISTS required_fields TEXT NOT NULL DEFAULT '';

UPDATE agent.skill_definition SET required_fields = 'model_code|preferred_time'
WHERE skill_code = 'test-drive';
UPDATE agent.skill_definition SET required_fields = 'customer_identifier'
WHERE skill_code = 'customer';
UPDATE agent.skill_definition SET required_fields = 'vin_or_plate'
WHERE skill_code IN ('vehicle-profile', 'repair');
UPDATE agent.skill_definition SET required_fields = 'model_code|mileage_km'
WHERE skill_code = 'maintenance';
UPDATE agent.skill_definition SET required_fields = 'part_name_or_no'
WHERE skill_code = 'parts';
