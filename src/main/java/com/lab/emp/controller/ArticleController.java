package com.lab.emp.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lab.emp.common.LoginUser;
import com.lab.emp.common.RequirePermission;
import com.lab.emp.common.Result;
import com.lab.emp.entity.Article;
import com.lab.emp.service.ArticleService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpSession;
import javax.validation.Valid;
import java.util.List;

/**
 * 文章接口。
 *
 * <p>权限按动作拆成三档，而不是「能写就能发布」：
 * <ul>
 *   <li>{@code art:read} —— 查看列表与详情；</li>
 *   <li>{@code art:write} —— 新建、编辑、删除、提交审核；</li>
 *   <li>{@code art:audit} —— 发布、下架、批量发布/下架。</li>
 * </ul>
 * 拆开的原因很实际：内容编辑不该拥有发布权，否则「审核流程」只是界面上的一段文字。
 *
 * <p>作者取自会话而不是请求体：客户端能改的只有标题、分类、正文。
 */
@RestController
@RequestMapping("/articles")
public class ArticleController {

    private final ArticleService articleService;

    public ArticleController(ArticleService articleService) {
        this.articleService = articleService;
    }

    /** 分页 + 多条件：标题模糊、分类精确、状态精确。 */
    @RequirePermission("art:read")
    @GetMapping
    public Result<Page<Article>> page(@RequestParam(required = false) String title,
                                      @RequestParam(required = false) Integer categoryId,
                                      @RequestParam(required = false) Integer status,
                                      @RequestParam(defaultValue = "1") int page,
                                      @RequestParam(defaultValue = "10") int size) {
        return Result.ok(articleService.page(title, categoryId, status, page, size));
    }

    /** 单条查询。 */
    @RequirePermission("art:read")
    @GetMapping("/{id}")
    public Result<Article> get(@PathVariable("id") Integer id) {
        return Result.ok(articleService.getById(id));
    }

    /** 新建，落库即草稿。 */
    @RequirePermission("art:write")
    @PostMapping
    public Result<Void> add(@RequestBody @Valid Article article, HttpSession session) {
        articleService.add(article, currentUsername(session));
        return Result.ok();
    }

    /** 编辑，仅草稿与待审可改，带乐观锁。 */
    @RequirePermission("art:write")
    @PutMapping
    public Result<Void> update(@RequestBody @Valid Article article) {
        articleService.update(article);
        return Result.ok();
    }

    /** 删除（逻辑删除）。 */
    @RequirePermission("art:write")
    @DeleteMapping("/{id}")
    public Result<Void> remove(@PathVariable("id") Integer id) {
        articleService.remove(id);
        return Result.ok();
    }

    /** 提交审核：草稿 → 待审。 */
    @RequirePermission("art:write")
    @PutMapping("/{id}/submit")
    public Result<Void> submit(@PathVariable("id") Integer id) {
        articleService.submit(id);
        return Result.ok();
    }

    /** 发布：待审 → 已发布。 */
    @RequirePermission("art:audit")
    @PutMapping("/{id}/publish")
    public Result<Void> publish(@PathVariable("id") Integer id) {
        articleService.publish(id);
        return Result.ok();
    }

    /** 下架：已发布 → 已下架。 */
    @RequirePermission("art:audit")
    @PutMapping("/{id}/offline")
    public Result<Void> offline(@PathVariable("id") Integer id) {
        articleService.offline(id);
        return Result.ok();
    }

    /** 批量发布，返回实际影响条数。 */
    @RequirePermission("art:audit")
    @PutMapping("/batch/publish")
    public Result<Integer> batchPublish(@RequestBody List<Integer> ids) {
        return Result.ok(articleService.batchPublish(ids));
    }

    /** 批量下架，返回实际影响条数。 */
    @RequirePermission("art:audit")
    @PutMapping("/batch/offline")
    public Result<Integer> batchOffline(@RequestBody List<Integer> ids) {
        return Result.ok(articleService.batchOffline(ids));
    }

    /** 会话里的登录账号；拦截器已保证存在，这里只做取值与兜底。 */
    private String currentUsername(HttpSession session) {
        Object value = session.getAttribute(LoginUser.SESSION_KEY);
        return (value instanceof LoginUser) ? ((LoginUser) value).getUsername() : "anonymous";
    }
}
