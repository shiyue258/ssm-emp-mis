package com.lab.emp.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 数据库级命名锁（MySQL {@code GET_LOCK}）。
 *
 * <p>用途：让「同一个月只允许一个批量任务在跑」。批量生成会连续插入几十行，
 * 多个事务同时插同一索引区间时会互相等待并最终死锁；应用内的锁只能覆盖单实例，
 * 而事务边界（提交发生在方法返回之后）又让 synchronized 无法包住提交。
 * 命名锁由数据库裁决，锁在事务提交后才释放，正好补上这两点。
 *
 * <p>为什么可以安全地用：Spring 在一个事务内把同一个连接绑定到当前线程，
 * 因此 {@code GET_LOCK} 与 {@code RELEASE_LOCK} 一定作用在同一个会话上。
 * 调用方必须在 finally 中释放——否则锁会留在归还给连接池的连接上。
 */
public interface DbLockMapper {

    /**
     * 获取命名锁，等待最多 {@code timeoutSeconds} 秒。
     *
     * @return 1 成功；0 等待超时；NULL 表示出错
     */
    @Select("SELECT GET_LOCK(#{key}, #{timeoutSeconds})")
    Integer getLock(@Param("key") String key, @Param("timeoutSeconds") int timeoutSeconds);

    /**
     * 释放命名锁。
     *
     * @return 1 释放成功；0 锁不属于当前会话；NULL 锁不存在
     */
    @Select("SELECT RELEASE_LOCK(#{key})")
    Integer releaseLock(@Param("key") String key);
}
