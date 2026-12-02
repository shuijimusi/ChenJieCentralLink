package com.anyvcentrallink.server.legacy;

import lombok.Data;

import java.util.List;

/**
 * 若依分页返回结构（ZR.Admin 的 PagerInfo 同构）：data.result + data.totalNum。
 */
@Data
public class TableDataInfo {

    private List<?> result;
    private long totalNum;

    public static TableDataInfo of(List<?> rows, long total) {
        TableDataInfo info = new TableDataInfo();
        info.setResult(rows);
        info.setTotalNum(total);
        return info;
    }
}
