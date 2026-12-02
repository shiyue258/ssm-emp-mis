package com.lab.emp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lab.emp.entity.SalaryRecord;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;

/**
 * 薪资持久层。
 *
 * <p>除继承来的通用 CRUD，额外提供一个「插入或忽略」语句，供按月生成使用。
 * 原因见 {@code SalaryServiceImpl#generate}：批量生成被设计为幂等，两个人同时点
 * 「按月生成」时，后一个不应该拿到错误——而普通 INSERT 撞唯一键会抛异常，
 * 并发时还可能升级成 InnoDB 死锁。
 */
public interface SalaryRecordMapper extends BaseMapper<SalaryRecord> {

    /**
     * 插入一条薪资记录；若 {@code (emp_id, month)} 已存在则静默跳过。
     *
     * <p>注意：{@code create_time} / {@code update_time} 由调用方显式赋值。
     * MyBatis-Plus 的自动填充只作用于它自己注入的 insert 方法，自定义语句不会触发。
     *
     * @return 实际插入的行数：1 表示新插入，0 表示该员工本月已有记录
     */
    @Insert("INSERT IGNORE INTO salary_record"
            + " (emp_id, month, base, bonus, deduction, total, status, create_time, update_time)"
            + " VALUES (#{r.empId}, #{r.month}, #{r.base}, #{r.bonus}, #{r.deduction},"
            + " #{r.total}, #{r.status}, #{r.createTime}, #{r.updateTime})")
    int insertIgnore(@Param("r") SalaryRecord record);
}
