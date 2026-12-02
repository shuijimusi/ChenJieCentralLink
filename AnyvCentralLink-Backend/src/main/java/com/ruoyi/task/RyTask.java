package com.ruoyi.task;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 定时任务可执行示例（对齐若依 ryTask）。
 */
@Component("ryTask")
public class RyTask
{
    private static final Logger log = LoggerFactory.getLogger(RyTask.class);

    /** 无参方法。 */
    public void ryNoParams()
    {
        log.info("执行定时任务示例方法：ryNoParams()");
    }

    /** 单参数方法。 */
    public void ryParams(String params)
    {
        log.info("执行定时任务示例方法：ryParams({})", params);
    }

    /** 多参数方法。 */
    public void ryMultipleParams(String s, Boolean b, Long l)
    {
        log.info("执行定时任务示例方法：ryMultipleParams({}, {}, {})", s, b, l);
    }
}
