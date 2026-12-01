package com.lab.emp.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lab.emp.common.BusinessException;
import com.lab.emp.entity.Article;
import com.lab.emp.entity.Category;
import com.lab.emp.mapper.ArticleMapper;
import com.lab.emp.mapper.CategoryMapper;
import com.lab.emp.service.ArticleService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 文章业务实现。
 *
 * <p><b>状态机</b>（每一步都是单向的，失败即整体拒绝）：
 * <pre>
 *   0 草稿 --submit--> 1 待审 --publish--> 2 已发布 --offline--> 3 已下架
 * </pre>
 * 编辑只允许 0/1 两种状态：已发布的内容改了就直接对外生效，等于绕过审核；
 * 已下架的保留为历史，重新发布要走「另建草稿」而不是原地复活。
 *
 * <p><b>并发控制有两层</b>：
 * <ul>
 *   <li>状态流转用 {@code WHERE status = 期望值} 做条件更新——两人同时点「发布」，
 *       只有一个能改到行，另一个拿到 0 行受影响；</li>
 *   <li>内容编辑用 {@code @Version} 乐观锁——两人同时编辑同一篇，后提交的版本号对不上，
 *       更新 0 行，前端提示刷新重试。这比加悲观锁轻，也比「后写覆盖先写」诚实。</li>
 * </ul>
 *
 * <p><b>服务端字段</b>：{@code status}、{@code author}、{@code publishTime} 一律不接受
 * 客户端赋值，更新前显式置空（MyBatis-Plus 默认忽略 null 字段）。
 */
@Service
public class ArticleServiceImpl implements ArticleService {

    private static final int DEFAULT_SIZE = 10;
    private static final int MAX_SIZE = 100;

    private static final int DRAFT = 0;
    private static final int REVIEWING = 1;
    private static final int PUBLISHED = 2;
    private static final int OFFLINE = 3;

    private final ArticleMapper articleMapper;
    private final CategoryMapper categoryMapper;

    public ArticleServiceImpl(ArticleMapper articleMapper, CategoryMapper categoryMapper) {
        this.articleMapper = articleMapper;
        this.categoryMapper = categoryMapper;
    }

    @Override
    public Page<Article> page(String title, Integer categoryId, Integer status, int page, int size) {
        int pageNo = page < 1 ? 1 : page;
        int pageSize = size < 1 ? DEFAULT_SIZE : Math.min(size, MAX_SIZE);

        LambdaQueryWrapper<Article> wrapper = new LambdaQueryWrapper<>();
        wrapper.like(StringUtils.hasText(title), Article::getTitle, title)
                .eq(categoryId != null, Article::getCategoryId, categoryId)
                .eq(status != null, Article::getStatus, status)
                .orderByDesc(Article::getUpdateTime)
                .orderByDesc(Article::getArticleId);
        Page<Article> result = articleMapper.selectPage(new Page<>(pageNo, pageSize), wrapper);
        fillCategoryNames(result.getRecords());
        // 列表不返回正文：一页 10 条正文可能有几十 KB，列表页又用不到。
        // 编辑时由前端按 ID 单独取详情，顺带拿到版本号。
        result.getRecords().forEach(a -> a.setContent(null));
        return result;
    }

    @Override
    public Article getById(Integer articleId) {
        Article article = articleMapper.selectById(articleId);
        if (article == null) {
            throw new BusinessException("文章不存在：" + articleId);
        }
        fillCategoryNames(List.of(article));
        return article;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void add(Article article, String operator) {
        ensureCategoryEnabled(article.getCategoryId());
        article.setArticleId(null);
        article.setStatus(DRAFT);
        article.setAuthor(operator);
        article.setPublishTime(null);
        article.setVersion(0);
        article.setDeleted(0);
        articleMapper.insert(article);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(Article article) {
        if (article.getArticleId() == null) {
            throw new BusinessException("文章 ID 不能为空");
        }
        Article existing = getById(article.getArticleId());
        if (existing.getStatus() == PUBLISHED) {
            throw new BusinessException("已发布的文章不能直接编辑，请先下架");
        }
        if (existing.getStatus() == OFFLINE) {
            throw new BusinessException("已下架的文章不能再编辑，请新建草稿");
        }
        if (article.getVersion() == null) {
            throw new BusinessException("缺少版本号，请刷新页面后重试");
        }
        ensureCategoryEnabled(article.getCategoryId());

        // 这三个字段只由服务端维护，客户端传什么都不作数
        article.setStatus(null);
        article.setAuthor(null);
        article.setPublishTime(null);
        article.setDeleted(null);

        int rows = articleMapper.updateById(article);
        if (rows == 0) {
            throw new BusinessException("该文章已被他人修改，请刷新后重试");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void remove(Integer articleId) {
        Article article = getById(articleId);
        if (article.getStatus() == PUBLISHED) {
            throw new BusinessException("已发布的文章需先下架才能删除");
        }
        articleMapper.deleteById(articleId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void submit(Integer articleId) {
        getById(articleId);
        int rows = transit(articleId, DRAFT, REVIEWING, null);
        if (rows == 0) {
            throw new BusinessException("只有草稿可以提交审核");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void publish(Integer articleId) {
        getById(articleId);
        int rows = transit(articleId, REVIEWING, PUBLISHED, LocalDateTime.now());
        if (rows == 0) {
            throw new BusinessException("只有待审的文章可以发布");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void offline(Integer articleId) {
        getById(articleId);
        int rows = transit(articleId, PUBLISHED, OFFLINE, null);
        if (rows == 0) {
            throw new BusinessException("只有已发布的文章可以下架");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int batchPublish(List<Integer> ids) {
        List<Article> list = requireAll(ids, REVIEWING, "待审");
        LocalDateTime now = LocalDateTime.now();
        int rows = articleMapper.update(null, new LambdaUpdateWrapper<Article>()
                .in(Article::getArticleId, ids)
                .eq(Article::getStatus, REVIEWING)
                .set(Article::getStatus, PUBLISHED)
                .set(Article::getPublishTime, now)
                .setSql("version = version + 1"));
        if (rows != list.size()) {
            // 预检查到更新之间有人改了状态：整批回滚，不做"部分成功"
            throw new BusinessException("部分文章状态已变化，请刷新后重试");
        }
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int batchOffline(List<Integer> ids) {
        List<Article> list = requireAll(ids, PUBLISHED, "已发布");
        int rows = articleMapper.update(null, new LambdaUpdateWrapper<Article>()
                .in(Article::getArticleId, ids)
                .eq(Article::getStatus, PUBLISHED)
                .set(Article::getStatus, OFFLINE)
                .setSql("version = version + 1"));
        if (rows != list.size()) {
            throw new BusinessException("部分文章状态已变化，请刷新后重试");
        }
        return rows;
    }

    /**
     * 单篇状态流转。
     *
     * <p>用「条件更新」而不是「先查再改」：两个管理员同时点发布时，
     * 先查再改会让两次都读到待审、两次都写成功；条件更新只有一个能命中。
     *
     * @param publishTime 非 null 时一并写入发布时间
     * @return 受影响行数，0 表示当前状态不满足前置条件
     */
    private int transit(Integer articleId, int from, int to, LocalDateTime publishTime) {
        LambdaUpdateWrapper<Article> wrapper = new LambdaUpdateWrapper<Article>()
                .eq(Article::getArticleId, articleId)
                .eq(Article::getStatus, from)
                .set(Article::getStatus, to)
                .setSql("version = version + 1");
        if (publishTime != null) {
            wrapper.set(Article::getPublishTime, publishTime);
        }
        return articleMapper.update(null, wrapper);
    }

    /** 批量操作的前置校验：全部存在、全部处于期望状态。 */
    private List<Article> requireAll(List<Integer> ids, int expectedStatus, String statusName) {
        if (ids == null || ids.isEmpty()) {
            throw new BusinessException("请先选择文章");
        }
        List<Integer> distinct = new ArrayList<>(new LinkedHashSet<>(ids));
        List<Article> list = articleMapper.selectBatchIds(distinct);
        if (list.size() != distinct.size()) {
            throw new BusinessException("存在已删除或不存在的文章，请刷新后重试");
        }
        List<String> wrong = new ArrayList<>();
        for (Article a : list) {
            if (a.getStatus() == null || a.getStatus() != expectedStatus) {
                wrong.add("《" + a.getTitle() + "》");
            }
        }
        if (!wrong.isEmpty()) {
            throw new BusinessException("以下文章不是" + statusName + "状态：" + String.join("、", wrong));
        }
        return list;
    }

    /** 只允许把文章挂在启用状态的分类下。 */
    private void ensureCategoryEnabled(Integer categoryId) {
        if (categoryId == null) {
            throw new BusinessException("所属分类不能为空");
        }
        Category category = categoryMapper.selectById(categoryId);
        if (category == null) {
            throw new BusinessException("分类不存在：" + categoryId);
        }
        if (category.getStatus() == null || category.getStatus() != 1) {
            throw new BusinessException("分类「" + category.getCategoryName() + "」已停用，不能挂载文章");
        }
    }

    /** 一次查回分类名，避免逐行查询造成 N+1。 */
    private void fillCategoryNames(List<Article> records) {
        if (records == null || records.isEmpty()) {
            return;
        }
        Set<Integer> ids = new LinkedHashSet<>();
        for (Article a : records) {
            if (a.getCategoryId() != null) {
                ids.add(a.getCategoryId());
            }
        }
        if (ids.isEmpty()) {
            return;
        }
        Map<Integer, String> names = new HashMap<>();
        for (Category c : categoryMapper.selectBatchIds(ids)) {
            names.put(c.getCategoryId(), c.getCategoryName());
        }
        for (Article a : records) {
            a.setCategoryName(names.getOrDefault(a.getCategoryId(), "已删除分类"));
        }
    }
}
