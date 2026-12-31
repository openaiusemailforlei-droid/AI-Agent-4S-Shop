-- Local-development login only. Change/remove these credentials before any deployment.
INSERT INTO iam.role (role_code, role_name)
VALUES ('CUSTOMER', '客户')
ON CONFLICT (role_code) DO NOTHING;

INSERT INTO iam.app_user (id, tenant_id, username, display_name, password_hash, status)
SELECT '50000000-0000-4000-8000-000000000001'::uuid,
       id,
       'demo.admin',
       '演示管理员',
       crypt('DemoAdmin!2026', gen_salt('bf')),
       'ACTIVE'
FROM iam.tenant
WHERE tenant_code = 'DEMO-4S'
ON CONFLICT (tenant_id, username) DO NOTHING;

INSERT INTO iam.user_role (user_id, role_id)
SELECT u.id, r.id
FROM iam.app_user u
JOIN iam.role r ON r.role_code IN (
    'SALES_ADVISOR', 'SERVICE_ADVISOR', 'TECHNICIAN',
    'PARTS_SPECIALIST', 'FINANCE', 'STORE_MANAGER', 'GROUP_ADMIN'
)
WHERE u.username = 'demo.admin'
ON CONFLICT DO NOTHING;
