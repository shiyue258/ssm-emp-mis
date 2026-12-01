package com.lab.emp.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lab.emp.dto.AttendanceSummaryVO;
import com.lab.emp.entity.Attendance;

import java.util.List;

/** 考勤业务接口。 */
public interface AttendanceService {

    /**
     * 分页查询。
     *
     * @param empId 员工 ID，为空表示不限
     * @param month 月份 YYYY-MM，为空表示不限
     */
    Page<Attendance> page(Integer empId, String month, int page, int size);

    Attendance getById(Integer attId);

    /** 登记考勤；同一员工同一天重复登记会被拒绝。 */
    void add(Attendance attendance);

    /** 修改考勤；改动员工或日期时同样要查重。 */
    void update(Attendance attendance);

    void remove(Integer attId);

    /** 某月的按人汇总。 */
    List<AttendanceSummaryVO> summary(String month);

    /**
     * 有考勤记录的月份，倒序，最多 12 个。
     *
     * <p>界面默认查「当月」，但跨月之后当月往往是空的——演示时打开考勤看到一片空白，
     * 很容易被误判成功能坏了。有了这个接口，前端可以回落到「最近有数据的月份」。
     */
    List<String> months();
}
