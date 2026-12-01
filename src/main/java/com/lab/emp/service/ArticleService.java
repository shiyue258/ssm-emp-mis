package com.lab.emp.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lab.emp.entity.Article;

import java.util.List;

/**
 * 文章业务接口。
 *
 * <p>状态流转全部收在这里（而非控制器）：控制器只做协议适配，一旦有人加了新的入口
 * （比如批量导入），也必须调用同一组方法，绕不过状态校验。
 *
 * <p>状态定义：0 草稿 → 1 待审 → 2 已发布 → 3 已下架。
 */
public interface ArticleService {

    /** 分页 + 多条件：标题模糊、分类精确、状态精确。 */
    Page<Article> page(String title, Integer categoryId, Integer status, int page, int size);

    Article getById(Integer articleId);

    /** 新建，状态固定为草稿，作者取登录账号。 */
    void add(Article article, String operator);

    /** 编辑，仅草稿与待审可改；带乐观锁校验。 */
    void update(Article article);

    /** 删除（逻辑删除）；已发布的必须先下架。 */
    void remove(Integer articleId);

    /** 草稿 → 待审。 */
    void submit(Integer articleId);

    /** 待审 → 已发布，同时记录发布时间。 */
    void publish(Integer articleId);

    /** 已发布 → 已下架。 */
    void offline(Integer articleId);

    /** 批量发布：要求全部为待审，任一不合规则整体失败。 */
    int batchPublish(List<Integer> ids);

    /** 批量下架：要求全部为已发布。 */
    int batchOffline(List<Integer> ids);
}
