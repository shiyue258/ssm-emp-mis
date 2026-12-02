package com.lab.emp.service;

import com.lab.emp.common.BusinessException;
import com.lab.emp.config.SpringConfig;
import com.lab.emp.entity.Article;
import com.lab.emp.entity.Category;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit4.SpringJUnit4ClassRunner;

import javax.sql.DataSource;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * 内容域的两组核心规则：分类树的层级与环、文章状态机与乐观锁。
 *
 * <p>这两块逻辑此前只有 <code>scripts/verify_cms.sh</code> 用 HTTP 覆盖，
 * 而脚本只打印结果、不做断言，等于「跑过但没判过」。规则的正确性应该由
 * 能自己失败的用例来守：本类不依赖 Tomcat、不依赖种子数据，自建自清。
 *
 * <p>断言分两类：非法操作断言「抛出业务异常且提示语包含关键片段」，
 * 合法流转断言「落库后的状态值」——只看有没有抛异常是不够的，
 * 状态可能被改成了另一个合法但错误的值。
 */
@RunWith(SpringJUnit4ClassRunner.class)
@ContextConfiguration(classes = SpringConfig.class)
public class ContentDomainTest {

    /** 本用例创建的数据统一带这个前缀，收尾时按前缀精确清理。 */
    private static final String PREFIX = "用例_";

    private static final int DRAFT = 0;
    private static final int PENDING = 1;
    private static final int PUBLISHED = 2;
    private static final int OFFLINE = 3;

    @Autowired
    private CategoryService categoryService;

    @Autowired
    private ArticleService articleService;

    @Autowired
    private DataSource dataSource;

    private JdbcTemplate jdbc;

    @Before
    public void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        cleanUp();
    }

    @After
    public void tearDown() {
        cleanUp();
    }

    /**
     * 清理必须自底向上：category 有自引用外键，直接删父节点会被子节点挡住。
     * 每一轮只删「没有子节点」的那些，最多三轮（整棵树最深 3 层）。
     */
    private void cleanUp() {
        jdbc.update("delete from article where title like ?", PREFIX + "%");
        for (int pass = 0; pass < 4; pass++) {
            int deleted = jdbc.update(
                    "delete from category where category_name like ? and not exists ("
                            + " select 1 from (select category_id, parent_id from category) c"
                            + " where c.parent_id = category.category_id)",
                    PREFIX + "%");
            if (deleted == 0) {
                break;
            }
        }
    }

    private Category newCategory(String name, Integer parentId) {
        Category c = new Category();
        c.setCategoryName(PREFIX + name);
        c.setParentId(parentId);
        categoryService.add(c);
        assertNotNull("新增分类后主键应被回填，否则后续断言会失去指向", c.getCategoryId());
        return c;
    }

    private Article newArticle(Integer categoryId, String title) {
        Article a = new Article();
        a.setTitle(PREFIX + title);
        a.setCategoryId(categoryId);
        a.setContent("用例正文");
        articleService.add(a, "junit");
        assertNotNull(a.getArticleId());
        return a;
    }

    /** 断言某个操作必然被业务规则拒绝，且提示语包含指定片段。 */
    private void expectRejected(String expectFragment, Runnable action) {
        try {
            action.run();
        } catch (BusinessException e) {
            assertTrue("提示语应包含「" + expectFragment + "」，实际为「" + e.getMessage() + "」",
                    e.getMessage().contains(expectFragment));
            return;
        }
        fail("应当被拒绝（期望提示含「" + expectFragment + "」），但操作成功了");
    }

    /**
     * 分类最多 3 层：根 → 子 → 孙合法，第 4 层必须拒绝。
     *
     * <p>只测「第 4 层被拒」不够——如果层级计算整体写错（比如永远返回 0），
     * 第 4 层同样会被拒。因此先断言 3 层能建出来，再断言第 4 层不行。
     */
    @Test
    public void category_depthIsLimitedToThreeLevels() {
        Category l1 = newCategory("层级1", null);
        Category l2 = newCategory("层级2", l1.getCategoryId());
        Category l3 = newCategory("层级3", l2.getCategoryId());

        assertEquals("第 3 层应挂在第 2 层下", l2.getCategoryId(),
                categoryService.getById(l3.getCategoryId()).getParentId());

        expectRejected("最多 3 层", () -> {
            Category l4 = new Category();
            l4.setCategoryName(PREFIX + "层级4");
            l4.setParentId(l3.getCategoryId());
            categoryService.add(l4);
        });
    }

    /**
     * 环检测：把父级设成自己的子孙会形成环，必须拒绝；设成自己同样拒绝。
     *
     * <p>环一旦落库，{@code tree()} 递归拼树会栈溢出，是比「删不掉」更严重的故障，
     * 所以这里同时覆盖「自指」和「指回子孙」两种形态。
     */
    @Test
    public void category_rejectsCyclicParent() {
        Category a = newCategory("环A", null);
        Category b = newCategory("环B", a.getCategoryId());

        expectRejected("不能是自己的子孙", () -> {
            Category moved = new Category();
            moved.setCategoryId(a.getCategoryId());
            moved.setCategoryName(PREFIX + "环A");
            moved.setParentId(b.getCategoryId());
            categoryService.update(moved);
        });

        expectRejected("不能是自己", () -> {
            Category self = new Category();
            self.setCategoryId(b.getCategoryId());
            self.setCategoryName(PREFIX + "环B");
            self.setParentId(b.getCategoryId());
            categoryService.update(self);
        });
    }

    /**
     * 文章状态机：草稿 → 待审 → 已发布 → 已下架，跨状态跳转一律拒绝。
     *
     * <p>同时验证「发布写入 publishTime」与「已发布不可直接编辑」这两条附带规则，
     * 它们和状态本身是同一组业务约束。
     */
    @Test
    public void article_followsStateMachine() {
        Category cat = newCategory("流程分类", null);
        Article art = newArticle(cat.getCategoryId(), "状态流转");
        Integer id = art.getArticleId();

        assertEquals(Integer.valueOf(DRAFT), articleService.getById(id).getStatus());

        // 草稿不能直接发布，必须先提交审核
        expectRejected("只有待审的文章可以发布", () -> articleService.publish(id));

        articleService.submit(id);
        assertEquals(Integer.valueOf(PENDING), articleService.getById(id).getStatus());

        // 重复提交应被拒
        expectRejected("只有草稿可以提交审核", () -> articleService.submit(id));

        articleService.publish(id);
        Article published = articleService.getById(id);
        assertEquals(Integer.valueOf(PUBLISHED), published.getStatus());
        assertNotNull("发布必须写入 publishTime，否则前端无法按发布时间排序", published.getPublishTime());

        expectRejected("已发布的文章不能直接编辑", () -> {
            published.setContent("绕过状态直接改");
            articleService.update(published);
        });

        articleService.offline(id);
        assertEquals(Integer.valueOf(OFFLINE), articleService.getById(id).getStatus());

        expectRejected("已下架的文章不能", () -> {
            Article offline = articleService.getById(id);
            offline.setContent("下架后继续改");
            articleService.update(offline);
        });
    }

    /**
     * 乐观锁：拿旧版本号提交必须失败。
     *
     * <p>模拟的是真实场景——两个人同时打开编辑框，后者手里是过期版本。
     * 断言「第二次被拒」而不是「version 变成 1」，因为后者只能证明加一，
     * 证明不了并发保护。
     */
    @Test
    public void article_rejectsStaleVersionUpdate() {
        Category cat = newCategory("并发分类", null);
        Article art = newArticle(cat.getCategoryId(), "并发编辑");
        Integer id = art.getArticleId();

        Article first = articleService.getById(id);
        assertEquals("新建文章版本号应为 0", Integer.valueOf(0), first.getVersion());
        first.setContent("第一次修改");
        articleService.update(first);
        assertEquals("成功更新后版本号应加一", Integer.valueOf(1), articleService.getById(id).getVersion());

        Article stale = articleService.getById(id);
        stale.setVersion(0);
        stale.setContent("基于旧版本提交");
        expectRejected("已被他人修改", () -> articleService.update(stale));

        assertEquals("被拒之后正文不应被覆盖", "第一次修改", articleService.getById(id).getContent());
    }
}
