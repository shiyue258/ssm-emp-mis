package com.lab.emp.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lab.emp.entity.Category;
import org.apache.ibatis.annotations.Mapper;

/** 分类 Mapper，全部走 BaseMapper 通用方法，无 XML。 */
@Mapper
public interface CategoryMapper extends BaseMapper<Category> {
}
