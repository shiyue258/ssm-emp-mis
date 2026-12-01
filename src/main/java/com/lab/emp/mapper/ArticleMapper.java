package com.lab.emp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lab.emp.entity.Article;
import org.apache.ibatis.annotations.Mapper;

/** 文章 Mapper，全部走 BaseMapper 通用方法，无 XML。 */
@Mapper
public interface ArticleMapper extends BaseMapper<Article> {
}
