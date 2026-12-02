package com.lab.emp.service;

import com.lab.emp.dto.SalaryGenerateResult;
import com.lab.emp.config.SpringConfig;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.SpringJUnit4ClassRunner;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * 薪资生成的跨模块集成用例：把「标准表 → 考勤 → 扣款 → 落库」这条链路整体钉住。
 *
 * <p>为什么单测不足以覆盖：`SalaryRuleTest` 只证明公式对，`AttendanceStatusTest` 只证明
 * 状态推导对；而真正的错误常发生在<b>把它们串起来的地方</b>——取错生效标准、
 * 少算一次迟到、把 bonus 写成非零、重复生成覆盖已有记录。这些只有跑一次完整生成才看得见。
 *
 * <p>隔离手段：
 * <ul>
 *   <li>用专用月份 {@code 2027-03}，与任何真实或种子数据都不重叠；</li>
 *   <li>用专用员工（名称前缀 `用例_薪资员工`），工资故意写成 99999——
 *       若实现错误地取了 {@code emp.salary} 而不是薪资标准，断言会立刻失败；</li>
 *   <li>收尾删除该月全部记录，因此本用例对库是「用过即弃」，可反复执行。</li>
 * </ul>
 */
@RunWith(SpringJUnit4ClassRunner.class)
@ContextConfiguration(classes = SpringConfig.class)
public class SalaryGenerateTest {

    /** 专用月份：断言只看这个月，收尾也只清这个月。 */
    private static final String MONTH = "2027-03";

    private static final String EMP_PREFIX = "用例_薪资员工";

    /** 员工工资（故意与标准不同，用于证明取的是标准）。 */
    private static final BigDecimal EMP_SALARY = new BigDecimal("99999.00");

    /** 薪资标准：21750 / 21.75 = 1000.00，日薪为整数便于断言。 */
    private static final BigDecimal STANDARD_BASE = new BigDecimal("21750.00");

    @Autowired
    private SalaryService salaryService;

    @Autowired
    private DataSource dataSource;

    private JdbcTemplate jdbc;
    private Integer empId;

    @Before
    public void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        cleanUp();

        String dept = jdbc.queryForObject("select dept_name from dept limit 1", String.class);
        jdbc.update("insert into emp (emp_name, gender, dept, post, salary, hire_date, status,"
                        + " create_time, update_time) values (?, '男', ?, '薪资用例', ?,"
                        + " '2026-01-01', 1, now(), now())",
                EMP_PREFIX, dept, EMP_SALARY);
        empId = jdbc.queryForObject("select emp_id from emp where emp_name = ?", Integer.class, EMP_PREFIX);
        assertNotNull(empId);

        // 2025-01-01 起生效 21750，早于待生成月份，必然被选中
        jdbc.update("insert into salary_standard (emp_id, base, effective_from, create_time)"
                + " values (?, ?, '2025-01-01', now())", empId, STANDARD_BASE);

        // 该月考勤：缺勤 1 天 + 迟到 2 次 + 早退 1 次
        // 扣款应为 1000.00 × 1 + 20 × 2 + 20 × 1 = 1060.00
        insertAttendance("2027-03-02", null, null, 3);
        insertAttendance("2027-03-03", "09:20:00", "18:00:00", 1);
        insertAttendance("2027-03-04", "09:30:00", "18:10:00", 1);
        insertAttendance("2027-03-05", "08:50:00", "17:00:00", 2);
    }

    @After
    public void tearDown() {
        cleanUp();
    }

    private void insertAttendance(String date, String in, String out, int status) {
        jdbc.update("insert into attendance (emp_id, work_date, check_in, check_out, status,"
                        + " create_time, update_time) values (?, ?, ?, ?, ?, now(), now())",
                empId, date, in, out, status);
    }

    private void cleanUp() {
        jdbc.update("delete from attendance where emp_id in"
                + " (select emp_id from (select emp_id from emp where emp_name = ?) t)", EMP_PREFIX);
        jdbc.update("delete from salary_standard where emp_id in"
                + " (select emp_id from (select emp_id from emp where emp_name = ?) t)", EMP_PREFIX);
        // 该月是本用例专用的，整体清掉即可（生成会顺带给其他在职员工也建记录）
        jdbc.update("delete from salary_record where month = ?", MONTH);
        jdbc.update("delete from emp where emp_name = ?", EMP_PREFIX);
    }

    private Map<String, Object> row() {
        return jdbc.queryForMap(
                "select base, bonus, deduction, total, status from salary_record"
                        + " where emp_id = ? and month = ?", empId, MONTH);
    }

    /**
     * 生成一条记录：基数取标准而非员工当前工资，扣款按当月考勤算，实发为三者之差。
     */
    @Test
    public void generate_usesStandardAndAttendance() {
        SalaryGenerateResult result = salaryService.generate(MONTH);
        assertEquals("返回的月份应与入参一致", MONTH, result.getMonth());
        assertTrue("应至少生成本用例这一条", result.getGenerated() >= 1);

        Map<String, Object> r = row();
        assertEquals("基数必须取薪资标准而不是 emp.salary",
                0, STANDARD_BASE.compareTo((BigDecimal) r.get("base")));
        assertEquals("生成时奖金默认为 0",
                0, BigDecimal.ZERO.compareTo((BigDecimal) r.get("bonus")));
        assertEquals("扣款 = 日薪1000×缺勤1 + 20×迟到2 + 20×早退1",
                0, new BigDecimal("1060.00").compareTo((BigDecimal) r.get("deduction")));
        assertEquals("实发 = 21750 + 0 - 1060",
                0, new BigDecimal("20690.00").compareTo((BigDecimal) r.get("total")));
        assertEquals("新生成记录应为待发放", 0, ((Number) r.get("status")).intValue());
    }

    /**
     * 幂等：同一月份再生成一次，不新增、不覆盖已有记录。
     *
     * <p>这条比「生成成功」更重要——批量接口被点两次是常态，
     * 若第二次覆盖了第一次（比如有人手工调过奖金），数据会被静默改回去。
     */
    @Test
    public void generate_isIdempotent() {
        salaryService.generate(MONTH);

        // 手工改一条，模拟「生成后有人调整过奖金」
        jdbc.update("update salary_record set bonus = 500.00, total = total + 500.00"
                + " where emp_id = ? and month = ?", empId, MONTH);

        SalaryGenerateResult second = salaryService.generate(MONTH);
        assertEquals("重复生成不应新增任何记录", 0, second.getGenerated());
        assertTrue("已存在的记录应计入 skipped", second.getSkipped() >= 1);

        assertEquals("重复生成不得覆盖已调整过的奖金",
                0, new BigDecimal("500.00").compareTo((BigDecimal) row().get("bonus")));
    }
}
