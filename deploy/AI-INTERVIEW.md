# AI 模拟面试：首版设计与使用

## 用户流程

从工作台「开始面试」或菜单「模拟面试」进入 `/interview`。选择已保存的简历和岗位、基础/进阶/挑战难度、3–8 道题。系统根据简历最新版本及岗位生成面试题，逐题提交回答后获得得分、优点、不足及参考回答。全部完成后展示平均分和逐题复盘；「面试报告」菜单也指向这里。

历史记录展示最近 50 次面试，未完成记录可以继续，已完成记录可复盘。URL 的 `session` 参数可直接打开记录。已提交回答存储在 MySQL；未提交草稿仅保存在当前浏览器标签页的 sessionStorage，关闭标签页可能丢失。

首版为文字练习，不包含语音、摄像头、自动追问、实时流式生成、正式招聘判定或学习计划。后续可依次扩展语音输入、基于薄弱点追问、跨场次能力趋势。

## 数据与状态设计

新增 `interview_session` 表，与简历版本表分离。主字段保存用户、来源简历/岗位、标题、难度、题数、进度、状态、时间、请求标识与修订号；payload 保存资料快照、题目、评分要点、回答及反馈。复制文本，不修改原简历或岗位，也不依赖原记录一直存在。

状态只有 `IN_PROGRESS → COMPLETED`。首次出题成功且校验通过后才创建记录；AI 失败不写入半成品。简历上下文最多 18000 字，原始与结构化岗位各最多 10000 字，过长内容截断后作为本场快照。评分基于当前问题及隐藏评分要点；最终分为所有题目得分的四舍五入算术平均，不另调用模型生成虚假的综合结论。

每次答题先读取当前进度，在数据库事务之外调用 AI，再用 `WHERE revision = 原修订号` 原子更新整份记录。不同窗口同时提交不会覆盖成功保存的回答；同一题相同回答重试直接返回最新进度。创建以 `(user_id, request_id)` 唯一约束去重，前端保留请求标识以支持超时重试。并发请求可能重复消耗 AI 调用，但只会保存一份结果；首版没有分布式任务队列或请求限流。

接口不会返回资料快照、未来题目或评分要点；已答题返回反馈，下一道题只返回题干及方向。AI 返回结果必须通过题数、必需文本、长度与 0–100 整数评分校验，错误不推进进度。所有输出使用 Vue 文本插值，模型输出不作为 HTML 执行。

## 接口

统一返回项目既有的 `{code,msg,data}`，业务错误沿用 `code=500`；客户端必须检查业务码。

| 方法与路径 | 参数 | 行为 |
|---|---|---|
| `POST /api/interviews` | `resumeId, jobId, difficulty, questionCount, requestId` | 创建；requestId 为 UUID，重试复用 |
| `GET /api/interviews` | 无 | 当前用户最近 50 场摘要 |
| `GET /api/interviews/{id}` | 无 | 当前进度、已答题反馈与当前题 |
| `POST /api/interviews/{id}/answers` | `questionIndex, answer` | 0 起始题号，回答 1–8000 字 |

## 本地部署与迁移

Docker 运行方式保持原来的 Java + Vue/Vite preview、MySQL、Redis，不使用 Python 测试项目或 Nginx。

`deploy/prepare-local.ps1` 为新数据库准备 `04-interview-module.sql`；`deploy/start-local.ps1` 在 MySQL 健康后、API 启动前执行同一份增量建表 SQL。旧数据库也会自动补表，`CREATE TABLE IF NOT EXISTS` 可重复执行。**不要对现有库重跑 init.sql / resume_module.sql，它们含 DROP。**

在项目根目录 PowerShell 执行：

```powershell
# 构建成功后才重建应用容器；原 MySQL/Redis 和数据卷保留。
docker build -t offerpilot-api:local ./OfferPilot
docker build -t offerpilot-ui:local ./OfferPilot-UI
docker stop offerpilot-ui offerpilot-api
docker rm offerpilot-ui offerpilot-api
./deploy/start-local.ps1
./deploy/verify-local.ps1
```

本机使用 IDEA 时，先在相同数据库执行 `OfferPilot/sql/interview_module.sql`，再运行 Spring Boot。AI 复用现有 `AiProxyUtil` 配置，不增加密钥文件或模型依赖。

若容器下载 Maven 依赖时遭遇 TLS 握手失败，可在本机 Maven 已完整构建过项目的前提下，使用缓存构建文件：

```powershell
docker build --build-context "maven-cache=$env:USERPROFILE/.m2/repository" -f ./deploy/Dockerfile.api-cached -t offerpilot-api:local ./OfferPilot
```

此方式仍在 Java 17 构建容器中编译并执行测试；只挂载 Maven 仓库目录，不挂载 settings.xml 或密钥。不关闭 TLS 验证，缓存也不会进入最终运行镜像。缓存不完整时会失败，应恢复网络后使用常规 Dockerfile。

## 验证

```powershell
cd OfferPilot
./mvnw.cmd -B -ntp test
cd ../OfferPilot-UI
npm.cmd run build
```

新增 11 项服务测试覆盖快照与题目脱敏、创建幂等、参数错误、归属检查、模型格式错误、唯一键竞争、逐题推进、评分范围/AI失败、跳题拒绝、完成报告/重复答题、并发覆盖保护；连同原有 2 项简历测试共 13 项。测试采用 Mockito subclass mock maker，兼容本机 JDK24 和容器 JDK17，不需要动态 Java agent。

手工验收：新建 3 题 → 回答第一题 → 刷新页面继续 → 完成全部题目 → 查看平均分及反馈 → 从历史重新进入。AI 不可用时应显示可重试提示且进度不变。

`./deploy/verify-interview-ai.ps1` 在本地数据库创建虚构简历/岗位，实际调用 AI 出题与评分，检查创建/答题去重、刷新恢复和完成报告，最后移除这些测试记录。会消耗约 4 次 AI 请求，不涉及用户真实简历。

`node ./deploy/verify-interview-ui.cjs` 需要 Playwright 包（可通过 NODE_PATH 指定）和已安装的 Edge；使用模拟 API 验证页面选择、草稿恢复、错误重试、完整报告及手机宽度，并生成桌面/手机截图。它不写真实数据库，也不调用模型。

## 当前边界

此项目现有接口仍沿用未设置 userId 时默认用户 1 的演示约定，虽然服务层检查记录归属，但**还没有完整登录鉴权边界**。仅限本机使用；上线多用户版本前需统一 JWT 校验、取消默认身份并补齐访问控制和限流。简历及回答会发送至当前配置的 AI 服务；评分仅供练习。数据保留在本机数据库，不提供自动删除策略。

## 2026-10-19 本机验收结果

- 本机 Maven 测试、Java 17 容器测试：13/13 通过；前端 TypeScript 检查及 Vite 构建通过。
- 已增量建表并重建 API/UI 容器，MySQL/Redis 容器和原数据卷保留。访问地址：`http://localhost:18080/interview`。
- 真实 AI 三题测试通过出题、创建去重、逐题评分、答题重试、读取恢复和完成报告；虚构测试记录已清理。
- Playwright + Edge 模拟 API 测试通过配置选择、草稿刷新恢复、失败重试、三题报告及重新加载；1440px 桌面与 390px 手机宽度无脚本错误或页面水平溢出。
- 常规后端构建受 Maven TLS 握手失败影响，本次使用上述缓存构建方式完成，未降低 TLS 安全设置。集成测试发现的 Spring 路径参数反射问题已通过显式 `@PathVariable("sessionId")` 修复并重新验证。
