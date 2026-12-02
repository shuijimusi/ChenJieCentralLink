package com.anyvcentrallink.server.common;

import org.springframework.beans.BeanWrapper;
import org.springframework.beans.BeanWrapperImpl;

import java.beans.PropertyDescriptor;

/** 局部更新：只覆盖请求中非 null 的字段，语义等同 mock 的 { ...existing, ...payload }。 */
public final class MergeUtil {

    private MergeUtil() {
    }

    public static <T> T copyNonNull(T source, T target) {
        if (source == null || target == null) {
            return target;
        }
        BeanWrapper src = new BeanWrapperImpl(source);
        BeanWrapper dst = new BeanWrapperImpl(target);
        for (PropertyDescriptor pd : src.getPropertyDescriptors()) {
            String name = pd.getName();
            if ("class".equals(name)) {
                continue;
            }
            Object value = src.getPropertyValue(name);
            if (value == null || !dst.isWritableProperty(name)) {
                continue;
            }
            Class<?> targetType = dst.getPropertyType(name);
            if (targetType != null && targetType.isAssignableFrom(value.getClass())) {
                dst.setPropertyValue(name, value);
            }
        }
        return target;
    }
}
