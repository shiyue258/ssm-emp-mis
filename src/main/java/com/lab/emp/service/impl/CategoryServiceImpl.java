package com.lab.emp.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.lab.emp.common.BusinessException;
import com.lab.emp.entity.Article;
import com.lab.emp.entity.Category;
import com.lab.emp.mapper.ArticleMapper;
import com.lab.emp.mapper.CategoryMapper;
import com.lab.emp.service.CategoryService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 分类业务实现。
 *
 * <p>四个约束决定了本类的形状：
 * <ol>
 *   <li><b>层级上限 3 层</b>——课程场景里超过 3 层，前端缩进就开始难读；
 *       与其让数据长成任意深度再在界面上硬撑，不如在写入时就拒绝；</li>
 *   <li><b>禁止环</b>——把父分类改成自己的子孙，会让整棵树永远遍历不到自己，
 *       表现为「分类从列表里消失」，排查成本极高；</li>
 *   <li><b>删除守卫</b>——还有子分类或文章时拒绝删除，与部门删除同一套思路；</li>
 *   <li><b>根层同名靠预检查</b>——{@code (parent_id, category_name)} 唯一键对
 *       {@code parent_id IS NULL} 不生效（SQL 标准里 NULL 互不相等），
 *       所以根层重名只能由这里拦。</li>
 * </ol>
 */
@Service
public class CategoryServiceImpl implements CategoryService {

    /** 最大层级：根为第 1 层。 */
    private static final int MAX_DEPTH = 3;

    private final CategoryMapper categoryMapper;
    private final ArticleMapper articleMapper;

    public CategoryServiceImpl(CategoryMapper categoryMapper, ArticleMapper articleMapper) {
        this.categoryMapper = categoryMapper;
        this.articleMapper = articleMapper;
    }

    @Override
    public List<Category> tree() {
        List<Category> all = categoryMapper.selectList(new LambdaQueryWrapper<Category>()
                .orderByAsc(Category::getSortNo)
                .orderByAsc(Category::getCategoryId));

        Map<Integer, Category> index = new LinkedHashMap<>();
        for (Category c : all) {
            c.setChildren(new ArrayList<>());
            index.put(c.getCategoryId(), c);
        }
        List<Category> roots = new ArrayList<>();
        for (Category c : all) {
            Category parent = (c.getParentId() == null) ? null : index.get(c.getParentId());
            if (parent == null) {
                // 父节点为 null 两种情况：本来就是根，或父节点已被删除（脏数据）。
                // 后者不能丢——丢了下级分类会"凭空消失"，提成根节点至少还能看见并修复。
                roots.add(c);
            } else {
                parent.getChildren().add(c);
            }
        }
        return roots;
    }

    @Override
    public List<Category> listAll() {
        return categoryMapper.selectList(new LambdaQueryWrapper<Category>()
                .orderByAsc(Category::getSortNo)
                .orderByAsc(Category::getCategoryId));
    }

    @Override
    public Category getById(Integer categoryId) {
        Category category = categoryMapper.selectById(categoryId);
        if (category == null) {
            throw new BusinessException("分类不存在：" + categoryId);
        }
        return category;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void add(Category category) {
        if (category.getSortNo() == null) {
            category.setSortNo(0);
        }
        if (category.getStatus() == null) {
            category.setStatus(1);
        }
        validateParent(category.getParentId(), null);
        ensureNameAvailable(category.getParentId(), category.getCategoryName(), null);
        categoryMapper.insert(category);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(Category category) {
        Category existing = getById(category.getCategoryId());
        validateParent(category.getParentId(), existing.getCategoryId());
        ensureNameAvailable(category.getParentId(), category.getCategoryName(), existing.getCategoryId());

        // 父分类变了要重新算深度：A 从根挪到第 2 层，A 的子树整体下移一层
        if (!sameParent(existing.getParentId(), category.getParentId())) {
            int movedDepth = depthOf(category.getParentId()) + 1 + heightOf(existing.getCategoryId());
            if (movedDepth > MAX_DEPTH) {
                throw new BusinessException("移动后层级将超过 " + MAX_DEPTH + " 层，请先整理子分类");
            }
        }
        categoryMapper.updateById(category);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void remove(Integer categoryId) {
        Category category = getById(categoryId);

        long children = categoryMapper.selectCount(new LambdaQueryWrapper<Category>()
                .eq(Category::getParentId, categoryId));
        if (children > 0) {
            throw new BusinessException("该分类下仍有 " + children + " 个子分类，无法删除");
        }

        long articles = articleMapper.selectCount(new LambdaQueryWrapper<Article>()
                .eq(Article::getCategoryId, categoryId));
        if (articles > 0) {
            throw new BusinessException("该分类下仍有 " + articles + " 篇文章，无法删除");
        }
        categoryMapper.deleteById(category.getCategoryId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void changeStatus(Integer categoryId, Integer status) {
        if (status == null || (status != 0 && status != 1)) {
            throw new BusinessException("状态只能是 0 或 1");
        }
        getById(categoryId);
        Category patch = new Category();
        patch.setCategoryId(categoryId);
        patch.setStatus(status);
        categoryMapper.updateById(patch);
    }

    /**
     * 校验父分类：存在、不是自己、不是自己的子孙、不超深度。
     *
     * @param parentId  目标父分类，null 表示根
     * @param selfId    修改时传自身 ID，新增传 null
     */
    private void validateParent(Integer parentId, Integer selfId) {
        if (parentId == null) {
            return;
        }
        Category parent = categoryMapper.selectById(parentId);
        if (parent == null) {
            throw new BusinessException("父分类不存在：" + parentId);
        }
        if (selfId != null) {
            if (parentId.equals(selfId)) {
                throw new BusinessException("父分类不能是自己");
            }
            if (isDescendant(parentId, selfId)) {
                throw new BusinessException("父分类不能是自己的子孙，否则会形成环");
            }
        }
        if (depthOf(parentId) + 1 > MAX_DEPTH) {
            throw new BusinessException("分类层级最多 " + MAX_DEPTH + " 层");
        }
    }

    /** 从 nodeId 向上找，能否走到 ancestorId。 */
    private boolean isDescendant(Integer nodeId, Integer ancestorId) {
        Integer cursor = nodeId;
        int guard = 0;
        while (cursor != null && guard++ <= MAX_DEPTH + 2) {
            if (cursor.equals(ancestorId)) {
                return true;
            }
            Category node = categoryMapper.selectById(cursor);
            cursor = (node == null) ? null : node.getParentId();
        }
        return false;
    }

    /** 节点深度：根为 1。 */
    private int depthOf(Integer categoryId) {
        if (categoryId == null) {
            return 0;
        }
        int depth = 0;
        Integer cursor = categoryId;
        int guard = 0;
        while (cursor != null && guard++ <= MAX_DEPTH + 2) {
            depth++;
            Category node = categoryMapper.selectById(cursor);
            cursor = (node == null) ? null : node.getParentId();
        }
        return depth;
    }

    /** 以 categoryId 为根的子树高度（自身算 1 层）。 */
    private int heightOf(Integer categoryId) {
        List<Category> children = categoryMapper.selectList(new LambdaQueryWrapper<Category>()
                .eq(Category::getParentId, categoryId));
        int max = 1;
        for (Category child : children) {
            max = Math.max(max, 1 + heightOf(child.getCategoryId()));
        }
        return max;
    }

    private boolean sameParent(Integer a, Integer b) {
        return (a == null && b == null) || (a != null && a.equals(b));
    }

    /** 同一父级下分类名唯一；根层（parentId 为 null）由这里兜底。 */
    private void ensureNameAvailable(Integer parentId, String categoryName, Integer excludeId) {
        if (!StringUtils.hasText(categoryName)) {
            return;
        }
        LambdaQueryWrapper<Category> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(Category::getCategoryName, categoryName);
        if (parentId == null) {
            wrapper.isNull(Category::getParentId);
        } else {
            wrapper.eq(Category::getParentId, parentId);
        }
        if (excludeId != null) {
            wrapper.ne(Category::getCategoryId, excludeId);
        }
        if (categoryMapper.selectCount(wrapper) > 0) {
            throw new BusinessException("同级下已存在同名分类：" + categoryName);
        }
    }
}
