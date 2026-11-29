package cn.dormlink;

import cn.dormlink.identity.AuthService;
import cn.dormlink.shared.jdbc.Db;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;

@Component
class Seed implements ApplicationRunner {
    private static final Logger LOG = LoggerFactory.getLogger(Seed.class);
    private static final String EXTENDED_MARKER = "seed:rem:b203:s8";
    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    final Db db;
    final AuthService auth;
    final boolean enabled;

    Seed(Db db, AuthService auth, @Value("${app.seed}") boolean enabled) {
        this.db = db;
        this.auth = auth;
        this.enabled = enabled;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!enabled) {
            return;
        }
        // The migration creates this singleton before runners start. Serialize demo setup across
        // app instances.
        db.one("SELECT id FROM service_followup_lock WHERE id=1 FOR UPDATE");
        boolean empty = db.count("SELECT COUNT(*) FROM sys_user") == 0;
        if (!empty && !needsExtendedDemo()) {
            return;
        }
        String hash = auth.encode("Demo@123456");
        if (empty) {
            seedCoreBaseline(hash);
        }
        seedExtendedDemo(hash);
    }

    private boolean needsExtendedDemo() {
        if (db.count("SELECT COUNT(*) FROM service_message WHERE source_key=?", EXTENDED_MARKER) > 0
                || db.count("SELECT COUNT(*) FROM repair_order WHERE order_no='BX-DEMO-001'") == 0
                || db.count(
                                "SELECT COUNT(*) FROM sys_user WHERE role='MANAGER' AND username IN"
                                        + " ('manager1','manager2')")
                        != 2
                || db.count("SELECT COUNT(*) FROM building WHERE code IN ('A','B')") != 2) {
            return false;
        }

        // Reserved demo identifiers may already belong to a live record on a retained volume.
        // Keep that record and allow startup rather than treating its existence as a completed
        // seed.
        if (db.count(
                                "SELECT COUNT(*) FROM sys_user WHERE username IN"
                                    + " ('student4','student5','student6','student7','student8','student9','student10','student11','student12','student13','student14','student15','student16')")
                        > 0
                || db.count(
                                "SELECT COUNT(*) FROM student WHERE LENGTH(student_no)=8 AND"
                                        + " student_no BETWEEN '20260004' AND '20260016'")
                        > 0
                || db.count(
                                "SELECT COUNT(*) FROM repair_order WHERE order_no IN"
                                    + " ('BX-DEMO-002','BX-DEMO-003','BX-DEMO-004','BX-DEMO-005','BX-DEMO-006')")
                        > 0
                || demoRoomConflict()) {
            LOG.warn(
                    "Extended demo seed skipped because reserved demo records conflict with"
                            + " existing data");
            return false;
        }
        return true;
    }

    private boolean demoRoomConflict() {
        return db.count(
                        "SELECT COUNT(*) FROM dorm_room r JOIN building b ON b.id=r.building_id"
                            + " WHERE ((b.code='A' AND r.room_no IN ('201','202','502')) OR"
                            + " (b.code='B' AND r.room_no IN ('203','304','501'))) AND"
                            + " (r.enabled=FALSE OR r.floor_no<>CAST(SUBSTRING(r.room_no,1,1) AS"
                            + " INT) OR r.capacity<CASE WHEN r.room_no IN ('201','203') THEN 2 ELSE"
                            + " 1 END OR EXISTS(SELECT 1 FROM residence x WHERE x.room_id=r.id) OR"
                            + " EXISTS(SELECT 1 FROM hygiene_inspection h WHERE h.room_id=r.id))")
                > 0;
    }

    private void seedCoreBaseline(String hash) {
        String m1 = user("manager1", "林老师", "MANAGER", hash);
        String m2 = user("manager2", "周老师", "MANAGER", hash);
        String u1 = user("student1", "陈同学", "STUDENT", hash);
        String u2 = user("student2", "李同学", "STUDENT", hash);
        String u3 = user("student3", "王同学", "STUDENT", hash);
        String b1 =
                db.insert(
                        "INSERT INTO building(code,name,floor_count) VALUES(?,?,?)", "A", "A栋", 6);
        String b2 =
                db.insert(
                        "INSERT INTO building(code,name,floor_count) VALUES(?,?,?)", "B", "B栋", 6);
        db.update("INSERT INTO manager_building VALUES(?,?)", m1, b1);
        db.update("INSERT INTO manager_building VALUES(?,?)", m1, b2);
        db.update("INSERT INTO manager_building VALUES(?,?)", m2, b2);
        String r1 = room(b1, "302", 3, 4);
        room(b1, "303", 3, 4);
        String r3 = room(b2, "405", 4, 4);
        room(b2, "406", 4, 2);
        String s1 =
                student(
                        u1,
                        "20260001",
                        "陈同学",
                        "信息工程学院",
                        "软件工程",
                        "2026级",
                        "软件2601",
                        "13800000001",
                        m1);
        String s2 =
                student(
                        u2,
                        "20260002",
                        "李同学",
                        "信息工程学院",
                        "软件工程",
                        "2026级",
                        "软件2601",
                        "13800000002",
                        m1);
        student(u3, "20260003", "王同学", "信息工程学院", "软件工程", "2026级", "软件2601", "13800000002", m1);
        String h1 = reside(s1, r1, b1, "302", "A栋", m1);
        reside(s2, r3, b2, "405", "B栋", m1);
        String repair =
                db.insert(
                        "INSERT INTO"
                            + " repair_order(order_no,reporter_student_id,reporter_name,residence_id,room_id,room_no,building_id,building_name,title,description,category,priority,contact_name,contact_phone,status,submitted_at)"
                            + " VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                        "BX-DEMO-001",
                        s1,
                        "陈同学",
                        h1,
                        r1,
                        "302",
                        b1,
                        "A栋",
                        "洗手台下方管道漏水",
                        "关闭水龙头后仍持续滴水，请协助检查。",
                        "UTILITIES",
                        "NORMAL",
                        "陈同学",
                        "13800000001",
                        "SUBMITTED",
                        Timestamp.from(Instant.now().minusSeconds(3600)));
        repairEvent(repair, null, "SUBMITTED", "submit", u1, "陈同学", "已提交报修", 3600);
        hygiene(
                r1,
                "302",
                b1,
                "A栋",
                Instant.now(),
                23,
                22,
                24,
                22,
                "EXCELLENT",
                "",
                "保持整洁",
                m1,
                "林老师");
        db.insert(
                "INSERT INTO"
                    + " visitor_registration(visitor_name,phone,visited_student_id,student_name,room_id,room_no,building_id,building_name,purpose,arrived_at,operator_id)"
                    + " VALUES(?,?,?,?,?,?,?,?,?,?,?)",
                "演示访客",
                "13900000001",
                s2,
                "李同学",
                r3,
                "405",
                b2,
                "B栋",
                "探访学生",
                Timestamp.from(Instant.now().minusSeconds(1200)),
                m1);
    }

    private void seedExtendedDemo(String hash) {
        String m1 =
                String.valueOf(
                        db.one("SELECT id FROM sys_user WHERE username=?", "manager1").get("id"));
        String m2 =
                String.valueOf(
                        db.one("SELECT id FROM sys_user WHERE username=?", "manager2").get("id"));
        String b1 = String.valueOf(db.one("SELECT id FROM building WHERE code=?", "A").get("id"));
        String b2 = String.valueOf(db.one("SELECT id FROM building WHERE code=?", "B").get("id"));
        String a201 = ensureRoom(b1, "201", 2, 4);
        String a202 = ensureRoom(b1, "202", 2, 4);
        String a502 = ensureRoom(b1, "502", 5, 4);
        String b203 = ensureRoom(b2, "203", 2, 4);
        String b304 = ensureRoom(b2, "304", 3, 4);
        String b501 = ensureRoom(b2, "501", 5, 4);

        String u4 = user("student4", "张宇轩", "STUDENT", hash);
        String u5 = user("student5", "赵思源", "STUDENT", hash);
        String u6 = user("student6", "刘嘉怡", "STUDENT", hash);
        String u7 = user("student7", "孙浩然", "STUDENT", hash);
        String u8 = user("student8", "周子涵", "STUDENT", hash);
        String u9 = user("student9", "吴梓轩", "STUDENT", hash);
        String u10 = user("student10", "郑雨桐", "STUDENT", hash);
        String u11 = user("student11", "冯俊杰", "STUDENT", hash);
        String u12 = user("student12", "何欣怡", "STUDENT", hash);
        String u13 = user("student13", "郭子墨", "STUDENT", hash);
        String u14 = user("student14", "马晨曦", "STUDENT", hash);
        String u15 = user("student15", "高明远", "STUDENT", hash);
        String u16 = user("student16", "罗思琪", "STUDENT", hash);

        String s4 =
                student(
                        u4,
                        "20260004",
                        "张宇轩",
                        "计算机与人工智能学院",
                        "软件工程",
                        "2026级",
                        "软件2602",
                        "13800000004",
                        m1);
        String s5 =
                student(
                        u5,
                        "20260005",
                        "赵思源",
                        "计算机与人工智能学院",
                        "计算机科学与技术",
                        "2026级",
                        "计科2601",
                        "13800000005",
                        m1);
        String s6 =
                student(
                        u6,
                        "20260006",
                        "刘嘉怡",
                        "电气工程与信息工程学院",
                        "自动化",
                        "2025级",
                        "自动化2501",
                        "13800000006",
                        m1);
        String s7 =
                student(
                        u7,
                        "20260007",
                        "孙浩然",
                        "机电工程学院",
                        "机械设计制造及其自动化",
                        "2025级",
                        "机设2502",
                        "13800000007",
                        m1);
        String s8 =
                student(
                        u8,
                        "20260008",
                        "周子涵",
                        "计算机与人工智能学院",
                        "数据科学与大数据技术",
                        "2026级",
                        "大数据2601",
                        "13800000008",
                        m2);
        String s9 =
                student(
                        u9,
                        "20260009",
                        "吴梓轩",
                        "计算机与人工智能学院",
                        "数据科学与大数据技术",
                        "2026级",
                        "大数据2601",
                        "13800000009",
                        m2);
        String s10 =
                student(
                        u10,
                        "20260010",
                        "郑雨桐",
                        "经济管理学院",
                        "会计学",
                        "2025级",
                        "会计2501",
                        "13800000010",
                        m2);
        String s11 =
                student(
                        u11,
                        "20260011",
                        "冯俊杰",
                        "机电工程学院",
                        "智能制造工程",
                        "2024级",
                        "智造2401",
                        "13800000011",
                        m2);
        student(u12, "20260012", "何欣怡", "计算机与人工智能学院", "软件工程", "2026级", "软件2602", "13800000012", m1);
        student(
                u13,
                "20260013",
                "郭子墨",
                "电气工程与信息工程学院",
                "通信工程",
                "2026级",
                "通信2601",
                "13800000013",
                m1);
        student(u14, "20260014", "马晨曦", "经济管理学院", "工商管理", "2026级", "工商2601", "13800000014", m2);
        student(u15, "20260015", "高明远", "计算机与人工智能学院", "人工智能", "2026级", "智能2601", "13800000015", m1);
        student(u16, "20260016", "罗思琪", "计算机与人工智能学院", "软件工程", "2026级", "软件2601", "13800000016", m2);

        reside(s4, a201, b1, "201", "A栋", m1);
        reside(s5, a201, b1, "201", "A栋", m1);
        String h6 = reside(s6, a202, b1, "202", "A栋", m1);
        String h7 = reside(s7, a502, b1, "502", "A栋", m1);
        String h8 = reside(s8, b203, b2, "203", "B栋", m2);
        reside(s9, b203, b2, "203", "B栋", m2);
        String h10 = reside(s10, b304, b2, "304", "B栋", m2);
        String h11 = reside(s11, b501, b2, "501", "B栋", m2);

        seedExtendedRepairs(
                m1, m2, b1, b2, a202, a502, b203, b304, b501, u6, u7, u8, u10, u11, s6, s7, s8, s10,
                s11, h6, h7, h8, h10, h11);
        seedExtendedHygieneAndVisitors(m1, m2, b1, b2, a201, a202, b203, b304, u4, u8, s4, s6, s8);
    }

    private void seedExtendedRepairs(
            String m1,
            String m2,
            String b1,
            String b2,
            String a202,
            String a502,
            String b203,
            String b304,
            String b501,
            String u6,
            String u7,
            String u8,
            String u10,
            String u11,
            String s6,
            String s7,
            String s8,
            String s10,
            String s11,
            String h6,
            String h7,
            String h8,
            String h10,
            String h11) {
        String r002 =
                db.insert(
                        "INSERT INTO"
                            + " repair_order(order_no,reporter_student_id,reporter_name,residence_id,room_id,room_no,building_id,building_name,title,description,category,priority,contact_name,contact_phone,status,submitted_at)"
                            + " VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                        "BX-DEMO-002",
                        s8,
                        "周子涵",
                        h8,
                        b203,
                        "203",
                        b2,
                        "B栋",
                        "书桌抽屉滑轨卡顿脱落",
                        "书桌右侧抽屉拉出时滑轨脱扣，影响日常收纳使用。",
                        "FURNITURE",
                        "NORMAL",
                        "周子涵",
                        "13800000008",
                        "SUBMITTED",
                        Timestamp.from(Instant.now().minusSeconds(2700)));
        repairEvent(r002, null, "SUBMITTED", "submit", u8, "周子涵", "已提交报修", 2700);

        String r003 =
                db.insert(
                        "INSERT INTO"
                            + " repair_order(order_no,reporter_student_id,reporter_name,residence_id,room_id,room_no,building_id,building_name,title,description,category,priority,contact_name,contact_phone,status,handler_user_id,handler_name,submitted_at,accepted_at)"
                            + " VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                        "BX-DEMO-003",
                        s6,
                        "刘嘉怡",
                        h6,
                        a202,
                        "202",
                        b1,
                        "A栋",
                        "墙面网口水晶头卡扣松动",
                        "插上网线后偶发断连，需重新压接信息面板模块。",
                        "NETWORK",
                        "NORMAL",
                        "刘嘉怡",
                        "13800000006",
                        "ACCEPTED",
                        m1,
                        "林老师",
                        Timestamp.from(Instant.now().minusSeconds(18000)),
                        Timestamp.from(Instant.now().minusSeconds(14400)));
        repairEvent(r003, null, "SUBMITTED", "submit", u6, "刘嘉怡", "已提交报修", 18000);
        repairEvent(r003, "SUBMITTED", "ACCEPTED", "accept", m1, "林老师", "已接单安排核查", 14400);

        String r004 =
                db.insert(
                        "INSERT INTO"
                            + " repair_order(order_no,reporter_student_id,reporter_name,residence_id,room_id,room_no,building_id,building_name,title,description,category,priority,contact_name,contact_phone,status,handler_user_id,handler_name,submitted_at,accepted_at)"
                            + " VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                        "BX-DEMO-004",
                        s10,
                        "郑雨桐",
                        h10,
                        b304,
                        "304",
                        b2,
                        "B栋",
                        "阳台推拉门锁扣错位",
                        "阳台门关闭后锁舌无法完全卡入锁槽。",
                        "FURNITURE",
                        "NORMAL",
                        "郑雨桐",
                        "13800000010",
                        "PENDING_CONFIRMATION",
                        m2,
                        "周老师",
                        Timestamp.from(Instant.now().minusSeconds(86400)),
                        Timestamp.from(Instant.now().minusSeconds(82800)));
        repairEvent(r004, null, "SUBMITTED", "submit", u10, "郑雨桐", "已提交报修", 86400);
        repairEvent(r004, "SUBMITTED", "ACCEPTED", "accept", m2, "周老师", "已接单", 82800);
        repairEvent(r004, "ACCEPTED", "PROCESSING", "start", m2, "周老师", "到场调整门锁", 79200);
        repairEvent(
                r004,
                "PROCESSING",
                "PENDING_CONFIRMATION",
                "finish",
                m2,
                "周老师",
                "已重新校准锁扣位置并加固螺丝，开关顺畅。",
                75600);

        String r005 =
                db.insert(
                        "INSERT INTO"
                            + " repair_order(order_no,reporter_student_id,reporter_name,residence_id,room_id,room_no,building_id,building_name,title,description,category,priority,contact_name,contact_phone,status,handler_user_id,handler_name,submitted_at,accepted_at,completed_at)"
                            + " VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                        "BX-DEMO-005",
                        s7,
                        "孙浩然",
                        h7,
                        a502,
                        "502",
                        b1,
                        "A栋",
                        "卫生间吸顶灯频闪更换",
                        "夜间开启卫生间吸顶灯出现明显闪烁。",
                        "UTILITIES",
                        "NORMAL",
                        "孙浩然",
                        "13800000007",
                        "COMPLETED",
                        m1,
                        "林老师",
                        Timestamp.from(Instant.now().minusSeconds(86400 * 3)),
                        Timestamp.from(Instant.now().minusSeconds(86400 * 3 - 1800)),
                        Timestamp.from(Instant.now().minusSeconds(86400 * 2 + 72000)));
        repairEvent(r005, null, "SUBMITTED", "submit", u7, "孙浩然", "已提交报修", 86400 * 3);
        repairEvent(r005, "SUBMITTED", "ACCEPTED", "accept", m1, "林老师", "已接单", 86400 * 3 - 1800);
        repairEvent(
                r005, "ACCEPTED", "PROCESSING", "start", m1, "林老师", "开始更换照明部件", 86400 * 3 - 3600);
        repairEvent(
                r005,
                "PROCESSING",
                "PENDING_CONFIRMATION",
                "finish",
                m1,
                "林老师",
                "已更换LED灯盘驱动电源，照明恢复稳定。",
                86400 * 3 - 5400);
        repairEvent(
                r005,
                "PENDING_CONFIRMATION",
                "COMPLETED",
                "confirm",
                u7,
                "孙浩然",
                "确认修复正常",
                86400 * 2 + 72000);

        String r006 =
                db.insert(
                        "INSERT INTO"
                            + " repair_order(order_no,reporter_student_id,reporter_name,residence_id,room_id,room_no,building_id,building_name,title,description,category,priority,contact_name,contact_phone,status,handler_user_id,handler_name,submitted_at,accepted_at,completed_at)"
                            + " VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                        "BX-DEMO-006",
                        s11,
                        "冯俊杰",
                        h11,
                        b501,
                        "501",
                        b2,
                        "B栋",
                        "空调排水管接口渗水加固",
                        "开启除湿模式时室内机排水软管接口处有少量滴水。",
                        "UTILITIES",
                        "NORMAL",
                        "冯俊杰",
                        "13800000011",
                        "COMPLETED",
                        m2,
                        "周老师",
                        Timestamp.from(Instant.now().minusSeconds(86400 * 4)),
                        Timestamp.from(Instant.now().minusSeconds(86400 * 4 - 1800)),
                        Timestamp.from(Instant.now().minusSeconds(86400 * 4 - 10800)));
        repairEvent(r006, null, "SUBMITTED", "submit", u11, "冯俊杰", "已提交报修", 86400 * 4);
        repairEvent(r006, "SUBMITTED", "ACCEPTED", "accept", m2, "周老师", "已接单", 86400 * 4 - 1800);
        repairEvent(
                r006, "ACCEPTED", "PROCESSING", "start", m2, "周老师", "现场密封排水接口", 86400 * 4 - 3600);
        repairEvent(
                r006,
                "PROCESSING",
                "PENDING_CONFIRMATION",
                "finish",
                m2,
                "周老师",
                "已更换老化喉箍并重缠生料带密封。",
                86400 * 4 - 7200);
        repairEvent(
                r006,
                "PENDING_CONFIRMATION",
                "COMPLETED",
                "confirm",
                u11,
                "冯俊杰",
                "已确认不漏水",
                86400 * 4 - 10800);

        message(
                "seed:repair:002:m1",
                m1,
                b2,
                "REPAIR_SUBMITTED",
                "B栋 203 提交了新报修",
                "周子涵提交「书桌抽屉滑轨卡顿脱落」，请安排接单核查。",
                "REPAIR",
                r002,
                2600,
                false);
        message(
                "seed:repair:002:m2",
                m2,
                b2,
                "REPAIR_SUBMITTED",
                "B栋 203 提交了新报修",
                "周子涵提交「书桌抽屉滑轨卡顿脱落」，请安排接单核查。",
                "REPAIR",
                r002,
                2600,
                false);
        message(
                "seed:repair:004:s10",
                u10,
                b2,
                "REPAIR_PENDING_CONFIRMATION",
                "工单待你确认完工",
                "B栋 304「阳台推拉门锁扣错位」已处理完毕，请核验后确认。",
                "REPAIR",
                r004,
                75500,
                false);
    }

    private void seedExtendedHygieneAndVisitors(
            String m1,
            String m2,
            String b1,
            String b2,
            String a201,
            String a202,
            String b203,
            String b304,
            String u4,
            String u8,
            String s4,
            String s6,
            String s8) {
        Instant now = Instant.now();
        String inspA =
                hygiene(
                        a201,
                        "201",
                        b1,
                        "A栋",
                        now.minusSeconds(86400 + 3600),
                        13,
                        14,
                        14,
                        13,
                        "RECTIFY",
                        "地面有水渍且垃圾桶未及时清理",
                        "请彻底拖净地面、清空垃圾桶并保持通风。",
                        m1,
                        "林老师");
        String remA =
                db.insert(
                        "INSERT INTO"
                            + " hygiene_remediation(inspection_id,room_id,room_no,building_id,building_name,responsible_student_id,responsible_name,issue_note,due_at,status,created_at)"
                            + " VALUES(?,?,?,?,?,?,?,?,?,?,?)",
                        inspA,
                        a201,
                        "201",
                        b1,
                        "A栋",
                        s4,
                        "张宇轩",
                        "清扫地面水渍、清理宿内垃圾并整理洗漱台。",
                        Timestamp.from(Instant.now().plusSeconds(86400 * 2)),
                        "OPEN",
                        Timestamp.from(Instant.now().minusSeconds(86400)));

        String inspB =
                hygiene(
                        b203,
                        "203",
                        b2,
                        "B栋",
                        now.minusSeconds(86400 * 2 + 3600),
                        14,
                        13,
                        15,
                        14,
                        "RECTIFY",
                        "桌面杂物堆积，洗手池边缘有污垢",
                        "收纳桌面书本线材，刷洗洗手池台面。",
                        m2,
                        "周老师");
        String remB =
                db.insert(
                        "INSERT INTO"
                            + " hygiene_remediation(inspection_id,room_id,room_no,building_id,building_name,responsible_student_id,responsible_name,issue_note,due_at,status,feedback_note,created_at,submitted_at)"
                            + " VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)",
                        inspB,
                        b203,
                        "203",
                        b2,
                        "B栋",
                        s8,
                        "周子涵",
                        "整理书桌线材杂物并清洁卫生间洗手池。",
                        Timestamp.from(Instant.now().plusSeconds(86400)),
                        "SUBMITTED",
                        "已完成桌面物品归整与洗手台刷洗消毒，请宿管老师复查。",
                        Timestamp.from(Instant.now().minusSeconds(86400 * 2)),
                        Timestamp.from(Instant.now().minusSeconds(7200)));

        hygiene(
                a202,
                "202",
                b1,
                "A栋",
                now.minusSeconds(86400 * 2),
                21,
                22,
                21,
                21,
                "GOOD",
                "",
                "整体整洁",
                m1,
                "林老师");
        hygiene(
                b304,
                "304",
                b2,
                "B栋",
                now.minusSeconds(86400 * 3),
                24,
                23,
                24,
                22,
                "EXCELLENT",
                "",
                "物品摆放规范",
                m2,
                "周老师");

        db.insert(
                "INSERT INTO"
                    + " visitor_registration(visitor_name,phone,visited_student_id,student_name,room_id,room_no,building_id,building_name,purpose,arrived_at,operator_id)"
                    + " VALUES(?,?,?,?,?,?,?,?,?,?,?)",
                "张建国",
                "13900000018",
                s4,
                "张宇轩",
                a201,
                "201",
                b1,
                "A栋",
                "家属探访送衣物",
                Timestamp.from(Instant.now().minusSeconds(5400)),
                m1);
        db.insert(
                "INSERT INTO"
                    + " visitor_registration(visitor_name,phone,visited_student_id,student_name,room_id,room_no,building_id,building_name,purpose,arrived_at,left_at,operator_id,left_operator_id)"
                    + " VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)",
                "林晓峰",
                "13700000021",
                s6,
                "刘嘉怡",
                a202,
                "202",
                b1,
                "A栋",
                "同学协助搬运实验器材",
                Timestamp.from(Instant.now().minusSeconds(86400 + 7200)),
                Timestamp.from(Instant.now().minusSeconds(86400 + 3600)),
                m1,
                m1);
        db.insert(
                "INSERT INTO"
                    + " visitor_registration(visitor_name,phone,visited_student_id,student_name,room_id,room_no,building_id,building_name,purpose,arrived_at,left_at,operator_id,left_operator_id)"
                    + " VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)",
                "周卫东",
                "13600000035",
                s8,
                "周子涵",
                b203,
                "203",
                b2,
                "B栋",
                "家属探访",
                Timestamp.from(Instant.now().minusSeconds(86400 * 2 + 7200)),
                Timestamp.from(Instant.now().minusSeconds(86400 * 2 + 1800)),
                m2,
                m2);

        message(
                "seed:rem:a201:s4",
                u4,
                b1,
                "REMEDIATION_ASSIGNED",
                "收到新的宿舍卫生整改任务",
                "A栋 201 昨日巡检待整改，请按要求完成清理并提交反馈。",
                "REMEDIATION",
                remA,
                86000,
                false);
        message(
                "seed:rem:b203:m1",
                m1,
                b2,
                "REMEDIATION_SUBMITTED",
                "B栋 203 已提交卫生整改反馈",
                "周子涵已提交整改说明，请录入合格复查后验收。",
                "REMEDIATION",
                remB,
                7100,
                true);
        message(
                "seed:rem:b203:m2",
                m2,
                b2,
                "REMEDIATION_SUBMITTED",
                "B栋 203 已提交卫生整改反馈",
                "周子涵已提交整改说明，请录入合格复查后验收。",
                "REMEDIATION",
                remB,
                7100,
                false);
        message(
                EXTENDED_MARKER,
                u8,
                b2,
                "REMEDIATION_ASSIGNED",
                "收到宿舍卫生整改通知",
                "B栋 203 卫生巡检待整改，请及时整理后反馈。",
                "REMEDIATION",
                remB,
                86400 * 2 - 100,
                true);
    }

    String user(String n, String name, String role, String hash) {
        return db.insert(
                "INSERT INTO sys_user(username,password_hash,display_name,role) VALUES(?,?,?,?)",
                n,
                hash,
                name,
                role);
    }

    String room(String b, String n, int f, int cap) {
        return db.insert(
                "INSERT INTO dorm_room(building_id,room_no,floor_no,capacity) VALUES(?,?,?,?)",
                b,
                n,
                f,
                cap);
    }

    String ensureRoom(String buildingId, String roomNo, int floorNo, int capacity) {
        if (db.count(
                        "SELECT COUNT(*) FROM dorm_room WHERE building_id=? AND room_no=?",
                        buildingId,
                        roomNo)
                > 0) {
            return String.valueOf(
                    db.one(
                                    "SELECT id FROM dorm_room WHERE building_id=? AND room_no=?",
                                    buildingId,
                                    roomNo)
                            .get("id"));
        }
        return room(buildingId, roomNo, floorNo, capacity);
    }

    String student(
            String u,
            String no,
            String name,
            String college,
            String major,
            String grade,
            String className,
            String phone,
            String manager) {
        return db.insert(
                "INSERT INTO"
                    + " student(user_id,student_no,name,college,major,grade,class_name,phone,created_by)"
                    + " VALUES(?,?,?,?,?,?,?,?,?)",
                u,
                no,
                name,
                college,
                major,
                grade,
                className,
                phone,
                manager);
    }

    String reside(String s, String r, String b, String no, String name, String m) {
        return db.insert(
                "INSERT INTO"
                    + " residence(student_id,room_id,building_id,room_no,building_name,checked_in_at,active_student_id,operator_id)"
                    + " VALUES(?,?,?,?,?,?,?,?)",
                s,
                r,
                b,
                no,
                name,
                Timestamp.from(Instant.now().minusSeconds(86400L * 30)),
                s,
                m);
    }

    private void repairEvent(
            String orderId,
            String fromStatus,
            String toStatus,
            String action,
            String operatorId,
            String operatorName,
            String note,
            long secondsAgo) {
        db.insert(
                "INSERT INTO"
                    + " repair_event(order_id,from_status,to_status,action,operator_id,operator_name,note,created_at)"
                    + " VALUES(?,?,?,?,?,?,?,?)",
                orderId,
                fromStatus,
                toStatus,
                action,
                operatorId,
                operatorName,
                note,
                Timestamp.from(Instant.now().minusSeconds(secondsAgo)));
    }

    private String hygiene(
            String roomId,
            String roomNo,
            String buildingId,
            String buildingName,
            Instant inspectedAt,
            int floor,
            int desk,
            int bed,
            int bathroom,
            String grade,
            String issueNote,
            String remediationNote,
            String inspectorId,
            String inspectorName) {
        return db.insert(
                "INSERT INTO"
                    + " hygiene_inspection(room_id,room_no,building_id,building_name,inspection_date,round,inspected_at,floor_score,desk_score,bed_score,bathroom_score,total_score,grade,issue_note,remediation_note,inspector_user_id,inspector_name)"
                    + " VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                roomId,
                roomNo,
                buildingId,
                buildingName,
                inspectedAt.atZone(SHANGHAI).toLocalDate(),
                "ROUTINE",
                Timestamp.from(inspectedAt),
                floor,
                desk,
                bed,
                bathroom,
                floor + desk + bed + bathroom,
                grade,
                issueNote,
                remediationNote,
                inspectorId,
                inspectorName);
    }

    private void message(
            String sourceKey,
            String recipientUserId,
            String buildingId,
            String kind,
            String title,
            String body,
            String businessType,
            String businessId,
            long secondsAgo,
            boolean alreadyRead) {
        Timestamp created = Timestamp.from(Instant.now().minusSeconds(secondsAgo));
        db.insert(
                "INSERT INTO"
                    + " service_message(source_key,recipient_user_id,building_id,kind,title,body,business_type,business_id,created_at,delivery_state,attempt_count,next_attempt_at,delivered_at,read_at)"
                    + " VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                sourceKey,
                recipientUserId,
                buildingId,
                kind,
                title,
                body,
                businessType,
                businessId,
                created,
                "DELIVERED",
                1,
                created,
                created,
                alreadyRead ? created : null);
    }
}
