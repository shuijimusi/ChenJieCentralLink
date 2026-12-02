/**
 * 工具目录「内置快照」—— 仅用于后端 /ai/tool/catalog 接口尚未就绪时的页面预览。
 *
 * 权威来源永远是后端：PlatformToolsService.Build() 里 AiTools.Register 注册了什么，
 * 这里就只是它的一个静态抄本。后端接口通了以后本文件可以整个删掉，
 * 页面会自动改用后端返回的数据（见 index.vue 的 loadCatalog）。
 *
 * 字段说明：
 *   name        —— 工具名（就是模型看到的 function name，也是分组里存的字符串）
 *   description —— 工具描述（模型看到的说明，直接影响它会不会选这个工具）
 *   family      —— 所属工具族，仅用于页面归类展示
 *   level       —— 危险级别：read 只读 / write 写入 / danger 删除
 */

/**
 * 工具族颜色表。
 *
 * ⚠️ key 必须与后端 AiToolMetadata.Families 的键**完全一致** ——
 *    后端 /ai/tool/catalog 返回的 family 就是这些键（kb / sql / bridge / stream / skill / jobs / platform / other）。
 *    这里只负责给每个族配色和中文名；族是否存在以目录数据为准，
 *    所以后端新增族时页面不会把它整族吞掉（见 index.vue 的 observedFamilies），
 *    最坏情况只是没有配色、标签退回族键。
 */
export const FAMILIES = [
  { key: 'platform', label: '平台基础', color: '#0ea5e9' },
  { key: 'kb', label: '知识库', color: '#22c55e' },
  { key: 'bridge', label: '连接器与接口', color: '#6366f1' },
  { key: 'sql', label: 'SQL 数据源与查询', color: '#14b8a6' },
  { key: 'stream', label: '连接流', color: '#ec4899' },
  { key: 'skill', label: '技能', color: '#3b82f6' },
  { key: 'jobs', label: '定时任务', color: '#f97316' },
  { key: 'other', label: '其他', color: '#94a3b8' }
]

export const TOOL_CATALOG_SNAPSHOT = [
  // ---------- 平台基础 ----------
  {
    name: 'get_current_time',
    description: '获取当前系统时间',
    family: 'platform',
    level: 'read'
  },
  {
    name: 'query_global_param',
    description: '根据 key 查询平台全局参数的值',
    family: 'platform',
    level: 'read'
  },
  {
    name: 'workspace_put',
    description:
      '把数据写入当前会话的工作区（后端内存暂存区）：① 工具返回的数据太大不适合进上下文时先存起来，只留一个 key；② 把结构化结果交给前端页面消费（如连接器配置草稿）。key 规则固定为 {域}:{实体ID}:{槽} 或 tmp:{名称}；连接器配置草稿的顶层键用 step1/step2…（每段对应配置页一个步骤，前端按 stepN 只应用这一段并自动跳到那一步，所以一段一问一写）；mode=merge 按顶层键整块替换，replace 整体覆盖。只回 key 与版本号，不回数据本身',
    family: 'platform',
    level: 'write'
  },
  {
    name: 'workspace_get',
    description:
      '从当前会话的工作区按 key 取回之前暂存的数据。jsonPath 可选：只取其中一块（如 $.tools[2].inputSchema），大对象务必传 jsonPath；取不到说明未写入或已过期',
    family: 'platform',
    level: 'read'
  },
  {
    name: 'search_knowledge_base',
    description:
      '在平台知识库中做语义检索，返回最相关的文档片段（含来源标题与相关度分数）。回答事实类、操作手册类、业务规范类问题前，先用本工具检索知识库，基于检索结果回答，检索不到就如实说没有资料。不确定该查哪个库时，先调 query_knowledge_bases 获取库列表',
    family: 'kb',
    level: 'read'
  },
  {
    name: 'query_knowledge_bases',
    description:
      '列出平台全部知识库，返回每个库的编码(kb_code)、名称、描述、文档数量。检索前不确定该查哪个库，或用户问平台有哪些知识库时使用本工具',
    family: 'kb',
    level: 'read'
  },

  // ---------- 连接器 ----------
  {
    name: 'query_connect_bridge_list',
    description: '查询平台的所有连接器列表，可按名称模糊过滤。返回连接器名称、类型、描述与上线状态',
    family: 'bridge',
    level: 'read'
  },
  {
    name: 'connect_bridge_add',
    description: '添加或更新连接器的 API 配置,先去查询dto所需要什么，连接器的名字和类型是必填',
    family: 'bridge',
    level: 'write'
  },
  {
    name: 'connect_bridge_edit',
    description: '编辑连接器的 API 配置,用户说编辑之前先问用户要编辑哪一个，然后给出当数据的明细再编辑',
    family: 'bridge',
    level: 'write'
  },
  {
    name: 'connect_bridge_delete',
    description: '删除连接器的 API 配置',
    family: 'bridge',
    level: 'danger'
  },

  // ---------- 连接器通用查询 / 调用（注解式工具集 ConnectAiToolSet） ----------
  {
    name: 'query_connector_schema',
    description:
      '查询连接器的主表信息（id、名称、类型、描述）与入参字段清单（字段名、基本类型、描述），并按「必填 / 可选」分成两组返回。传 bridgeId 返回该连接器的完整入参结构；bridgeId 传 0 则按 type 列出该类型下的连接器。只支持按 ID 或类型查，不支持按名称搜索；调用连接器前必须先用本工具确认参数名与必填约束',
    family: 'bridge',
    level: 'read'
  },
  {
    name: 'call_connector',
    description:
      '按连接器ID正式调用连接器，并按连接器类型自动分发（API 发起 HTTP 调用 / MCP 调用远端工具 / SQL 执行已保存的只读语句 / KingdeeSDK 调用金蝶接口），返回真实调用结果',
    family: 'bridge',
    level: 'write'
  },

  // ---------- 连接器接口配置 ----------
  {
    name: 'connect_bridgeapiconfig_list',
    description:
      '按连接器主表ID查询连接器的API配置详情（入站出站请求详情、路径/查询/请求头/请求体参数、响应映射等）。编辑或测试API配置前先用此工具获取现有配置；连接器还没有API配置时返回空结构（新建模式）',
    family: 'bridge',
    level: 'read'
  },
  {
    name: 'connect_bridgeapiconfig_options',
    description:
      '获取连接器API配置的可选项字典：HTTP方法、Content-Type、参数类型、参数位置（path/query/header/body）、响应类型等合法取值。填写 connect_bridgeapiconfig_updata 或 connect_bridgeapiconfig_test 的配置参数前，先用此工具核对取值合法性',
    family: 'bridge',
    level: 'read'
  },
  {
    name: 'connect_bridgeapiconfig_updata',
    description:
      '新增或修改连接器API配置：按DTO中的ConnectBridgeInfoId自动区分新增或修改，保存后连接器才可正式调用。建议先用 connect_bridgeapiconfig_list 查现有配置，再用 connect_bridgeapiconfig_options 核对参数取值后提交',
    family: 'bridge',
    level: 'write'
  },
  {
    name: 'connect_bridgeapiconfig_test',
    description:
      '测试连接器API配置：根据传入的完整API配置（请求方法、URL、路径参数、查询参数、请求头、请求体）发起一次真实HTTP请求并返回测试结果。用于在保存配置前验证连接器API是否能正常通信。',
    family: 'bridge',
    level: 'write'
  },
  {
    name: 'connect_bridgeapiconfig_call',
    description:
      '正式调用连接器API：按连接器主表ID用已保存的配置发起真实HTTP请求并返回按响应映射规则处理后的结果。bridgeId为连接器主表ID；jsonBody为JSON格式的实时入参（如{"参数名":"值"}，无入参时传空字符串）；requestHeaders为附加请求头（无则传null）',
    family: 'bridge',
    level: 'write'
  },
  {
    name: 'connect_bridgeapiconfig_export',
    description:
      '批量导出连接器API配置：按连接器主表ID列表导出完整配置（连接器主表信息+API配置+金蝶SDK配置），返回的JSON可直接传给 connect_bridgeapiconfig_import 完成跨环境迁移',
    family: 'bridge',
    level: 'read'
  },
  {
    name: 'connect_bridgeapiconfig_import',
    description:
      '批量导入连接器API配置：接收连接器配置列表（通常来自 connect_bridgeapiconfig_export 的返回值），事务内批量新增连接器主表+API配置，自动处理关联ID',
    family: 'bridge',
    level: 'write'
  },

  // ---------- SQL 数据源 ----------
  {
    name: 'query_sql_connection_list',
    description:
      '查询平台的所有SQL数据源连接列表，可按名称模糊过滤。返回连接名称、数据库类型、主机、库名与状态（不含密码）',
    family: 'sql',
    level: 'read'
  },
  {
    name: 'sql_connection_add',
    description: '新增SQL数据源连接配置，名字、数据库类型、主机、端口、账号、密码、库名是必填',
    family: 'sql',
    level: 'write'
  },
  {
    name: 'sql_connection_edit',
    description:
      '编辑SQL数据源连接配置,用户说编辑之前先问用户要编辑哪一个，然后给出当数据的明细再编辑；不填密码则保留原密码',
    family: 'sql',
    level: 'write'
  },
  {
    name: 'sql_connection_delete',
    description: '删除SQL数据源连接配置，传入要删除的连接ID列表',
    family: 'sql',
    level: 'danger'
  },

  // ---------- SQL 配置 ----------
  {
    name: 'connect_bridgesqlconfig_save',
    description:
      '新增或修改某个 SQL 连接器的配置：把一条**只读 SELECT 语句**写入指定连接器（bridgeId）。同一连接器已有配置时自动改为修改，没有则新增。connectionId 为 SQL 数据源ID（取自 query_sql_connection_list）。sqlText 必须是以 SELECT 或 WITH 开头的只读查询，任何写操作语句（INSERT/UPDATE/DELETE/DROP 等）都会被拒绝。inputParams / outputParams 为可选 JSON 字符串，无则传空字符串。',
    family: 'sql',
    level: 'write'
  },
  {
    name: 'query_bridge_sql_config',
    description:
      '只读查询某个 SQL 连接器已保存的配置，返回它的 SQL 语句（sqlText）、数据源ID、入参/出参定义。用于把连接器里存好的 SQL 原样交给用户。**本工具只读配置，不会执行任何语句。**',
    family: 'sql',
    level: 'read'
  },

  // ---------- 数据库元数据 ----------
  {
    name: 'db_list_tables',
    description:
      '列出某个SQL数据源里的所有表名与表注释，用于定位候选表。当用户要求「查询某张表的某些数据 / 生成SQL」时，先用本工具。connectionId 为数据源ID（可先用 query_sql_connection_list 获取）；若不知道ID则传 0，并在 connectionName 填数据源名称；keyword 可选，按表名或表注释模糊过滤（例如传「报工」），不需要过滤时传空字符串',
    family: 'sql',
    level: 'read'
  },
  {
    name: 'db_get_table_schema',
    description:
      '读取某张表的字段定义（字段名/类型/是否可空/注释）与最多 sampleRows 行样例数据。生成SQL前必须先用本工具确认字段。关键：字段名看起来相关不代表该字段有效，务必结合样例数据判断（例如某字段全为 0/NULL，说明它是废弃字段，不能用来统计）。sampleRows 建议传 3',
    family: 'sql',
    level: 'read'
  },
  {
    name: 'db_validate_sql',
    description:
      '只读试跑一条SELECT语句，用于验证AI生成的SQL是否真的能跑通、字段与关联关系是否正确。系统会拒绝一切写操作（INSERT/UPDATE/DELETE/DROP/ALTER等）；通过后执行并返回前 maxRows 行结果。生成SQL后应先试跑校验，确认无误再输出给用户。maxRows 建议传 20',
    family: 'sql',
    level: 'read'
  },

  // ---------- 连接流 ----------
  {
    name: 'query_connect_stream_list',
    description: '查询平台的所有连接流列表，可按名称模糊过滤。返回连接流名称、类型、描述与上线状态',
    family: 'stream',
    level: 'read'
  },
  {
    name: 'connect_stream_add',
    description: '新增连接流，名字和类型是必填',
    family: 'stream',
    level: 'write'
  },
  {
    name: 'connect_stream_edit',
    description: '编辑连接流,用户说编辑之前先问用户要编辑哪一个，然后给出当数据的明细再编辑',
    family: 'stream',
    level: 'write'
  },
  {
    name: 'connect_stream_delete',
    description: '删除连接流',
    family: 'stream',
    level: 'danger'
  },
  {
    name: 'connect_stream_set_online',
    description: '上线或下线连接流，传入连接流ID和目标状态（1上线，0下线）',
    family: 'stream',
    level: 'write'
  },
  {
    name: 'connect_stream_chart_get',
    description: '获取连接流的画布配置（节点编排JSON），先查这个再编辑画布',
    family: 'stream',
    level: 'read'
  },
  {
    name: 'connect_stream_chart_save',
    description:
      '保存连接流的画布配置（节点编排JSON），传入连接流ID和完整画布JSON；编辑画布前先用 connect_stream_chart_get 获取现有配置',
    family: 'stream',
    level: 'write'
  },
  {
    name: 'connect_stream_run',
    description: '执行一个已上线的连接流，传入连接流ID和入参键值对，返回执行结果与各节点轨迹',
    family: 'stream',
    level: 'write'
  },

  // ---------- 技能 ----------
  {
    name: 'query_skills',
    description:
      '查询技能管理列表，支持按名称关键词模糊搜索，返回技能的名称、描述、状态（上线/下线）等信息，支持分页，page默认为1，pageSize默认为20。',
    family: 'skill',
    level: 'read'
  },
  {
    name: 'get_skill_detail',
    description: '根据技能ID获取单个技能的完整详细信息，包含技能的名称、描述、步骤编排（Steps JSON）。',
    family: 'skill',
    level: 'read'
  },
  {
    name: 'create_skill',
    description:
      '创建一个新的技能。参数：name（技能名）、describe（一句话描述，可选）、steps（步骤编排 JSON，必填）、aiDoc（AI 技能文档 Markdown，建议提供）。steps 的格式要求见工具参数说明。',
    family: 'skill',
    level: 'write'
  },
  {
    name: 'update_skill',
    description:
      '更新已有的技能信息。需要提供技能ID，可更新名称、描述、步骤编排、AI文档。仅传需要更新的字段，未传的保持不变。传了 steps 时同样必须符合格式要求。',
    family: 'skill',
    level: 'write'
  },
  {
    name: 'delete_skill',
    description:
      '删除指定的技能（软删除）。需要提供技能ID。⚠️ 调用前必须先向用户复述「将删除技能『名称』(ID=N)」并取得明确同意，用户没明确同意就不要调用。已上线的技能不允许直接删除：必须先用 set_skill_online 把它下线（这一步同样要先向用户确认），再执行删除。',
    family: 'skill',
    level: 'danger'
  },
  {
    name: 'set_skill_online',
    description: '上线或下线技能。参数：id（必填），isOnline（1上线，0下线）。',
    family: 'skill',
    level: 'write'
  },
  {
    name: 'get_skill_doc',
    description:
      '获取技能的AI文档（根据技能步骤编排自动生成的Markdown执行说明，包含技能目标、执行规范、步骤清单、变量约定与结束条件）。执行某个技能前先获取其文档，按文档里的步骤规范逐步执行',
    family: 'skill',
    level: 'read'
  },

  // ---------- 定时任务 ----------
  {
    name: 'connect_jobs_list',
    description: '获取所有定时任务列表',
    family: 'jobs',
    level: 'read'
  },
  {
    name: 'connect_jobs_add',
    description: '添加定时任务',
    family: 'jobs',
    level: 'write'
  },
  {
    name: 'connect_jobs_delete',
    description: '删除定时任务',
    family: 'jobs',
    level: 'danger'
  }
]

/** 动态注册的技能工具前缀（每个上线技能注册为 skill_{id}），不在静态目录里 */
export const DYNAMIC_SKILL_TOOL_PREFIX = 'skill_'
