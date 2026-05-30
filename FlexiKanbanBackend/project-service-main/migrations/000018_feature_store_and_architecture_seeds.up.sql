INSERT INTO architecture_layer (id, title, description, source, position)
SELECT '5d3f0e52-9c7d-4cf9-8e4a-4fda506c4b01'::uuid,
       'Backend',
       'Server-side services, business logic, APIs, background processing and domain orchestration.',
       'system_seed',
       10
WHERE NOT EXISTS (
    SELECT 1
    FROM architecture_layer
    WHERE LOWER(title) = LOWER('Backend')
);

INSERT INTO architecture_layer (id, title, description, source, position)
SELECT '5d3f0e52-9c7d-4cf9-8e4a-4fda506c4b02'::uuid,
       'Frontend',
       'Client-facing web, mobile or desktop interfaces and presentation logic.',
       'system_seed',
       20
WHERE NOT EXISTS (
    SELECT 1
    FROM architecture_layer
    WHERE LOWER(title) = LOWER('Frontend')
);

INSERT INTO architecture_layer (id, title, description, source, position)
SELECT '5d3f0e52-9c7d-4cf9-8e4a-4fda506c4b03'::uuid,
       'Security',
       'Authentication, authorization, audit, secrets and other protection concerns.',
       'system_seed',
       30
WHERE NOT EXISTS (
    SELECT 1
    FROM architecture_layer
    WHERE LOWER(title) = LOWER('Security')
);

INSERT INTO architecture_layer (id, title, description, source, position)
SELECT '5d3f0e52-9c7d-4cf9-8e4a-4fda506c4b04'::uuid,
       'Integration',
       'External integrations, events, message buses, webhooks and synchronization workflows.',
       'system_seed',
       40
WHERE NOT EXISTS (
    SELECT 1
    FROM architecture_layer
    WHERE LOWER(title) = LOWER('Integration')
);

INSERT INTO architecture_layer (id, title, description, source, position)
SELECT '5d3f0e52-9c7d-4cf9-8e4a-4fda506c4b05'::uuid,
       'Analytics',
       'Reporting, BI, metrics, dashboards and analytical data processing.',
       'system_seed',
       50
WHERE NOT EXISTS (
    SELECT 1
    FROM architecture_layer
    WHERE LOWER(title) = LOWER('Analytics')
);

INSERT INTO architecture_layer (id, title, description, source, position)
SELECT '5d3f0e52-9c7d-4cf9-8e4a-4fda506c4b06'::uuid,
       'DWH',
       'Data warehouse, ETL or ELT pipelines, data marts and analytical storage flows.',
       'system_seed',
       60
WHERE NOT EXISTS (
    SELECT 1
    FROM architecture_layer
    WHERE LOWER(title) = LOWER('DWH')
);

INSERT INTO architecture_layer (id, title, description, source, position)
SELECT '5d3f0e52-9c7d-4cf9-8e4a-4fda506c4b07'::uuid,
       'Storage',
       'Object storage, file storage, CDN, binary assets and other persistence layers.',
       'system_seed',
       70
WHERE NOT EXISTS (
    SELECT 1
    FROM architecture_layer
    WHERE LOWER(title) = LOWER('Storage')
);
