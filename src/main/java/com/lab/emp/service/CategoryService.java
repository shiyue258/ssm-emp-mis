package com.lab.emp.service;

import com.lab.emp.entity.Category;

import java.util.List;

/**
 * 分类业务接口。
 *
 * <p>对外只暴露「树」而不是「扁平列表」：前端渲染的是层级结构，
 * 让每个调用方各自拼树，迟早出现两边拼法不一致（比如一处把孤儿节点丢了、
 * 一处把它当根节点）。拼树是业务规则，收敛在服务层。
 */
public interface CategoryService {

    /** 完整分类树，按同级 sortNo 升序。 */
    List<Category> tree();

    /** 单条查询，不存在时抛业务异常。 */
    Category getById(Integer categoryId);

    /** 扁平列表（含停用），供下拉框使用。 */
    List<Category> listAll();

    void add(Category category);

    void update(Category category);

    /** 删除。仍有子分类或仍有未删除的文章时拒绝。 */
    void remove(Integer categoryId);

    /** 单独启停，避免为了改一个状态把整条记录重传一遍。 */
    void changeStatus(Integer categoryId, Integer status);
}
