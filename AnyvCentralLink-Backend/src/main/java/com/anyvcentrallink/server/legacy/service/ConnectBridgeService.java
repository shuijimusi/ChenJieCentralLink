package com.anyvcentrallink.server.legacy.service;

import com.anyvcentrallink.server.legacy.entity.ConnectBridgeInfo;
import com.anyvcentrallink.server.legacy.mapper.ConnectBridgeMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * 连接器主表服务，MyBatis-Plus 实现（对齐若依分层：Controller → Service → Mapper）。
 */
@Service
@RequiredArgsConstructor
public class ConnectBridgeService {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ConnectBridgeMapper bridgeMapper;

    public Page<ConnectBridgeInfo> page(String keyword, String isOnline, int pageNum, int pageSize) {
        // SQL Server 不允许 COUNT 子查询里带 ORDER BY：count 用无排序条件，列表再单独排序
        long total = bridgeMapper.selectCount(buildWrapper(keyword, isOnline));
        LambdaQueryWrapper<ConnectBridgeInfo> listWrapper = buildWrapper(keyword, isOnline);
        listWrapper.orderByDesc(ConnectBridgeInfo::getId);
        Page<ConnectBridgeInfo> page = new Page<>(Math.max(pageNum, 1), Math.max(pageSize, 1), false);
        page.setRecords(bridgeMapper.selectPage(page, listWrapper).getRecords());
        page.setTotal(total);
        return page;
    }

    private LambdaQueryWrapper<ConnectBridgeInfo> buildWrapper(String keyword, String isOnline) {
        LambdaQueryWrapper<ConnectBridgeInfo> wrapper = new LambdaQueryWrapper<>();
        wrapper.apply("ISNULL(del_flag,0)=0");
        if (StringUtils.hasText(keyword)) {
            wrapper.and(w -> w.like(ConnectBridgeInfo::getName, keyword)
                    .or().like(ConnectBridgeInfo::getType, keyword)
                    .or().like(ConnectBridgeInfo::getDescribe, keyword)
                    .or().like(ConnectBridgeInfo::getUrl, keyword));
        }
        if (StringUtils.hasText(isOnline)) {
            wrapper.apply("ISNULL(is_online,0)={0}", Integer.parseInt(isOnline));
        }
        return wrapper;
    }

    public ConnectBridgeInfo getById(Long id) {
        if (id == null) {
            return null;
        }
        ConnectBridgeInfo info = bridgeMapper.selectById(id);
        return info != null && (info.getDelFlag() == null || info.getDelFlag() == 0) ? info : null;
    }

    @Transactional
    public boolean add(ConnectBridgeInfo info) {
        String now = now();
        info.setId(null);
        info.setDelFlag(0);
        info.setIsOnline(info.getIsOnline() == null ? 0 : info.getIsOnline());
        info.setCreateTime(now);
        info.setUpdateTime(now);
        return bridgeMapper.insert(info) > 0;
    }

    @Transactional
    public boolean edit(ConnectBridgeInfo info) {
        info.setUpdateTime(now());
        return bridgeMapper.updateById(info) > 0;
    }

    @Transactional
    public boolean removeById(Long id) {
        ConnectBridgeInfo info = new ConnectBridgeInfo();
        info.setId(id);
        info.setDelFlag(1);
        info.setUpdateTime(now());
        return bridgeMapper.updateById(info) > 0;
    }

    @Transactional
    public boolean setOnline(Long id, Integer isOnline) {
        ConnectBridgeInfo current = getById(id);
        if (current == null) {
            return false;
        }
        int target = isOnline != null ? (isOnline == 1 ? 1 : 0) : (current.getIsOnline() != null && current.getIsOnline() == 1 ? 0 : 1);
        ConnectBridgeInfo update = new ConnectBridgeInfo();
        update.setId(id);
        update.setIsOnline(target);
        update.setUpdateTime(now());
        return bridgeMapper.updateById(update) > 0;
    }

    @Transactional
    public boolean setCategory(List<Long> ids, String platform, String subProduct, String version) {
        for (Long id : ids) {
            ConnectBridgeInfo update = new ConnectBridgeInfo();
            update.setId(id);
            update.setPlatform(platform);
            update.setSubProduct(subProduct);
            update.setVersion(version);
            update.setUpdateTime(now());
            bridgeMapper.updateById(update);
        }
        return true;
    }

    private static String now() {
        return LocalDateTime.now().format(TIME_FORMAT);
    }
}
