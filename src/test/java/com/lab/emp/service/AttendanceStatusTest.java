package com.lab.emp.service;

import com.lab.emp.common.BusinessException;
import com.lab.emp.config.SpringConfig;
import com.lab.emp.entity.Attendance;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.SpringJUnit4ClassRunner;

import javax.sql.DataSource;
import java.time.LocalDate;
import java.time.LocalTime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * 考勤状态推导用例。
 *
 * <p>为什么必须测：状态字段是「打卡时间」的判定结论，同时被月度出勤率和薪资扣款使用。
 * 推导写错不会报错，只会让报表静默失真——比如把「迟到且早退」判成早退，
 * 出勤率不变但扣款少一档。
 *
 * <p>推导规则：两次打卡都为空 → 缺勤；上班晚于 09:00 → 迟到；下班早于 18:00 → 早退；
 * 其余 → 正常。两者同时成立时<b>按迟到记</b>。
 *
 * <p>测的是服务层而不是私有方法 {@code deriveStatus}：状态是在 {@code add()} 的校验里
 * 写回实体的，只有走公开入口才能验证「客户端传的 status 被忽略」这一关键行为。
 */
@RunWith(SpringJUnit4ClassRunner.class)
@ContextConfiguration(classes = SpringConfig.class)
public class AttendanceStatusTest {

    private static final String EMP_PREFIX = "用例_考勤员工";

    @Autowired
    private AttendanceService attendanceService;

    @Autowired
    private DataSource dataSource;

    private JdbcTemplate jdbc;
    private Integer empId;

    @Before
    public void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        cleanUp();
        // 部门名取库里实际存在的第一个，避免依赖某个固定部门被改名或删除
        String dept = jdbc.queryForObject("select dept_name from dept limit 1", String.class);
        jdbc.update("insert into emp (emp_name, gender, dept, post, salary, hire_date, status,"
                        + " create_time, update_time) values (?, '男', ?, '考勤用例', 8000.00,"
                        + " '2026-01-01', 1, now(), now())",
                EMP_PREFIX, dept);
        empId = jdbc.queryForObject("select emp_id from emp where emp_name = ?", Integer.class, EMP_PREFIX);
        assertNotNull("测试员工未能建立，后续断言无意义", empId);
    }

    @After
    public void tearDown() {
        cleanUp();
    }

    private void cleanUp() {
        jdbc.update("delete from attendance where emp_id in"
                + " (select emp_id from emp where emp_name = ?)", EMP_PREFIX);
        jdbc.update("delete from emp where emp_name = ?", EMP_PREFIX);
    }

    private Attendance addRecord(LocalDate day, LocalTime in, LocalTime out) {
        Attendance a = new Attendance();
        a.setEmpId(empId);
        a.setWorkDate(day);
        a.setCheckIn(in);
        a.setCheckOut(out);
        attendanceService.add(a);
        assertNotNull("新增考勤后主键应被回填", a.getAttId());
        return attendanceService.getById(a.getAttId());
    }

    private void expectRejected(String expectFragment, Runnable action) {
        try {
            action.run();
        } catch (BusinessException e) {
            assertTrue("提示语应包含「" + expectFragment + "」，实际为「" + e.getMessage() + "」",
                    e.getMessage().contains(expectFragment));
            return;
        }
        fail("应当被拒绝（期望提示含「" + expectFragment + "」），但操作成功了");
    }

    /** 四种状态各测一次，外加「同时迟到又早退」的优先级。 */
    @Test
    public void derivesStatusFromClockTimes() {
        assertEquals("准点上下班应为正常",
                Integer.valueOf(0), addRecord(LocalDate.of(2026, 3, 2),
                        LocalTime.of(9, 0), LocalTime.of(18, 0)).getStatus());

        assertEquals("晚于 09:00 到岗应为迟到",
                Integer.valueOf(1), addRecord(LocalDate.of(2026, 3, 3),
                        LocalTime.of(9, 1), LocalTime.of(18, 0)).getStatus());

        assertEquals("早于 18:00 离岗应为早退",
                Integer.valueOf(2), addRecord(LocalDate.of(2026, 3, 4),
                        LocalTime.of(9, 0), LocalTime.of(17, 59)).getStatus());

        assertEquals("迟到与早退同时成立时按迟到记（迟到是更主要的问题）",
                Integer.valueOf(1), addRecord(LocalDate.of(2026, 3, 5),
                        LocalTime.of(9, 30), LocalTime.of(17, 0)).getStatus());

        assertEquals("两次打卡都为空应为缺勤",
                Integer.valueOf(3), addRecord(LocalDate.of(2026, 3, 6), null, null).getStatus());
    }

    /**
     * 客户端传的 status 必须被覆盖。
     *
     * <p>这是整套推导的前提：如果客户端能把 09:35 的打卡标成「正常」，
     * 出勤率与扣款都会随之失真，而页面上看不出来。
     */
    @Test
    public void ignoresClientProvidedStatus() {
        Attendance a = new Attendance();
        a.setEmpId(empId);
        a.setWorkDate(LocalDate.of(2026, 3, 9));
        a.setCheckIn(LocalTime.of(9, 35));
        a.setCheckOut(LocalTime.of(18, 10));
        a.setStatus(0); // 客户端谎报「正常」
        attendanceService.add(a);

        assertEquals("客户端传入的状态必须被服务端推导结果覆盖",
                Integer.valueOf(1), attendanceService.getById(a.getAttId()).getStatus());
    }

    /** 打卡时间自相矛盾的两种输入要被拒绝，而不是交给数据库 CHECK 变成「系统繁忙」。 */
    @Test
    public void rejectsInconsistentClockInput() {
        expectRejected("必须同时填写", () -> {
            Attendance a = new Attendance();
            a.setEmpId(empId);
            a.setWorkDate(LocalDate.of(2026, 3, 10));
            a.setCheckIn(LocalTime.of(9, 0)); // 只填上班
            attendanceService.add(a);
        });

        expectRejected("不能早于上班打卡时间", () -> {
            Attendance a = new Attendance();
            a.setEmpId(empId);
            a.setWorkDate(LocalDate.of(2026, 3, 11));
            a.setCheckIn(LocalTime.of(18, 0));
            a.setCheckOut(LocalTime.of(9, 0));
            attendanceService.add(a);
        });

        expectRejected("已有考勤记录", () -> {
            addRecord(LocalDate.of(2026, 3, 12), LocalTime.of(9, 0), LocalTime.of(18, 0));
            addRecord(LocalDate.of(2026, 3, 12), LocalTime.of(9, 0), LocalTime.of(18, 0));
        });
    }
}
