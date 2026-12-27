INSERT INTO users (username, password_hash, wechat_openid, display_name, phone_masked, role, enabled)
VALUES
    ('admin', '$2a$10$L7W9baAWAWjuH8zqtSJth.1A503gjec5Prvok9ReDl6uzoPatjLke', NULL, '平台管理员', '138****0000', 'ADMIN', 1),
    ('family_hangzhou', '$2a$10$L7W9baAWAWjuH8zqtSJth.1A503gjec5Prvok9ReDl6uzoPatjLke', NULL, '陈女士（杭州拱墅）', '139****8001', 'FAMILY', 1),
    ('escort_zhang', '$2a$10$L7W9baAWAWjuH8zqtSJth.1A503gjec5Prvok9ReDl6uzoPatjLke', NULL, '张明华（资深陪诊师）', '136****6001', 'ESCORT', 1),
    ('escort_pending', '$2a$10$L7W9baAWAWjuH8zqtSJth.1A503gjec5Prvok9ReDl6uzoPatjLke', NULL, '李婉婷（待审陪诊员）', '135****6002', 'ESCORT', 1);

INSERT INTO escort_profiles (
    user_id, real_name, id_card_masked, certificate_no, certificate_photo_url,
    service_area, audit_status, audit_remark, audited_by, audited_at,
    completed_orders, rating_avg, rating_count
)
VALUES (
    (SELECT id FROM users WHERE username = 'escort_zhang'),
    '张明华',
    '330102********1812',
    'HZ-ESCORT-2026001',
    NULL,
    '杭州市上城区/拱墅区/西湖区',
    'APPROVED',
    '资质材料齐全，三甲医院陪诊经验丰富',
    (SELECT id FROM users WHERE username = 'admin'),
    '2026-12-20 10:00:00',
    18,
    4.95,
    18
);

INSERT INTO escort_profiles (
    user_id, real_name, id_card_masked, certificate_no, certificate_photo_url,
    service_area, audit_status, audit_remark, audited_by, audited_at,
    completed_orders, rating_avg, rating_count
)
VALUES (
    (SELECT id FROM users WHERE username = 'escort_pending'),
    '李婉婷',
    '330108********2426',
    'HZ-ESCORT-2026089',
    NULL,
    '杭州市滨江区/萧山区',
    'PENDING',
    NULL,
    NULL,
    NULL,
    0,
    5.00,
    0
);

INSERT INTO elder_profiles (
    family_user_id, name, age, phone, phone_masked,
    emergency_contact_name, emergency_contact_phone, care_tags, mobility_note
)
VALUES
    (
        (SELECT id FROM users WHERE username = 'family_hangzhou'),
        '陈建国',
        78,
        '13800138001',
        '138****8001',
        '陈女士',
        '13900139001',
        '轮椅协助,听力偏弱,杭州方言',
        '上下台阶需搀扶，院内优先借用轮椅'
    ),
    (
        (SELECT id FROM users WHERE username = 'family_hangzhou'),
        '林素芬',
        74,
        '13800138002',
        '138****8002',
        '陈女士',
        '13900139001',
        '慢病随访,需慢行陪同',
        '候诊超过40分钟需提醒补水休息'
    );

INSERT INTO escort_orders (
    order_no, family_user_id, elder_id, escort_user_id,
    hospital_name, hospital_campus, department_name, package_type,
    appointment_time, service_note, base_amount, extra_amount, total_amount,
    status, version, accepted_at, arrived_at, started_at, completed_at,
    rating_score, rating_comment, rated_at
)
VALUES
    (
        'SE202612270001',
        (SELECT id FROM users WHERE username = 'family_hangzhou'),
        (SELECT id FROM elder_profiles WHERE name = '陈建国'),
        NULL,
        '浙大一院庆春院区',
        '庆春院区',
        '心血管内科',
        'HALF_DAY',
        '2026-12-28 08:30:00',
        '需提前协助打印既往化验单并陪同候诊',
        199.00,
        0.00,
        199.00,
        'PENDING',
        0,
        NULL,
        NULL,
        NULL,
        NULL,
        NULL,
        NULL,
        NULL
    ),
    (
        'SE202612270002',
        (SELECT id FROM users WHERE username = 'family_hangzhou'),
        (SELECT id FROM elder_profiles WHERE name = '陈建国'),
        (SELECT id FROM users WHERE username = 'escort_zhang'),
        '浙大二院解放路院区',
        '解放路院区',
        '骨科',
        'FULL_DAY',
        '2026-12-27 09:00:00',
        '携带既往核磁共振胶片与医保卡，需轮椅协助',
        369.00,
        0.00,
        369.00,
        'IN_SERVICE',
        2,
        '2026-12-26 19:20:00',
        '2026-12-27 08:45:00',
        '2026-12-27 08:55:00',
        NULL,
        NULL,
        NULL,
        NULL
    ),
    (
        'SE202612270003',
        (SELECT id FROM users WHERE username = 'family_hangzhou'),
        (SELECT id FROM elder_profiles WHERE name = '林素芬'),
        (SELECT id FROM users WHERE username = 'escort_zhang'),
        '邵逸夫医院庆春院区',
        '庆春院区',
        '呼吸与危重症医学科',
        'EXAM_ESCORT',
        '2026-12-28 13:30:00',
        '肺功能及胸部CT检查陪同，避免老人走错楼层',
        159.00,
        0.00,
        159.00,
        'ACCEPTED',
        1,
        '2026-12-27 11:00:00',
        NULL,
        NULL,
        NULL,
        NULL,
        NULL,
        NULL
    ),
    (
        'SE202612270004',
        (SELECT id FROM users WHERE username = 'family_hangzhou'),
        (SELECT id FROM elder_profiles WHERE name = '林素芬'),
        (SELECT id FROM users WHERE username = 'escort_zhang'),
        '浙江省人民医院朝晖院区',
        '朝晖院区',
        '老年医学科',
        'REPORT_PICKUP',
        '2026-12-25 14:00:00',
        '代取体检与检验纸质报告并拍照回传家属',
        99.00,
        0.00,
        99.00,
        'COMPLETED',
        4,
        '2026-12-25 10:15:00',
        '2026-12-25 13:50:00',
        '2026-12-25 13:55:00',
        '2026-12-25 15:10:00',
        5,
        '流程透明，每个节点都及时同步，老人很安心',
        '2026-12-25 16:00:00'
    );

INSERT INTO order_milestones (
    order_id, milestone_type, actor_user_id, photo_url, photo_sha256, remark, occurred_at
)
VALUES
    (
        (SELECT id FROM escort_orders WHERE order_no = 'SE202612270002'),
        'ARRIVED',
        (SELECT id FROM users WHERE username = 'escort_zhang'),
        NULL,
        NULL,
        '已提前抵达浙大二院解放路院区门诊大厅入口签到',
        '2026-12-27 08:45:00'
    ),
    (
        (SELECT id FROM escort_orders WHERE order_no = 'SE202612270002'),
        'ELDER_MET',
        (SELECT id FROM users WHERE username = 'escort_zhang'),
        NULL,
        NULL,
        '已与陈建国老人顺利汇合并借好院内轮椅',
        '2026-12-27 08:55:00'
    );
