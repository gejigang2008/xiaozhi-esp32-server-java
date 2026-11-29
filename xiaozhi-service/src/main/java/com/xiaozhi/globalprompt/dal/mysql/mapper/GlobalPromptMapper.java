package com.xiaozhi.globalprompt.dal.mysql.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.xiaozhi.globalprompt.dal.mysql.dataobject.GlobalPromptDO;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface GlobalPromptMapper extends BaseMapper<GlobalPromptDO> {
}
