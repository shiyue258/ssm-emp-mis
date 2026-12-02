package com.lab.emp.common;

import org.junit.Test;

import java.math.BigDecimal;

import static org.junit.Assert.assertEquals;

/**
 * 薪资规则的纯计算用例（不启动 Spring、不连数据库）。
 *
 * <p>为什么单独测这一层：扣款金额是「考勤 → 薪资」链路的终点，一旦算错，
 * 页面上的数字看起来仍然合理（都是两位小数、都为正），只能靠用例守住。
 * 这里把两个容易出错的点钉死：
 * <ul>
 *   <li>日薪折算必须 <b>四舍五入到分</b>，不能截断——10000/21.75 截断会少一分；</li>
 *   <li>迟到早退是 <b>按次固定扣</b>，不随工资高低变化。</li>
 * </ul>
 */
public class SalaryRuleTest {

    private static final BigDecimal ZERO = new BigDecimal("0.00");

    /** 日薪 = 月薪 / 21.75，四舍五入到两位。 */
    @Test
    public void dailyWage_roundsHalfUpToCent() {
        // 10000 / 21.75 = 459.7701149...，截断会得到 459.77，四舍五入同样是 459.77
        assertEquals(new BigDecimal("459.77"), SalaryRule.dailyWage(new BigDecimal("10000")));
        // 18500 / 21.75 = 850.5747126... -> 850.57
        assertEquals(new BigDecimal("850.57"), SalaryRule.dailyWage(new BigDecimal("18500")));
        // 2175 能被 21.75 整除，结果必须精确为 100.00 而不是 100
        assertEquals(new BigDecimal("100.00"), SalaryRule.dailyWage(new BigDecimal("2175")));
        // 2176 / 21.75 = 100.0459770...，第三位是 5，HALF_UP 应进位到 100.05（截断会是 100.04）
        assertEquals(new BigDecimal("100.05"), SalaryRule.dailyWage(new BigDecimal("2176")));
    }

    /** 基本工资为空时不应抛异常，按 0 处理（新员工尚未定薪的场景）。 */
    @Test
    public void dailyWage_nullBaseIsZero() {
        // BigDecimal 的 equals 会比较 scale，ZERO 与 0.00 并不相等，因此用 compareTo
        assertEquals(0, SalaryRule.dailyWage(null).compareTo(ZERO));
    }

    /** 扣款 = 缺勤天数 × 日薪 + 迟到次数 × 20 + 早退次数 × 20。 */
    @Test
    public void deductionOf_combinesAbsenceAndFixedPenalties() {
        // 850.57 × 1 + 20 × 2 + 20 × 1 = 910.57
        assertEquals(new BigDecimal("910.57"),
                SalaryRule.deductionOf(new BigDecimal("18500"), 1, 2, 1));
        // 无缺勤、无迟到早退 -> 0.00，必须是两位小数，避免前端显示成 0 或 0.0
        assertEquals(ZERO, SalaryRule.deductionOf(new BigDecimal("18500"), 0, 0, 0));
        // 两天缺勤：850.57 × 2 = 1701.14
        assertEquals(new BigDecimal("1701.14"),
                SalaryRule.deductionOf(new BigDecimal("18500"), 2, 0, 0));
    }

    /** 迟到早退是固定金额，与工资高低无关——这条规则若被改成按比例，用例必须红。 */
    @Test
    public void penalties_areFixedAmountsRegardlessOfSalary() {
        BigDecimal low = SalaryRule.deductionOf(new BigDecimal("6000"), 0, 1, 1);
        BigDecimal high = SalaryRule.deductionOf(new BigDecimal("60000"), 0, 1, 1);
        assertEquals(new BigDecimal("40.00"), low);
        assertEquals(new BigDecimal("40.00"), high);
        assertEquals("迟到与早退应同为 20 元/次",
                SalaryRule.LATE_PENALTY, SalaryRule.EARLY_PENALTY);
        assertEquals("月计薪天数应为法定 21.75",
                new BigDecimal("21.75"), SalaryRule.MONTHLY_WORK_DAYS);
    }
}
