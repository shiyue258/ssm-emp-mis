package com.lab.emp.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import javax.validation.constraints.Max;
import javax.validation.constraints.Min;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 内容分类，对应表 {@code ssm_emp.category}。
 *
 * <p>用 {@code parentId = null} 表示根分类，而不是 {@code 0}：自引用外键要求父值
 * 必须是已存在的主键，{@code 0} 不是合法主键，写死会被数据库直接拒绝。
 *
 * <p>排序号只在**同级**之间有比较意义，跨层级比大小没有业务含义。
 *
 * <p>{@code children} 不是表字段，仅用于把扁平列表组装成树返回给前端；
 * 加了 {@code @TableField(exist = false)} 后 MyBatis-Plus 不会把它当列处理。
 */
@Data
@TableName("category")
public class Category implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "category_id", type = IdType.AUTO)
    private Integer categoryId;

    /** 父分类 ID，null 表示根分类。 */
    private Integer parentId;

    @NotBlank(message = "分类名称不能为空")
    @Size(max = 50, message = "分类名称长度不能超过 50")
    private String categoryName;

    /** 同级排序号，小的在前；不传时由服务层补 0。 */
    @Min(value = 0, message = "排序号不能为负数")
    private Integer sortNo;

    /** 1 启用 / 0 停用；不传时由服务层补 1。 */
    @Min(value = 0, message = "状态只能是 0 或 1")
    @Max(value = 1, message = "状态只能是 0 或 1")
    private Integer status;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    /** 子分类，仅用于树形返回，不是数据库列。 */
    @TableField(exist = false)
    private List<Category> children;
}
