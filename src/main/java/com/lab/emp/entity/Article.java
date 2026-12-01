package com.lab.emp.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Size;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 文章，对应表 {@code ssm_emp.article}。
 *
 * <p><b>状态与版本号都由服务端控制</b>，不接受前端传值：
 * <ul>
 *   <li>{@code status}：若允许客户端直接设成「已发布」，审核流程就形同虚设；</li>
 *   <li>{@code author}：取登录态，否则任何人都能把文章署名成别人；</li>
 *   <li>{@code version}：由 {@code @Version} 在更新时维护，客户端只在编辑时回传
 *       自己读到的旧值，用于判断「是否已被他人改动」。</li>
 * </ul>
 * 更新前服务层会把这三个字段置空，MyBatis-Plus 默认忽略 null 字段，从而不会被覆盖。
 */
@Data
@TableName("article")
public class Article implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "article_id", type = IdType.AUTO)
    private Integer articleId;

    @NotBlank(message = "文章标题不能为空")
    @Size(max = 120, message = "文章标题长度不能超过 120")
    private String title;

    @NotNull(message = "所属分类不能为空")
    private Integer categoryId;

    /** 创建人账号，服务端从会话取，前端传入一律忽略。 */
    private String author;

    @NotBlank(message = "正文不能为空")
    @Size(max = 20000, message = "正文长度不能超过 20000")
    private String content;

    /** 0 草稿 / 1 待审 / 2 已发布 / 3 已下架，流转规则见 ArticleServiceImpl。 */
    private Integer status;

    private LocalDateTime publishTime;

    /** 乐观锁版本号，由 MyBatis-Plus 的 OptimisticLockerInnerInterceptor 维护。 */
    @Version
    private Integer version;

    /** 逻辑删除：0 正常 / 1 已删。 */
    @TableLogic
    private Integer deleted;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

    /** 分类名称，仅列表展示用，不是数据库列。 */
    @TableField(exist = false)
    private String categoryName;
}
