package com.lab.emp.controller;

import com.lab.emp.common.RequirePermission;
import com.lab.emp.common.Result;
import com.lab.emp.entity.Category;
import com.lab.emp.service.CategoryService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.validation.Valid;
import java.util.List;

/**
 * 内容分类接口。
 *
 * <p>两个查询入口分工明确：
 * <ul>
 *   <li>{@code GET /categories} 返回**树**，给分类管理页用；</li>
 *   <li>{@code GET /categories/all} 返回**扁平列表**（含停用），给文章表单的分类下拉用——
 *       下拉需要「停用」项也显示出来并置灰，树形结构在这里反而碍事。</li>
 * </ul>
 * 分开而不是用一个 {@code ?flat=true} 开关：返回结构不同的接口塞进同一个路径，
 * 调用方必须读文档才知道拿到的是树还是数组。
 */
@RestController
@RequestMapping("/categories")
public class CategoryController {

    private final CategoryService categoryService;

    public CategoryController(CategoryService categoryService) {
        this.categoryService = categoryService;
    }

    /** 分类树，按同级排序号升序。 */
    @RequirePermission("cat:read")
    @GetMapping
    public Result<List<Category>> tree() {
        return Result.ok(categoryService.tree());
    }

    /** 扁平列表，供下拉框使用（含停用项）。 */
    @RequirePermission("cat:read")
    @GetMapping("/all")
    public Result<List<Category>> all() {
        return Result.ok(categoryService.listAll());
    }

    /** 单条查询。 */
    @RequirePermission("cat:read")
    @GetMapping("/{id}")
    public Result<Category> get(@PathVariable("id") Integer id) {
        return Result.ok(categoryService.getById(id));
    }

    /** 新增。 */
    @RequirePermission("cat:write")
    @PostMapping
    public Result<Void> add(@RequestBody @Valid Category category) {
        category.setCategoryId(null);
        categoryService.add(category);
        return Result.ok();
    }

    /** 修改（含调整父级）。 */
    @RequirePermission("cat:write")
    @PutMapping
    public Result<Void> update(@RequestBody @Valid Category category) {
        if (category.getCategoryId() == null) {
            return Result.fail("分类 ID 不能为空");
        }
        categoryService.update(category);
        return Result.ok();
    }

    /** 删除。仍有子分类或文章时返回业务失败。 */
    @RequirePermission("cat:write")
    @DeleteMapping("/{id}")
    public Result<Void> remove(@PathVariable("id") Integer id) {
        categoryService.remove(id);
        return Result.ok();
    }

    /** 单独启停。 */
    @RequirePermission("cat:write")
    @PutMapping("/{id}/status")
    public Result<Void> changeStatus(@PathVariable("id") Integer id,
                                     @RequestParam Integer status) {
        categoryService.changeStatus(id, status);
        return Result.ok();
    }
}
