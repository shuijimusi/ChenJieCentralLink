package com.ruoyi.common.core.redis;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * 原若依 RedisCache 的本地内存实现。
 * 本平台未部署 Redis，这里用 ConcurrentHashMap 保持同名 API，行为对上层透明。
 *
 * @author ruoyi
 */
@SuppressWarnings(value = { "unchecked", "rawtypes" })
@Component
public class RedisCache
{
    private static final class Entry
    {
        private final Object value;
        private final long expireAt;

        private Entry(Object value, long expireAt)
        {
            this.value = value;
            this.expireAt = expireAt;
        }

        private boolean expired()
        {
            return expireAt > 0 && System.currentTimeMillis() > expireAt;
        }
    }

    private final Map<String, Entry> store = new ConcurrentHashMap<>();

    private Entry alive(String key)
    {
        Entry entry = store.get(key);
        if (entry != null && entry.expired())
        {
            store.remove(key);
            return null;
        }
        return entry;
    }

    public <T> void setCacheObject(final String key, final T value)
    {
        store.put(key, new Entry(value, 0));
    }

    public <T> void setCacheObject(final String key, final T value, final Integer timeout, final TimeUnit timeUnit)
    {
        store.put(key, new Entry(value, System.currentTimeMillis() + timeUnit.toMillis(timeout)));
    }

    public boolean expire(final String key, final long timeout)
    {
        return expire(key, timeout, TimeUnit.SECONDS);
    }

    public boolean expire(final String key, final long timeout, final TimeUnit unit)
    {
        Entry entry = alive(key);
        if (entry == null)
        {
            return false;
        }
        store.put(key, new Entry(entry.value, System.currentTimeMillis() + unit.toMillis(timeout)));
        return true;
    }

    public long getExpire(final String key)
    {
        Entry entry = alive(key);
        if (entry == null)
        {
            return -2;
        }
        return entry.expireAt > 0 ? (entry.expireAt - System.currentTimeMillis()) / 1000 : -1;
    }

    public Boolean hasKey(String key)
    {
        return alive(key) != null;
    }

    public <T> T getCacheObject(final String key)
    {
        Entry entry = alive(key);
        return entry == null ? null : (T) entry.value;
    }

    public boolean deleteObject(final String key)
    {
        return store.remove(key) != null;
    }

    public boolean deleteObject(final Collection collection)
    {
        boolean removed = false;
        for (Object key : collection)
        {
            removed |= store.remove(String.valueOf(key)) != null;
        }
        return removed;
    }

    public <T> long setCacheList(final String key, final List<T> dataList)
    {
        List<T> list = new ArrayList<>(dataList == null ? List.of() : dataList);
        store.put(key, new Entry(list, 0));
        return list.size();
    }

    public <T> List<T> getCacheList(final String key)
    {
        Entry entry = alive(key);
        return entry == null ? new ArrayList<>() : new ArrayList<>((List<T>) entry.value);
    }

    public <T> Set<T> setCacheSet(final String key, final Set<T> dataSet)
    {
        Set<T> set = new HashSet<>(dataSet == null ? Set.of() : dataSet);
        store.put(key, new Entry(set, 0));
        return set;
    }

    public <T> Set<T> getCacheSet(final String key)
    {
        Entry entry = alive(key);
        return entry == null ? new HashSet<>() : new HashSet<>((Set<T>) entry.value);
    }

    public <T> void setCacheMap(final String key, final Map<String, T> dataMap)
    {
        if (dataMap != null)
        {
            store.put(key, new Entry(new LinkedHashMap<>(dataMap), 0));
        }
    }

    public <T> Map<String, T> getCacheMap(final String key)
    {
        Entry entry = alive(key);
        return entry == null ? new LinkedHashMap<>() : new LinkedHashMap<>((Map<String, T>) entry.value);
    }

    public <T> void setCacheMapValue(final String key, final String hKey, final T value)
    {
        Entry entry = alive(key);
        Map<String, T> map = entry == null ? new LinkedHashMap<>()
                : new LinkedHashMap<>((Map<String, T>) entry.value);
        map.put(hKey, value);
        store.put(key, new Entry(map, entry == null ? 0 : entry.expireAt));
    }

    public <T> T getCacheMapValue(final String key, final String hKey)
    {
        Entry entry = alive(key);
        return entry == null ? null : ((Map<String, T>) entry.value).get(hKey);
    }

    public <T> List<T> getMultiCacheMapValue(final String key, final Collection<Object> hKeys)
    {
        Entry entry = alive(key);
        List<T> values = new ArrayList<>();
        if (entry != null)
        {
            Map<String, T> map = (Map<String, T>) entry.value;
            for (Object hKey : hKeys)
            {
                values.add(map.get(String.valueOf(hKey)));
            }
        }
        return values;
    }

    public boolean deleteCacheMapValue(final String key, final String hKey)
    {
        Entry entry = alive(key);
        if (entry == null)
        {
            return false;
        }
        Map<String, Object> map = new LinkedHashMap<>((Map<String, Object>) entry.value);
        boolean removed = map.remove(hKey) != null;
        store.put(key, new Entry(map, entry.expireAt));
        return removed;
    }

    public Collection<String> keys(final String pattern)
    {
        Pattern regex = Pattern.compile(globToRegex(pattern));
        List<String> matched = new ArrayList<>();
        for (String key : store.keySet())
        {
            if (alive(key) != null && regex.matcher(key).matches())
            {
                matched.add(key);
            }
        }
        return matched;
    }

    private String globToRegex(String pattern)
    {
        StringBuilder sb = new StringBuilder();
        for (char c : pattern.toCharArray())
        {
            switch (c)
            {
                case '*': sb.append(".*"); break;
                case '?': sb.append('.'); break;
                case '.': case '\\': case '+': case '(': case ')': case '[': case ']':
                case '{': case '}': case '^': case '$': case '|':
                    sb.append('\\').append(c); break;
                default: sb.append(c);
            }
        }
        return sb.toString();
    }
}
