package com.ruoyi.system.service;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.system.domain.SysJob;

/**
 * 定时任务数据访问（ry_sys_job / ry_sys_job_log）。
 */
@Service
public class RyJobService
{
    private static final Logger log = LoggerFactory.getLogger(RyJobService.class);

    private static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final int MAX_EXCEPTION_LENGTH = 2000;

    private static final int MAX_MESSAGE_LENGTH = 500;

    private static final String JOB_COLUMNS = "job_id, job_name, job_group, invoke_target, cron_expression, "
            + "misfire_policy, [concurrent], status, create_by, create_time, update_by, update_time, remark";

    private static final String LOG_COLUMNS = "job_log_id, job_name, job_group, invoke_target, job_message, "
            + "status, exception_info, create_time";

    private final JdbcTemplate jdbc;

    public RyJobService(JdbcTemplate jdbc)
    {
        this.jdbc = jdbc;
    }

    /** 幂等建表，并补一条默认示例任务。 */
    @PostConstruct
    public void initTables()
    {
        try
        {
            jdbc.execute("""
                    IF OBJECT_ID('dbo.ry_sys_job', 'U') IS NULL
                    BEGIN
                        CREATE TABLE dbo.ry_sys_job (
                            job_id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
                            job_name NVARCHAR(64) NOT NULL,
                            job_group NVARCHAR(64) NOT NULL DEFAULT 'DEFAULT',
                            invoke_target NVARCHAR(500) NOT NULL,
                            cron_expression NVARCHAR(255) NOT NULL,
                            misfire_policy NVARCHAR(1) NOT NULL DEFAULT '3',
                            [concurrent] NVARCHAR(1) NOT NULL DEFAULT '1',
                            status NVARCHAR(1) NOT NULL DEFAULT '0',
                            create_by NVARCHAR(64) NULL,
                            create_time DATETIME NULL,
                            update_by NVARCHAR(64) NULL,
                            update_time DATETIME NULL,
                            remark NVARCHAR(500) NULL
                        )
                    END
                    """);
            jdbc.execute("""
                    IF OBJECT_ID('dbo.ry_sys_job_log', 'U') IS NULL
                    BEGIN
                        CREATE TABLE dbo.ry_sys_job_log (
                            job_log_id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
                            job_name NVARCHAR(64) NULL,
                            job_group NVARCHAR(64) NULL,
                            invoke_target NVARCHAR(500) NULL,
                            job_message NVARCHAR(500) NULL,
                            status NVARCHAR(1) NOT NULL DEFAULT '0',
                            exception_info NVARCHAR(2000) NULL,
                            create_time DATETIME NULL
                        )
                    END
                    """);
            Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM dbo.ry_sys_job", Integer.class);
            if (count != null && count == 0)
            {
                jdbc.update("INSERT INTO dbo.ry_sys_job (job_name, job_group, invoke_target, cron_expression, "
                        + "misfire_policy, [concurrent], status, create_by, create_time, remark) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, GETDATE(), ?)",
                        "系统默认（无参）", "DEFAULT", "ryTask.ryNoParams", "0/30 * * * * ?",
                        "3", "1", "1", "admin", "系统默认任务（默认暂停）");
            }
        }
        catch (Exception e)
        {
            log.error("初始化定时任务表失败", e);
        }
    }

    public long countJob(String jobName, String jobGroup, String status)
    {
        List<Object> args = new ArrayList<>();
        String sql = "SELECT COUNT(*) FROM dbo.ry_sys_job" + jobWhere(jobName, jobGroup, status, args);
        Integer count = jdbc.queryForObject(sql, Integer.class, args.toArray());
        return count == null ? 0L : count.longValue();
    }

    public List<Map<String, Object>> selectJobList(String jobName, String jobGroup, String status,
            Integer pageNum, Integer pageSize)
    {
        List<Object> args = new ArrayList<>();
        String sql = "SELECT " + JOB_COLUMNS + " FROM dbo.ry_sys_job"
                + jobWhere(jobName, jobGroup, status, args)
                + " ORDER BY job_id DESC OFFSET ? ROWS FETCH NEXT ? ROWS ONLY";
        int page = pageNum == null || pageNum < 1 ? 1 : pageNum;
        int size = pageSize == null || pageSize < 1 ? 10 : Math.min(pageSize, 1000);
        args.add((page - 1) * size);
        args.add(size);
        return jdbc.query(sql, this::mapJobMap, args.toArray());
    }

    public List<SysJob> selectAllJobs()
    {
        return jdbc.query("SELECT " + JOB_COLUMNS + " FROM dbo.ry_sys_job ORDER BY job_id", this::mapJob);
    }

    public SysJob selectJobById(Long jobId)
    {
        if (jobId == null)
        {
            return null;
        }
        List<SysJob> list = jdbc.query("SELECT " + JOB_COLUMNS + " FROM dbo.ry_sys_job WHERE job_id = ?",
                this::mapJob, jobId);
        return list.isEmpty() ? null : list.get(0);
    }

    public Map<String, Object> selectJobMapById(Long jobId)
    {
        SysJob job = selectJobById(jobId);
        if (job == null)
        {
            return null;
        }
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("jobId", job.getJobId());
        map.put("jobName", job.getJobName());
        map.put("jobGroup", job.getJobGroup());
        map.put("invokeTarget", job.getInvokeTarget());
        map.put("cronExpression", job.getCronExpression());
        map.put("misfirePolicy", job.getMisfirePolicy());
        map.put("concurrent", job.getConcurrent());
        map.put("status", job.getStatus());
        map.put("createBy", job.getCreateBy());
        map.put("createTime", job.getCreateTime());
        map.put("updateBy", job.getUpdateBy());
        map.put("updateTime", job.getUpdateTime());
        map.put("remark", job.getRemark());
        map.put("nextValidTime", nextValidTime(job.getCronExpression(), job.getStatus()));
        return map;
    }

    public Long insertJob(SysJob job)
    {
        String sql = "INSERT INTO dbo.ry_sys_job (job_name, job_group, invoke_target, cron_expression, "
                + "misfire_policy, [concurrent], status, create_by, create_time, remark) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, GETDATE(), ?)";
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(sql, new String[] { "job_id" });
            ps.setString(1, job.getJobName());
            ps.setString(2, job.getJobGroup());
            ps.setString(3, job.getInvokeTarget());
            ps.setString(4, job.getCronExpression());
            ps.setString(5, job.getMisfirePolicy());
            ps.setString(6, job.getConcurrent());
            ps.setString(7, job.getStatus());
            ps.setString(8, StringUtils.isEmpty(job.getCreateBy()) ? "admin" : job.getCreateBy());
            ps.setString(9, job.getRemark());
            return ps;
        }, keyHolder);
        Number key = keyHolder.getKey();
        return key == null ? null : key.longValue();
    }

    public int updateJob(SysJob job)
    {
        String sql = "UPDATE dbo.ry_sys_job SET job_name = ?, job_group = ?, invoke_target = ?, "
                + "cron_expression = ?, misfire_policy = ?, [concurrent] = ?, status = ?, update_by = ?, "
                + "update_time = GETDATE(), remark = ? WHERE job_id = ?";
        return jdbc.update(sql, job.getJobName(), job.getJobGroup(), job.getInvokeTarget(),
                job.getCronExpression(), job.getMisfirePolicy(), job.getConcurrent(), job.getStatus(),
                StringUtils.isEmpty(job.getUpdateBy()) ? "admin" : job.getUpdateBy(), job.getRemark(),
                job.getJobId());
    }

    public int updateJobStatus(Long jobId, String status)
    {
        return jdbc.update("UPDATE dbo.ry_sys_job SET status = ?, update_time = GETDATE() WHERE job_id = ?",
                status, jobId);
    }

    public int deleteJobById(Long jobId)
    {
        return jdbc.update("DELETE FROM dbo.ry_sys_job WHERE job_id = ?", jobId);
    }

    public long countJobLog(String jobName, String jobGroup, String status)
    {
        List<Object> args = new ArrayList<>();
        String sql = "SELECT COUNT(*) FROM dbo.ry_sys_job_log" + logWhere(jobName, jobGroup, status, args);
        Integer count = jdbc.queryForObject(sql, Integer.class, args.toArray());
        return count == null ? 0L : count.longValue();
    }

    public List<Map<String, Object>> selectJobLogList(String jobName, String jobGroup, String status,
            Integer pageNum, Integer pageSize)
    {
        List<Object> args = new ArrayList<>();
        String sql = "SELECT " + LOG_COLUMNS + " FROM dbo.ry_sys_job_log"
                + logWhere(jobName, jobGroup, status, args)
                + " ORDER BY job_log_id DESC OFFSET ? ROWS FETCH NEXT ? ROWS ONLY";
        int page = pageNum == null || pageNum < 1 ? 1 : pageNum;
        int size = pageSize == null || pageSize < 1 ? 10 : Math.min(pageSize, 1000);
        args.add((page - 1) * size);
        args.add(size);
        return jdbc.query(sql, this::mapLogMap, args.toArray());
    }

    public int deleteJobLogByIds(List<Long> jobLogIds)
    {
        if (jobLogIds == null || jobLogIds.isEmpty())
        {
            return 0;
        }
        int rows = 0;
        for (Long jobLogId : jobLogIds)
        {
            if (jobLogId != null)
            {
                rows += jdbc.update("DELETE FROM dbo.ry_sys_job_log WHERE job_log_id = ?", jobLogId);
            }
        }
        return rows;
    }

    public int cleanJobLog()
    {
        return jdbc.update("DELETE FROM dbo.ry_sys_job_log");
    }

    public void insertJobLog(SysJob job, String status, String message, String exceptionInfo)
    {
        String sql = "INSERT INTO dbo.ry_sys_job_log (job_name, job_group, invoke_target, job_message, "
                + "status, exception_info, create_time) VALUES (?, ?, ?, ?, ?, ?, GETDATE())";
        jdbc.update(sql, truncate(job.getJobName(), 64), truncate(job.getJobGroup(), 64),
                truncate(job.getInvokeTarget(), MAX_MESSAGE_LENGTH), truncate(message, MAX_MESSAGE_LENGTH),
                status, truncate(exceptionInfo, MAX_EXCEPTION_LENGTH));
    }

    /** cron 下次执行时间，停用或解析失败时返回 null。 */
    public static String nextValidTime(String cron, String status)
    {
        if (!"0".equals(status) || StringUtils.isEmpty(cron))
        {
            return null;
        }
        try
        {
            LocalDateTime next = CronExpression.parse(cron.trim()).next(LocalDateTime.now());
            return next == null ? null : next.format(DATETIME);
        }
        catch (Exception e)
        {
            return null;
        }
    }

    private String jobWhere(String jobName, String jobGroup, String status, List<Object> args)
    {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        if (StringUtils.isNotEmpty(jobName))
        {
            where.append(" AND job_name LIKE ?");
            args.add("%" + jobName.trim() + "%");
        }
        if (StringUtils.isNotEmpty(jobGroup))
        {
            where.append(" AND job_group = ?");
            args.add(jobGroup);
        }
        if (StringUtils.isNotEmpty(status))
        {
            where.append(" AND status = ?");
            args.add(status);
        }
        return where.toString();
    }

    private String logWhere(String jobName, String jobGroup, String status, List<Object> args)
    {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        if (StringUtils.isNotEmpty(jobName))
        {
            where.append(" AND job_name LIKE ?");
            args.add("%" + jobName.trim() + "%");
        }
        if (StringUtils.isNotEmpty(jobGroup))
        {
            where.append(" AND job_group = ?");
            args.add(jobGroup);
        }
        if (StringUtils.isNotEmpty(status))
        {
            where.append(" AND status = ?");
            args.add(status);
        }
        return where.toString();
    }

    private SysJob mapJob(ResultSet rs, int rowNum) throws SQLException
    {
        SysJob job = new SysJob();
        job.setJobId(rs.getLong("job_id"));
        job.setJobName(rs.getString("job_name"));
        job.setJobGroup(rs.getString("job_group"));
        job.setInvokeTarget(rs.getString("invoke_target"));
        job.setCronExpression(rs.getString("cron_expression"));
        job.setMisfirePolicy(rs.getString("misfire_policy"));
        job.setConcurrent(rs.getString("concurrent"));
        job.setStatus(rs.getString("status"));
        job.setCreateBy(rs.getString("create_by"));
        job.setCreateTime(format(rs.getTimestamp("create_time")));
        job.setUpdateBy(rs.getString("update_by"));
        job.setUpdateTime(format(rs.getTimestamp("update_time")));
        job.setRemark(rs.getString("remark"));
        job.setNextValidTime(nextValidTime(job.getCronExpression(), job.getStatus()));
        return job;
    }

    private Map<String, Object> mapJobMap(ResultSet rs, int rowNum) throws SQLException
    {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("jobId", rs.getLong("job_id"));
        map.put("jobName", rs.getString("job_name"));
        map.put("jobGroup", rs.getString("job_group"));
        map.put("invokeTarget", rs.getString("invoke_target"));
        map.put("cronExpression", rs.getString("cron_expression"));
        map.put("misfirePolicy", rs.getString("misfire_policy"));
        map.put("concurrent", rs.getString("concurrent"));
        map.put("status", rs.getString("status"));
        map.put("createBy", rs.getString("create_by"));
        map.put("createTime", format(rs.getTimestamp("create_time")));
        map.put("updateBy", rs.getString("update_by"));
        map.put("updateTime", format(rs.getTimestamp("update_time")));
        map.put("remark", rs.getString("remark"));
        map.put("nextValidTime", nextValidTime(rs.getString("cron_expression"), rs.getString("status")));
        return map;
    }

    private Map<String, Object> mapLogMap(ResultSet rs, int rowNum) throws SQLException
    {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("jobLogId", rs.getLong("job_log_id"));
        map.put("jobName", rs.getString("job_name"));
        map.put("jobGroup", rs.getString("job_group"));
        map.put("invokeTarget", rs.getString("invoke_target"));
        map.put("jobMessage", rs.getString("job_message"));
        map.put("status", rs.getString("status"));
        map.put("exceptionInfo", rs.getString("exception_info"));
        map.put("createTime", format(rs.getTimestamp("create_time")));
        return map;
    }

    private String format(Timestamp timestamp)
    {
        return timestamp == null ? null : timestamp.toLocalDateTime().format(DATETIME);
    }

    private static String truncate(String value, int maxLength)
    {
        if (value == null)
        {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
