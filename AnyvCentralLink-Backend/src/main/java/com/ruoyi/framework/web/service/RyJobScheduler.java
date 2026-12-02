package com.ruoyi.framework.web.service;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.stereotype.Component;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.common.utils.spring.SpringUtils;
import com.ruoyi.system.domain.SysJob;
import com.ruoyi.system.service.RyJobService;

/**
 * 定时任务调度：ThreadPoolTaskScheduler + CronTrigger，按 ry_sys_job.status='0' 注册/注销。
 */
@Component
public class RyJobScheduler implements ApplicationListener<ApplicationReadyEvent>
{
    private static final Logger log = LoggerFactory.getLogger(RyJobScheduler.class);

    private final RyJobService jobService;

    private final Map<Long, ScheduledFuture<?>> scheduledTasks = new ConcurrentHashMap<>();

    private final Set<Long> runningJobs = ConcurrentHashMap.newKeySet();

    private ThreadPoolTaskScheduler taskScheduler;

    public RyJobScheduler(RyJobService jobService)
    {
        this.jobService = jobService;
    }

    @PostConstruct
    public void init()
    {
        taskScheduler = new ThreadPoolTaskScheduler();
        taskScheduler.setPoolSize(5);
        taskScheduler.setThreadNamePrefix("ry-job-");
        taskScheduler.setWaitForTasksToCompleteOnShutdown(true);
        taskScheduler.setAwaitTerminationSeconds(30);
        taskScheduler.initialize();
    }

    @PreDestroy
    public void destroy()
    {
        if (taskScheduler != null)
        {
            taskScheduler.shutdown();
        }
        scheduledTasks.clear();
    }

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event)
    {
        refreshAll();
    }

    /** 启动时加载全部启用任务。 */
    public void refreshAll()
    {
        try
        {
            List<SysJob> jobs = jobService.selectAllJobs();
            for (SysJob job : jobs)
            {
                register(job);
            }
            log.info("定时任务调度加载完成，共 {} 个任务", jobs.size());
        }
        catch (Exception e)
        {
            log.error("加载定时任务失败", e);
        }
    }

    /** 新增/修改/状态变更后刷新单个任务。 */
    public void refresh(Long jobId)
    {
        if (jobId == null)
        {
            return;
        }
        cancel(jobId);
        SysJob job = jobService.selectJobById(jobId);
        if (job == null)
        {
            return;
        }
        register(job);
    }

    /** 取消任务调度（删除任务时调用）。 */
    public void cancel(Long jobId)
    {
        if (jobId == null)
        {
            return;
        }
        ScheduledFuture<?> future = scheduledTasks.remove(jobId);
        if (future != null)
        {
            future.cancel(false);
        }
    }

    /** 手动执行一次，异步执行并写日志，接口立即返回。 */
    public void runOnce(Long jobId)
    {
        SysJob job = jobService.selectJobById(jobId);
        if (job == null)
        {
            return;
        }
        taskScheduler.execute(() -> execute(job));
    }

    private void register(SysJob job)
    {
        if (job == null || job.getJobId() == null)
        {
            return;
        }
        if (!"0".equals(job.getStatus()))
        {
            return;
        }
        if (StringUtils.isEmpty(job.getCronExpression()))
        {
            log.warn("定时任务 [{}({})] 未配置 cron 表达式，跳过调度", job.getJobName(), job.getJobId());
            return;
        }
        try
        {
            CronTrigger trigger = new CronTrigger(job.getCronExpression().trim());
            ScheduledFuture<?> future = taskScheduler.schedule(() -> execute(job), trigger);
            if (future != null)
            {
                scheduledTasks.put(job.getJobId(), future);
                log.info("注册定时任务 [{}({})]，cron={}", job.getJobName(), job.getJobId(),
                        job.getCronExpression());
            }
        }
        catch (Exception e)
        {
            log.error("定时任务 [{}({})] cron 表达式解析失败：{}", job.getJobName(), job.getJobId(),
                    job.getCronExpression(), e);
        }
    }

    private void execute(SysJob job)
    {
        boolean forbidConcurrent = !"0".equals(job.getConcurrent());
        if (forbidConcurrent && !runningJobs.add(job.getJobId()))
        {
            log.warn("定时任务 [{}({})] 上次执行尚未结束，本次跳过", job.getJobName(), job.getJobId());
            return;
        }

        long start = System.currentTimeMillis();
        String status;
        String message;
        String exceptionInfo = null;
        try
        {
            invoke(job.getInvokeTarget());
            status = "0";
            message = "执行成功，调用目标：" + job.getInvokeTarget();
        }
        catch (Throwable t)
        {
            status = "1";
            message = "执行失败，调用目标：" + job.getInvokeTarget();
            exceptionInfo = rootMessage(t);
            log.error("定时任务 [{}({})] 执行失败", job.getJobName(), job.getJobId(), t);
        }
        finally
        {
            runningJobs.remove(job.getJobId());
        }

        long cost = System.currentTimeMillis() - start;
        try
        {
            jobService.insertJobLog(job, status, message + "，耗时：" + cost + " ms", exceptionInfo);
        }
        catch (Exception e)
        {
            log.error("写入定时任务日志失败", e);
        }
    }

    /**
     * 解析并执行 invokeTarget：beanName.methodName 或 beanName.methodName(params)。
     */
    private void invoke(String invokeTarget) throws Exception
    {
        if (StringUtils.isEmpty(invokeTarget))
        {
            throw new IllegalArgumentException("调用目标不能为空");
        }
        String target = invokeTarget.trim();
        String head;
        List<String> rawArgs = new ArrayList<>();
        int leftParen = target.indexOf('(');
        if (leftParen >= 0)
        {
            int rightParen = target.lastIndexOf(')');
            if (rightParen < leftParen)
            {
                throw new IllegalArgumentException("调用目标格式错误：" + invokeTarget);
            }
            head = target.substring(0, leftParen).trim();
            rawArgs = splitArgs(target.substring(leftParen + 1, rightParen).trim());
        }
        else
        {
            head = target;
        }

        int dot = head.lastIndexOf('.');
        if (dot <= 0 || dot == head.length() - 1)
        {
            throw new IllegalArgumentException("调用目标格式错误：" + invokeTarget);
        }
        String beanToken = head.substring(0, dot).trim();
        String methodName = head.substring(dot + 1).trim();
        Object bean = resolveBean(beanToken);
        Method method = findMethod(bean, methodName, rawArgs.size());
        Object[] args = convertArgs(method, rawArgs);
        try
        {
            method.invoke(bean, args);
        }
        catch (InvocationTargetException e)
        {
            Throwable cause = e.getTargetException();
            if (cause instanceof Exception)
            {
                throw (Exception) cause;
            }
            throw new RuntimeException(cause);
        }
    }

    private Object resolveBean(String beanToken)
    {
        if (SpringUtils.containsBean(beanToken))
        {
            return SpringUtils.getBean(beanToken);
        }
        int dot = beanToken.lastIndexOf('.');
        String simpleName = dot >= 0 ? beanToken.substring(dot + 1) : beanToken;
        if (SpringUtils.containsBean(simpleName))
        {
            return SpringUtils.getBean(simpleName);
        }
        String decapitalized = Character.toLowerCase(simpleName.charAt(0)) + simpleName.substring(1);
        if (SpringUtils.containsBean(decapitalized))
        {
            return SpringUtils.getBean(decapitalized);
        }
        return SpringUtils.getBean(beanToken);
    }

    private Method findMethod(Object bean, String methodName, int paramCount)
    {
        for (Method method : bean.getClass().getMethods())
        {
            if (method.getName().equals(methodName) && method.getParameterCount() == paramCount)
            {
                return method;
            }
        }
        throw new IllegalArgumentException("未找到调用方法：" + bean.getClass().getName() + "."
                + methodName + "（" + paramCount + " 个参数）");
    }

    private Object[] convertArgs(Method method, List<String> rawArgs)
    {
        Class<?>[] types = method.getParameterTypes();
        Object[] args = new Object[types.length];
        for (int i = 0; i < types.length; i++)
        {
            args[i] = convertValue(rawArgs.get(i), types[i]);
        }
        return args;
    }

    private Object convertValue(String raw, Class<?> type)
    {
        String value = raw == null ? "" : raw.trim();
        if (value.length() >= 2)
        {
            boolean singleQuoted = value.startsWith("'") && value.endsWith("'");
            boolean doubleQuoted = value.startsWith("\"") && value.endsWith("\"");
            if (singleQuoted || doubleQuoted)
            {
                value = value.substring(1, value.length() - 1);
            }
        }
        if (type == String.class || type == Object.class || type == CharSequence.class)
        {
            return value;
        }
        if (type == boolean.class || type == Boolean.class)
        {
            return Boolean.parseBoolean(value);
        }
        if (type == int.class || type == Integer.class)
        {
            return Integer.parseInt(value);
        }
        if (type == long.class || type == Long.class)
        {
            return Long.parseLong(value.replaceAll("[lL]$", ""));
        }
        if (type == double.class || type == Double.class)
        {
            return Double.parseDouble(value);
        }
        if (type == float.class || type == Float.class)
        {
            return Float.parseFloat(value);
        }
        return value;
    }

    /** 按逗号拆分参数，忽略单/双引号内的逗号。 */
    private List<String> splitArgs(String argsText)
    {
        List<String> args = new ArrayList<>();
        if (StringUtils.isEmpty(argsText))
        {
            return args;
        }
        StringBuilder current = new StringBuilder();
        char quote = 0;
        for (int i = 0; i < argsText.length(); i++)
        {
            char c = argsText.charAt(i);
            if (quote != 0)
            {
                current.append(c);
                if (c == quote)
                {
                    quote = 0;
                }
            }
            else if (c == '\'' || c == '"')
            {
                quote = c;
                current.append(c);
            }
            else if (c == ',')
            {
                args.add(current.toString());
                current.setLength(0);
            }
            else
            {
                current.append(c);
            }
        }
        args.add(current.toString());
        return args;
    }

    private String rootMessage(Throwable throwable)
    {
        Throwable current = throwable;
        while (current.getCause() != null && current.getCause() != current)
        {
            current = current.getCause();
        }
        return current.getMessage() == null ? current.toString() : current.getMessage();
    }
}
