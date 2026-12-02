package com.anyvcentrallink.server.web.legacy;

import com.anyvcentrallink.server.legacy.AjaxResult;
import com.anyvcentrallink.server.legacy.TableDataInfo;
import com.anyvcentrallink.server.legacy.entity.ConnectBridgeInfo;
import com.anyvcentrallink.server.legacy.service.ConnectBridgeService;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 连接器主表接口，1:1 对齐 C# BridgeController（/connect/bridge/*），
 * MyBatis-Plus 分层实现，供内嵌的 C# Vue 页面直接调用。
 */
@RestController
@RequestMapping("/connect/bridge")
@RequiredArgsConstructor
public class LegacyConnectBridgeController {

    private final ConnectBridgeService bridgeService;

    @PostMapping("/list")
    public AjaxResult list(@RequestBody(required = false) Map<String, Object> query,
                           @RequestParam(defaultValue = "1") int pageNum,
                           @RequestParam(defaultValue = "20") int pageSize) {
        Map<String, Object> q = query == null ? Map.of() : query;
        Page<ConnectBridgeInfo> page = bridgeService.page(
                str(q.get("Keyword")), str(q.get("IsOnline")), pageNum, pageSize);
        return AjaxResult.success(TableDataInfo.of(page.getRecords(), page.getTotal()));
    }

    @PostMapping("/query")
    public AjaxResult query(@RequestBody Map<String, Object> body) {
        Long id = longVal(body.get("id"));
        if (id == null) {
            return AjaxResult.error("标识异常，返回空值");
        }
        ConnectBridgeInfo info = bridgeService.getById(id);
        return info == null ? AjaxResult.error("数据不存在") : AjaxResult.success(info);
    }

    @PostMapping("/add")
    public AjaxResult add(@RequestBody Map<String, Object> body) {
        return bridgeService.add(fromBody(body)) ? AjaxResult.success() : AjaxResult.error("新增失败");
    }

    @PostMapping("/edit")
    public AjaxResult edit(@RequestBody Map<String, Object> body) {
        ConnectBridgeInfo info = fromBody(body);
        if (info.getId() == null) {
            return AjaxResult.error("数据不存在");
        }
        return bridgeService.edit(info) ? AjaxResult.success() : AjaxResult.error("数据不存在");
    }

    @PostMapping("/remove")
    public AjaxResult remove(@RequestBody List<Map<String, Object>> body) {
        if (body == null || body.isEmpty()) {
            return AjaxResult.error("删除数据不能为空");
        }
        for (Map<String, Object> item : body) {
            Long id = longVal(item.get("id"));
            if (id != null) {
                bridgeService.removeById(id);
            }
        }
        return AjaxResult.success();
    }

    @PostMapping("/setOnline")
    public AjaxResult setOnline(@RequestBody Map<String, Object> body) {
        Long id = longVal(body.get("id"));
        if (id == null) {
            return AjaxResult.error("数据不存在");
        }
        Integer isOnline = intVal(body.get("isOnline"));
        return bridgeService.setOnline(id, isOnline) ? AjaxResult.success() : AjaxResult.error("数据不存在");
    }

    @PostMapping("/setCategory")
    public AjaxResult setCategory(@RequestBody Map<String, Object> body) {
        Object idsObj = body.get("ids");
        if (!(idsObj instanceof List<?> rawIds) || rawIds.isEmpty()) {
            return AjaxResult.error("请先选择要归类的连接器");
        }
        List<Long> ids = new ArrayList<>();
        for (Object item : rawIds) {
            Long id = longVal(item);
            if (id != null) {
                ids.add(id);
            }
        }
        bridgeService.setCategory(ids, str(body.get("platform")), str(body.get("subProduct")), str(body.get("version")));
        return AjaxResult.success();
    }

    private ConnectBridgeInfo fromBody(Map<String, Object> body) {
        ConnectBridgeInfo info = new ConnectBridgeInfo();
        info.setId(longVal(body.get("id")));
        info.setName(str(body.get("name")));
        info.setType(str(body.get("type")));
        info.setDescribe(str(body.get("describe")));
        info.setUrl(str(body.get("url")));
        info.setPlatform(str(body.get("platform")));
        info.setSubProduct(str(body.get("subProduct")));
        info.setVersion(str(body.get("version")));
        info.setIsOnline(intVal(body.get("isOnline")));
        return info;
    }

    private static String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static Long longVal(Object value) {
        Number number = numberVal(value);
        return number == null ? null : number.longValue();
    }

    private static Integer intVal(Object value) {
        Number number = numberVal(value);
        return number == null ? null : number.intValue();
    }

    private static Number numberVal(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number;
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
