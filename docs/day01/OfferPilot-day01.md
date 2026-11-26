# OfferPilot-day01

> 课程主题：项目认知、环境搭建与登录联调  
> 适用项目：OfferPilot（AI 求职辅助平台）  
> 编写日期：2026-11-10  
> 参考结构：《苍穹外卖-day01》；业务说明、目录、端口和接口按当前 OfferPilot 代码重新编写。

## 课程内容

- 软件开发整体介绍
- OfferPilot 项目介绍
- 开发环境搭建
- 导入接口文档
- Swagger / OpenAPI 入门

**学完本课，你应当能够：**

1. 说清楚项目解决什么问题，区分求职用户与管理员的功能。
2. 看懂 Vue、Spring Boot、MySQL、Redis、外部 AI 服务之间的关系。
3. 独立选择启动方式，不混淆宿主机端口与容器端口。
4. 跟踪“点击登录 → 代理 → 控制器 → 业务 → 数据库 → JWT → 页面跳转”。
5. 携带真实 Token 调用接口，区分 HTTP 状态与业务状态。
6. 理解 OpenAPI、Swagger UI 与接口调试工具的分工。
7. 知道哪些操作会删除数据，哪些能力还不能直接用于生产。

**本课配套文件：**

| 文件 | 用途 |
| --- | --- |
| [OfferPilot-day01.openapi.json](OfferPilot-day01.openapi.json) | 可导入 Apifox / Postman 的核心教学接口集合，不是全量接口 |
| `assets/offerpilot-day01/01-business-flow.svg` | 业务闭环示意图 |
| `assets/offerpilot-day01/02-architecture.svg` | 当前本地部署结构示意图 |
| `assets/offerpilot-day01/03-login-flow.svg` | 登录及受保护请求时序图 |

> **阅读约定**
>
> - 命令使用 Windows PowerShell；包含空格的路径必须加引号。
> - “当前实现”表示已找到对应源码；“选学”不代表项目已经接入。
> - 本次是讲义编写与源码核对，没有启动 Docker 引擎，也没有重新执行部署和联调。下文“成功标志”是操作验收目标，不是本次执行结果。
> - 图片是根据源码绘制的教学示意图，不是运行截图。
> - 讲义不复制本机私有口令、JWT 密钥、AI API Key。
> - 原《苍穹外卖-day01》文件保持不变。

---

## 1. 软件开发整体介绍

软件开发不仅是写代码，还包含需求、设计、测试、部署和维护。本节使用 OfferPilot 理解这些环节。

### 1.1 软件开发流程

```text
需求分析 → 设计 → 编码 → 测试 → 部署上线 → 运行维护
   ↑                                               │
   └────────── 用户反馈与持续迭代 ────────────────────┘
```

#### 1.1.1 需求分析

需求分析回答：**谁在什么场景下，需要完成什么任务？**

一名准备应聘 Java 岗位的学生可能遇到以下问题：

- 简历内容零散，不知道如何提炼个人优势。
- 不同岗位要求不同，直接覆盖原简历容易丢失通用版本。
- 缺少面试练习，不知道回答哪里薄弱。
- 看完评价后，没有明确的学习安排。
- 同时申请多个岗位，难以记住各岗位的投递进度。

将这些问题转化为可验证的需求：

| 用户问题 | 对应需求 | 验收标准举例 |
| --- | --- | --- |
| 简历难整理 | 上传、解析与结构化展示 | 处理后能在列表查看结构化简历 |
| 简历要适配不同岗位 | 根据 JD 优化，采纳时按岗位分支 | 原简历保留，新简历标明目标岗位 |
| 不知道面试表现 | 模拟面试与逐题评价 | 完成后能查看分数、反馈和报告 |
| 不知道下一步学什么 | 根据报告生成学习计划 | 支持 7 / 14 / 30 天，任务状态可持久化 |
| 投递过程混乱 | 岗位阶段管理 | 可更新待投递、笔试、面试、Offer 等阶段 |

**思考：**“接入一个大模型”是不是完整需求？

不是。模型只是技术手段，需求还要说明输入、输出、失败情况与验收结果。例如“解析超时后提示失败”，而不是永久显示加载中。

#### 1.1.2 设计

| 设计内容 | OfferPilot 中的例子 |
| --- | --- |
| 交互设计 | 在岗位中心选择简历，生成建议，确认后创建定制简历 |
| 数据库设计 | 简历主表与版本表拆分，面试会话保存题目和回答快照 |
| 接口设计 | `POST /api/auth/login` 接收账号密码，返回登录信息 |
| 安全设计 | BCrypt、JWT、数据归属检查 |
| 部署设计 | 四个容器、业务网络、数据库卷和上传文件卷 |
| 异常设计 | 处理 AI 超时、文件失败、登录失效和任务保存失败 |

“修改一份简历”和“为另一个岗位生成定制简历”不是同一种操作。前者追加版本，后者新建主记录，否则通用简历会被特定岗位内容替代。

#### 1.1.3 编码

- 前端 Vue：页面、表单、交互与接口调用。
- 后端 Spring Boot：身份、业务、存储和 AI 调用。
- MySQL：持久化业务数据。
- Redis：验证码、配置与部分风控、用量状态。
- 外部 AI：由后端通过 HTTP 调用，API Key 不放入前端。

#### 1.1.4 测试

不能把“页面能打开”等同于“功能正确”。

| 测试层次 | 测试场景 |
| --- | --- |
| 单元测试 | 平均分是否包含 0 分，学习计划日期安排是否正确 |
| 接口测试 | 错误密码是否失败，无 Token 请求是否被拒绝 |
| 集成测试 | 登录能否正确使用 MySQL 与 Redis |
| 页面测试 | 刷新后任务完成状态是否仍正确 |
| 异常测试 | AI 超时、数据库断开、任务保存失败后的反馈 |
| 安全测试 | 普通用户能否访问管理员接口或他人简历 |

> 前端隐藏菜单、按钮置灰和路由守卫不是后端权限控制。数据保护必须发生在服务端。

#### 1.1.5 部署与运维

- Vue 构建生成静态资源。
- Spring Boot 打包生成可执行 JAR。
- Docker 镜像组织程序与运行依赖。
- 容器启动时注入配置，连接数据库与 Redis。
- 持久化卷保存需要跨容器生命周期保留的数据。
- 日志、备份、更新与排障属于运维。

**区分三个概念：**

| 名称 | 含义 |
| --- | --- |
| 镜像 | 程序运行模板 |
| 容器 | 根据镜像启动的运行实例 |
| 数据卷 | 独立保存数据的存储位置 |

构建新镜像不会自动更新已有容器；重建容器也不等于应该删除数据库卷。

### 1.2 角色分工

| 角色 | 主要职责 | 项目中的工作示例 |
| --- | --- | --- |
| 产品经理 | 需求与验收标准 | 确定采纳 AI 建议时的分支规则 |
| UI / UX 设计师 | 布局与交互 | 设计报告、学习任务卡片 |
| 前端工程师 | 页面与接口对接 | 登录表单、Token 注入、任务交互 |
| 后端工程师 | 业务、数据与权限 | 版本、事务、幂等与鉴权 |
| 测试工程师 | 用例与缺陷验证 | 重复生成计划、断网回滚、越权测试 |
| 运维工程师 | 发布、监控、备份 | 容器顺序、数据卷、日志排查 |
| AI 应用工程师 | 提示词与模型调用 | 结构化输出、超时、调用用量 |

个人项目可以一人承担多个角色，但仍应按这些职责组织任务。

### 1.3 软件环境

| 环境 | 主要用途 | 要求 |
| --- | --- | --- |
| 开发环境 | 本机编码、热更新、断点 | 使用测试数据，可输出必要调试信息 |
| 测试环境 | 集成与发布验证 | 与生产结构接近，数据独立 |
| 生产环境 | 真实用户访问 | HTTPS、最小权限、密钥保护、备份与监控 |

本讲义范围是 **Windows 本地开发 / 本地演示**。Vite preview、演示管理员初始化与当前安全配置不能直接照搬到公网。

**课堂约定：**

1. 使用脱敏简历和虚构岗位，不随意上传身份证、手机号等敏感信息。
2. AI 功能可能将输入发送到外部模型服务，先确认服务商、费用与隐私政策。
3. 数据库、Redis、后台接口不直接向公网开放。
4. 反馈问题时不附带完整 Token、密码和真实简历。

---

## 2. OfferPilot 项目介绍

### 2.1 项目介绍

OfferPilot 围绕求职过程形成业务闭环：

```text
准备简历 → 导入岗位 → AI 定制简历 → 模拟面试 → 面试报告 → 学习计划
                         │
                         └── 跟踪岗位投递阶段
```

![OfferPilot 业务闭环示意图](assets/offerpilot-day01/01-business-flow.svg)

#### 2.1.1 用户角色与功能

**一、求职用户**

| 模块 | 页面路径 | 当前主要能力 |
| --- | --- | --- |
| 登录 / 注册 | `/login` | 登录，获取验证码并注册 |
| 工作台 | `/dashboard` | 求职相关入口与概况 |
| 简历中心 | `/resume` | 上传、解析、查看、编辑与版本管理 |
| 岗位中心 | `/jobs` | JD 导入、AI 优化、定制分支、投递阶段 |
| 模拟面试 | `/interview` | 创建文字面试，逐题作答与评价 |
| 面试报告 | `/reports` | 完成记录、分类分数、薄弱题目、Markdown 导出 |
| 学习计划 | `/plan` | 生成计划、完成与撤销任务 |

**二、管理员**

| 模块 | 页面路径 | 当前主要能力 |
| --- | --- | --- |
| 管理总览 | `/admin/overview` | 系统概况 |
| 用户管理 | `/admin/users` | 角色、封禁、下线、重置密码 |
| 提示词管理 | `/admin/prompts` | 提示词与部分 AI 参数 |
| 审计日志 | `/admin/logs` | 后台操作记录 |
| AI 用量 | `/admin/ai-usage` | 用量、配额与估算费用相关管理 |

> 当前是一个 Vue Web 应用内的角色菜单区分，不是两套独立前端。微信小程序、Python 测试前后端不属于本课部署对象；当前根目录也没有这两套 Python 项目。

#### 2.1.2 重要业务规则

**1）简历版本与岗位分支**

| 场景 | 后端行为 | 原简历 |
| --- | --- | --- |
| 常规修改，不关联岗位 | 同一主记录下追加版本 | 历史保留，列表展示最新内容 |
| 岗位中心采纳，关联 `jobId` | 新建主记录，写入优化版本 1 | 原主记录及版本不覆盖 |

定制标题示例：

```text
Java开发简历
Java开发简历 (针对: Java开发工程师)
```

这里的“深拷贝”针对业务记录和结构化内容。当前沿用原始上传文件路径，**不是在磁盘上再复制一份原文件**。

**2）岗位投递阶段**

```text
PENDING      待投递
APPLIED      已投递
WRITTEN_TEST 笔试阶段
INTERVIEWING 面试阶段
OFFER        获得 Offer
REJECTED     未通过
```

这些是接口实际保存的枚举值，不能自行换成中文字符串。

**3）模拟面试**

- 当前是文字问答，不是实时语音、视频。
- 选择简历、岗位、难度和题目数量。
- 数量 3～8；难度为基础、进阶、挑战。
- 保存会话快照，后续修改原简历不改变既有面试背景。
- 按顺序提交；后端 `questionIndex` 从 0 开始。
- 面试进行中不暴露未来题目与评分参考；完成后的报告提供评分参考供复盘。

**4）面试报告与学习计划**

- 报告从已完成的 `interview_session` 生成，没有独立报告主表。
- 0 分参与平均分计算，不能忽略。
- 计划支持 7 / 14 / 30 天，优先安排低分问题。
- 每题对应复盘、专项练习、表达复测三类任务。
- 同一用户、同一场面试只生成一份计划，再次请求返回已有计划。
- 计划复用已有反馈，不额外调用 AI。
- 完成与撤销都要持久化，刷新后仍保留状态。

### 2.2 产品原型与页面走读

原型用于编码前确认交互。本项目已有页面，本课采用实际页面走读，不伪造原型截图。

| 步骤 | 操作 | 观察重点 |
| --- | --- | --- |
| 1 | 打开 `/login` | 登录和注册字段的区别 |
| 2 | 普通用户登录 | 与管理员菜单的差异 |
| 3 | 上传脱敏简历 | 原文件、结构化内容、主记录、版本 |
| 4 | 添加测试岗位 | 名称、JD、解析结果、投递阶段 |
| 5 | 采纳岗位优化 | 新简历出现，旧简历保留 |
| 6 | 完成 3 题基础面试 | 逐题推进与完成状态 |
| 7 | 查看报告 | 分类分数、薄弱题目、导出 |
| 8 | 生成计划 | 完成、撤销、刷新与重复生成 |

管理员登录后通常进入管理总览。验证求职流程应注册独立普通用户，不要把所有测试数据混入管理员账号。

**思考：**为什么报告与面试页面分开？

面试关注进行中的问答，报告关注完成后的复盘。拆分后，历史报告可以独立访问，学习计划也有稳定的来源。

### 2.3 技术选型

#### 2.3.1 当前技术栈

版本来自当前 `pom.xml`、`package.json`；前端范围声明以锁文件解析结果为准。

| 层次 | 技术 | 当前版本 / 说明 |
| --- | --- | --- |
| 前端框架 | Vue 3 + TypeScript | Vue `^3.5.42`，TypeScript `~6.0.2` |
| UI 组件 | Element Plus | `^2.14.6`，不是 Vue 2 的 Element UI |
| 路由 | Vue Router | `^5.3.1` |
| HTTP | Axios | `^1.20.0` |
| 构建工具 | Vite | `^8.3.0` |
| Java | JDK | 17 |
| 后端 | Spring Boot | 3.2.5 |
| 数据访问 | MyBatis-Plus | 3.5.5，Boot 3 starter |
| 数据库 | MySQL | 容器配置 `mysql:8.4` |
| 缓存 / 状态 | Redis | 容器配置 `redis:7.4-bookworm` |
| 工具与 JWT | Hutool | 5.8.26 |
| 密码 | jBCrypt | 0.4 |
| 文档解析 | PDFBox、Apache POI | PDF / Word 等 |
| OCR | Tess4J + Tesseract | 需要原生依赖与模型 |
| AI | 后端 HTTP 代理封装 | 默认配置面向 DeepSeek |
| 运行环境 | Docker Desktop + WSL 2 | 四个本地业务容器 |

**不要把依赖或规划当成已经落地的能力：**

- 虽然列有 Pinia，当前 `main.ts` 未注册，不能宣称全局状态已由 Pinia 管理。
- 当前没有使用 Spring AI、LangChain、RabbitMQ、Elasticsearch。
- 未安装 Swagger / springdoc，第 5 节是选学接入。
- UI 容器使用 **Vite preview**，没有 Nginx 容器，不需要寻找 Nginx 配置。

#### 2.3.2 系统架构

![OfferPilot 本地容器架构示意图](assets/offerpilot-day01/02-architecture.svg)

```text
浏览器 → Vue + Vite preview → /api 代理 → Spring Boot
                                         ├── MySQL
                                         ├── Redis
                                         ├── 上传文件卷
                                         └── 外部 AI HTTP 服务
```

**为什么不让浏览器直接连接数据库或携带 AI Key？**

前端构建文件可被使用者查看，密钥会暴露。后端应统一执行身份、归属、用量、超时和日志控制。

### 2.4 后续课程建议

Day01 聚焦“理解结构、启动环境、读懂登录”，不重复实现所有业务。

| 建议课程 | 主题 |
| --- | --- |
| Day02 | 注册、验证码、JWT 与权限 |
| Day03 | 简历上传、解析、版本与定制分支 |
| Day04 | JD、投递阶段与 AI 优化 |
| Day05 | 模拟面试状态、并发与异常恢复 |
| Day06 | 报告、统计与导出 |
| Day07 | 学习计划、事务、幂等与状态持久化 |
| Day08 | 后台、审计、用量与部署加固 |

---

## 3. 开发环境搭建

### 3.0 开始之前：选对运行方式

**每次先选一种，不要混用地址和端口。**

| 对比项 | 方式 A：全容器演示 | 方式 B：IDEA + Vite 开发 |
| --- | --- | --- |
| 前端 | Docker 中的 Vite preview | Windows 上的 Vite dev |
| 后端 | Docker 中的 Java | IDEA 启动 |
| MySQL / Redis | Docker | 复用 Docker 容器 |
| 浏览器地址 | `http://127.0.0.1:18080` | 通常 `http://localhost:5173` |
| API | 宿主机 9999；容器间用服务名 | `http://127.0.0.1:9999` |
| 用途 | 完整本地演示 | 断点、改代码、热更新 |

本课建议先理解方式 A，再用方式 B 开发。已有部署不要重复初始化数据库。

#### 3.0.1 设置工作目录

```powershell
$Root = 'D:\IntelliJ IDEA 2025.2.1\work\OfferPilot'
Set-Location -LiteralPath $Root
Get-ChildItem
```

作用：

- `$Root` 保存根目录，减少输入错误。
- `Set-Location -LiteralPath` 切换目录，不将特殊字符解释为通配符。
- `Get-ChildItem` 核对目录，应看到 `OfferPilot`、`OfferPilot-UI`、`deploy`。

后续每个新终端都需要先设置 `$Root`；变量不会自动跨窗口共享。

#### 3.0.2 检查工具

```powershell
java -version
node --version
npm.cmd --version
docker version
docker buildx version
git --version
```

| 命令 | 作用与成功标志 |
| --- | --- |
| `java -version` | 查看 Java，本课使用 JDK 17 |
| `node --version` | 查看 Node，建议与 Dockerfile 保持 Node 24 一致 |
| `npm.cmd --version` | 查看 npm，避开部分系统的 `npm.ps1` 策略问题 |
| `docker version` | 同时看到 Client、Server 才说明引擎可用 |
| `docker buildx version` | 确认镜像构建插件 |
| `git --version` | 确认 Git 可用 |

> 只有 Client、提示 named pipe 不存在时，先启动 Docker Desktop，切换 Linux containers，等待引擎就绪。不要通过删除 WSL 发行版或数据卷来修复普通启动问题。

### 3.1 前端环境搭建

#### 3.1.1 认识前端目录

```text
OfferPilot-UI/
├── src/
│   ├── main.ts              应用入口
│   ├── router/index.ts      路由与前端访问守卫
│   ├── layout/              整体布局与菜单
│   ├── views/               各业务页面
│   └── utils/request.ts     Axios、Token 注入、响应处理
├── package.json             依赖与 npm 脚本
├── package-lock.json        依赖锁文件
├── vite.config.ts           dev / preview 代理
└── Dockerfile               Node 构建与 preview 运行
```

#### 3.1.2 安装并运行

```powershell
Set-Location -LiteralPath (Join-Path $Root 'OfferPilot-UI')
npm.cmd ci
if ($LASTEXITCODE -ne 0) { throw '依赖安装失败，请先排查 npm 输出。' }

npm.cmd run dev
```

说明：

1. `npm ci` 按锁文件安装，会重建 `node_modules`，不会自动修复依赖声明和锁文件不匹配。
2. `$LASTEXITCODE` 检查外部命令退出码，避免安装失败后继续运行。
3. `npm run dev` 启动开发服务器，持续占用终端。
4. 以打印的 Local 地址为准，通常是 `http://localhost:5173`；占用时可能换端口。
5. `Ctrl+C` 停止当前开发服务；需要继续输入命令时另开终端。

**成功标志：**登录页面能显示。后端未启动时页面也可能打开，所以还要验证 API。

#### 3.1.3 构建检查

在另一个已设置 `$Root` 的终端中：

```powershell
Set-Location -LiteralPath (Join-Path $Root 'OfferPilot-UI')
npm.cmd run build
if ($LASTEXITCODE -ne 0) { throw '前端构建失败。' }
```

作用：先做 Vue / TypeScript 类型检查，再由 Vite 输出 `dist`。**构建成功不等于 API 或页面全流程通过。**

`npm run preview` 用于预览构建产物，不是本课推荐的生产 Web 服务方案。

### 3.2 后端环境搭建

#### 3.2.1 熟悉项目结构

工作区根目录和 Maven 根目录不是同一层：

```text
D:\IntelliJ IDEA 2025.2.1\work\OfferPilot\       工作区
├── OfferPilot\                               Maven 父工程
│   ├── pom.xml
│   ├── mvnw.cmd
│   ├── offer-common\                         工具、异常、统一响应
│   ├── offer-pojo\                           DTO、Entity、VO
│   ├── offer-server\                         Spring Boot 应用与业务
│   ├── sql\                                  初始化与增量 SQL
│   ├── docker\application.yml                环境变量版配置
│   ├── tessdata\                             OCR 模型
│   ├── uploads\                              本地上传目录
│   └── Dockerfile
├── OfferPilot-UI\                            Vue 前端
├── deploy\                                   部署脚本
└── docs\day01\                               本讲义
```

```text
offer-server ──→ offer-pojo
      └───────→ offer-common
```

| 名称 | 职责 | 不应做什么 |
| --- | --- | --- |
| Controller | HTTP 参数、调用业务、包装响应 | 堆入全部 AI 与存储逻辑 |
| Service | 业务规则、归属、事务与流程 | 信任客户端传来的身份 |
| Mapper | 数据访问 | 混入页面跳转 |
| Entity | 数据库实体 | 直接充当所有接口的返回结构 |
| DTO | 某项操作的输入 | 不加判断地接受所有字段 |
| VO | 面向页面的输出 | 暴露密码哈希和内部密钥 |
| common | 可复用工具、异常与响应 | 混入具体页面逻辑 |

启动类摘录：

```java
@SpringBootApplication(scanBasePackages = {"com.offerpilot"})
@MapperScan("com.offerpilot.server.mapper")
public class OfferPilotApplication {
    public static void main(String[] args) {
        SpringApplication.run(OfferPilotApplication.class, args);
    }
}
```

`@MapperScan` 扫描数据访问接口，`scanBasePackages` 使跨模块的 Spring 组件也能被扫描。实际启动类还有演示管理员初始化逻辑，见 3.3.5。

#### 3.2.2 Git 版本控制

先检查，不盲目初始化：

```powershell
Set-Location -LiteralPath $Root
git rev-parse --show-toplevel
git status --short
```

作用：查看仓库根目录和改动。提示不是仓库不代表 Java 工程坏了。

**仅在你确实准备建立新仓库时：**

```powershell
git init
git status --short
```

首次提交前人工检查：

- `deploy/app.env`、`mysql.env`、`redis.env` 不入库。
- 本地 `application.yml` 可能含私有配置，不能仅凭有 `.gitignore` 就认定安全。
- 上传文件、备份和日志可能含个人信息，不直接提交。
- `target`、`node_modules`、`dist` 不作为源码提交。

检查命令：

```powershell
git ls-files -- 'deploy/*.env' 'OfferPilot/offer-server/src/main/resources/application.yml'
git check-ignore -- 'deploy/app.env' 'deploy/mysql.env' 'deploy/redis.env'
```

`ls-files` 检查文件是否已被跟踪；`check-ignore` 检查忽略规则。没有输出仍需结合退出码、文件是否存在判断。

只提交本讲义的示例：

```powershell
git add -- docs/day01
git diff --cached --stat
git diff --cached
git commit -m "docs: add OfferPilot day01 course"
```

依次为暂存、查看统计、审查内容、提交。不要未经审查运行 `git add .`。

#### 3.2.3 数据库、Redis 与本地容器环境

**一、连接地址**

| 服务 | 容器名 | Windows 访问 | 同一 Docker 网络中访问 |
| --- | --- | --- | --- |
| UI | `offerpilot-ui` | `127.0.0.1:18080` | 容器监听 4173 |
| API | `offerpilot-api` | `127.0.0.1:9999` | `offerpilot-api:9999` |
| MySQL | `offerpilot-mysql` | `127.0.0.1:13306` | `offerpilot-mysql:3306` |
| Redis | `offerpilot-redis` | `127.0.0.1:16379` | `offerpilot-redis:6379` |

容器共享 `offerpilot-net`，可通过容器名解析地址。Windows 的 IDEA 一般不能把 `offerpilot-mysql` 当成本地数据库地址。

**记忆方法：程序运行在哪里，就站在哪里理解 localhost。** API 容器内的 `localhost` 指 API 容器自身，不是 Windows，也不是 MySQL。

**二、准备本地配置**

如果还没有准备过：

```powershell
Set-Location -LiteralPath $Root
powershell.exe -NoProfile -ExecutionPolicy Bypass -File ".\deploy\prepare-local.ps1"
```

作用：

- 仅为该次子进程使用执行策略，不改变系统全局策略。
- 创建缺失的 env、随机口令与初始化 SQL 副本。
- 准备 `D:\Redis\OfferPilot-Docker\data` 和 Redis 配置。
- 保留已有文件，不覆盖原口令。
- **不会启动容器。**

随后在本地编辑器检查 `deploy/app.env`。AI 功能需要把 `AI_PROXY_API_KEY` 占位值改为自己的有效 Key；不调用 AI 的列表等接口可以先学。不要公开文件或截图。

**三、启动全容器演示环境**

先停止占用 9999 的本地 Java，确认 Docker Server 可用：

```powershell
Set-Location -LiteralPath $Root
powershell.exe -NoProfile -ExecutionPolicy Bypass -File ".\deploy\start-local.ps1" -Build
```

当前脚本依次：

1. 检查引擎，准备配置。
2. 构建 API、UI 镜像。
3. `-Build` 模式下重建已有 API、UI 应用容器，使新镜像生效。
4. 创建或复用网络、数据库卷和上传卷。
5. 创建或启动 MySQL、Redis，等待健康。
6. 为已有库执行脚本中的增量结构补充。
7. 启动 API，以验证码接口检查就绪。
8. 启动 UI，检查登录页面响应。

**成功标志：**脚本无错误结束、四个容器运行、页面及真实 Token 请求通过。只看到 `Up` 不够。

仅恢复已有环境：

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File ".\deploy\start-local.ps1"
```

无 `-Build` 时复用已有应用容器。**已有容器仍保留创建时的镜像、端口和环境变量**，修改 env 并不自动生效。

> 启动不是绝对无副作用：增量 SQL 会改变结构，应用启动还会重设演示管理员密码。先明确连接的是学习环境。

**四、初始化和升级的区别**

新库初始化的文件顺序：

| 顺序 | 源文件 | 主要内容与风险 |
| --- | --- | --- |
| 01 | `init.sql` | 基础表；含 DROP，不能重置已有业务库 |
| 02 | `update.sql` | 用户字段；部分 ALTER 不可重复 |
| 03 | `resume_module.sql` | 简历、版本、岗位；含 DROP |
| 04 | `interview_module.sql` | 面试会话 |
| 05 | `audit_module.sql` | 审计日志 |
| 06 | `risk_module.sql` | 用户状态 |
| 07 | `learning_module.sql` | 计划、任务 |
| 08 | `job_status_module.sql` | 投递阶段 |

MySQL 镜像只在**数据目录首次为空**时执行 `/docker-entrypoint-initdb.d`。重启已有库不会重跑全部初始化。

- 新库：按既定顺序初始化，并核对实际结构。
- 已有库：先备份，再运行审查过的增量迁移。
- 不要把 `schema_full.sql` 当成必然与代码同步的万能入口；当前汇总结构与实体预期有不一致风险。
- 不要为重跑初始化而删除 `offerpilot-mysql-data`，那会丢失业务数据。

**五、查看实际表结构**

以下命令利用容器已有变量，不将口令展开到 PowerShell 输出：

```powershell
'SHOW TABLES;' | docker exec -i offerpilot-mysql sh -c 'MYSQL_PWD=$MYSQL_PASSWORD mysql --default-character-set=utf8mb4 -u$MYSQL_USER -D $MYSQL_DATABASE'

'SHOW COLUMNS FROM resume; SHOW COLUMNS FROM job_info;' | docker exec -i offerpilot-mysql sh -c 'MYSQL_PWD=$MYSQL_PASSWORD mysql --default-character-set=utf8mb4 -u$MYSQL_USER -D $MYSQL_DATABASE'
```

第一条确认表存在；第二条检查字段。PowerShell 管道把 SQL 送入容器标准输入，`-i` 保持输入通道，容器 Shell 用现有环境变量启动 MySQL 客户端。这里的用户名和库名使用脚本生成的固定值。都是只读，不初始化、不删除。

| 核心表 | 作用 |
| --- | --- |
| `sys_user` | 身份、密码哈希、角色与状态 |
| `resume` | 简历主记录 |
| `resume_version` | 结构化版本 |
| `job_info` | 岗位 JD、投递阶段 |
| `interview_session` | 会话、题目、回答与评价快照 |
| `learning_plan` | 计划主记录 |
| `learning_task` | 任务与完成情况 |
| `sys_audit_log` | 管理操作审计 |

旧脚本可能留下 `user_profile`、`job_posting`，不能仅凭表存在就认定它是当前业务主体。

**六、Redis 与持久化**

```text
D:\Redis\OfferPilot-Docker\
├── redis.conf
└── data\
```

- `data` 绑定到容器 `/data`。
- 配置启用 AOF 与快照；`appendfsync everysec` 不保证异常断电零损失。
- 配有口令；`REDISCLI_AUTH` 供容器中的 `redis-cli` 使用。
- Windows 端口 16379 与容器内部 6379 不同。
- 这里使用 Docker Redis，不要求再启动另一套 Windows Redis。

```powershell
docker exec offerpilot-redis redis-cli ping
docker exec offerpilot-redis redis-cli info persistence
```

第一条预期 `PONG`；第二条查看持久化状态。不要执行 `FLUSHALL`、`FLUSHDB` 或随意删除数据目录。

**七、数据存在哪里**

| 数据 | 持久化位置 |
| --- | --- |
| MySQL | `offerpilot-mysql-data` → `/var/lib/mysql` |
| 上传文件 | `offerpilot-uploads` → API `/app/uploads` |
| Redis | `D:\Redis\OfferPilot-Docker\data` |

命名卷的物理磁盘位置由 Docker Desktop 数据存储设置决定。**程序安装在 D 盘，不证明镜像和命名卷也在 D 盘。**本课不迁移、不注销 WSL。

#### 3.2.4 IDEA 启动后端与前后端联调

**一、避免端口冲突**

先确认容器存在，再只停止应用层：

```powershell
docker ps -a --filter "name=offerpilot-" --format "table {{.Names}}\t{{.Status}}\t{{.Ports}}"
docker stop offerpilot-ui offerpilot-api
docker start offerpilot-mysql offerpilot-redis
```

作用：查看容器、停止应用释放端口、复用数据库与 Redis。不删除容器和卷。

`docker start` 不能创建不存在的容器；首次安装先按 3.2.3 建立环境。原本未启动的应用也不必重复停止。

**二、导入工程**

1. IDEA 打开 `D:\IntelliJ IDEA 2025.2.1\work\OfferPilot\OfferPilot\pom.xml`。
2. 以 Maven 工程导入，等待依赖下载。
3. Project SDK 和运行 JRE 选择 JDK 17。
4. 确认 Lombok 与注解处理可用，不将 IDE 提示直接等同于编译错误。
5. 为 `com.offerpilot.server.OfferPilotApplication` 创建运行配置。

**三、配置参数，不照抄容器地址**

Program arguments：

```text
--spring.config.location="file:D:/IntelliJ IDEA 2025.2.1/work/OfferPilot/OfferPilot/docker/application.yml"
```

作用：使用仓库内环境变量版配置，避免复制私有配置。路径含空格，保留引号。

Environment variables：

| 变量 | 本地开发值 / 来源 |
| --- | --- |
| `SPRING_DATASOURCE_URL` | `jdbc:mysql://127.0.0.1:13306/offer_pilot?useUnicode=true&characterEncoding=utf-8&useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true` |
| `SPRING_DATASOURCE_USERNAME` | 与本机 MySQL 配置一致 |
| `SPRING_DATASOURCE_PASSWORD` | 本机私有口令，不公开 |
| `SPRING_DATA_REDIS_HOST` | `127.0.0.1` |
| `SPRING_DATA_REDIS_PORT` | `16379` |
| `SPRING_DATA_REDIS_PASSWORD` | 与 Redis 配置一致 |
| `JWT_SECRET` | 本机随机密钥 |
| `AI_PROXY_API_KEY` | 自己的有效 Key |
| `APP_UPLOAD_RESUMES` | `D:/IntelliJ IDEA 2025.2.1/work/OfferPilot/OfferPilot/uploads/resumes` |
| `APP_UPLOAD_JOBS` | `D:/IntelliJ IDEA 2025.2.1/work/OfferPilot/OfferPilot/uploads/jobs` |

说明：

- 对照 `deploy/app.env` 填写密钥，但把主机名与端口换成 Windows 映射地址。
- 环境变量 `APP_UPLOAD_RESUMES` 可覆盖 Spring 属性 `app.upload.resumes`。
- 在 PowerShell 中设变量，不会修改已经启动的 IDEA；应在 Run Configuration 中设置。
- 使用 Windows 可写路径，不将容器里的 `/app/uploads` 当成本机目录。
- OCR 依赖 Tesseract 原生库与模型；文本 PDF 可解析不代表扫描图片 OCR 已就绪。原生依赖问题可先在容器环境验证。

**四、构建与启动**

在设置好 `$Root` 的终端中：

```powershell
Set-Location -LiteralPath (Join-Path $Root 'OfferPilot')
.\mvnw.cmd -version
.\mvnw.cmd -Pdocker-config clean verify
if ($LASTEXITCODE -ne 0) { throw '后端构建或测试失败，请先阅读 Maven 输出。' }
```

- `-version` 确认 Maven 实际使用的 Java。
- `-Pdocker-config` 使构建产物采用环境变量版配置，避免打包私有配置。
- `clean verify` 清理、编译并执行构建配置中的测试与校验。
- 首次可能需要下载 Maven、依赖。
- Dockerfile 使用 `-DskipTests`，不能以镜像构建替代测试。
- 这一步不启动服务，之后在 IDEA 运行启动类。

**成功标志：**控制台显示成功启动、监听 9999，无占位变量、MySQL、Redis 连接错误。

**五、最小接口验证**

```powershell
$captcha = Invoke-RestMethod -Uri 'http://127.0.0.1:9999/api/auth/captcha' -TimeoutSec 10
if ($captcha.code -ne 200) { throw "验证码失败：$($captcha.msg)" }
$captcha.data.uuid
```

作用：调用公开接口并检查业务码。输出 UUID，不必打印图片 Base64。

成功仅证明这条验证码请求，不证明 AI 与所有业务正常。再打开前端，F12 → Network 查看登录请求。

#### 3.2.5 Vite 代理、容器网络与端口映射

原教程此处讲 Nginx，本项目先讲实际 Vite 代理。

```typescript
// 教学摘录，完整设置以 vite.config.ts 为准
server: {
  proxy: {
    '/api': 'http://localhost:9999'
  }
},
preview: {
  proxy: {
    '/api': process.env.API_PROXY_TARGET || 'http://localhost:9999'
  }
}
```

开发模式：

```text
浏览器 POST http://localhost:5173/api/auth/login
                 ↓ Vite dev
后端   POST http://localhost:9999/api/auth/login
```

全容器模式：

```text
浏览器 POST http://127.0.0.1:18080/api/auth/login
                 ↓ Windows 18080 → UI 容器 4173
UI 代理 POST http://offerpilot-api:9999/api/auth/login
```

注意：

1. 不重写路径，`/api` 前缀保留。
2. 浏览器看到前端请求地址，不会看到内部代理跳转。
3. `API_PROXY_TARGET` 由 preview 进程读取，不是让浏览器解析容器名。
4. `VITE_API_BASE_URL` 影响前端请求根地址，填错可能绕开代理。
5. 使用同源代理时，浏览器不直接跨源访问后端；CORS 不是所有代理故障的解释。
6. 当前只有一个 API 实例，没有负载均衡。

### 3.3 理解并验证登录功能

项目已有登录实现。本课沿调用链阅读，不另外复制一套员工登录。

![登录与受保护请求时序图](assets/offerpilot-day01/03-login-flow.svg)

#### 3.3.1 登录接口约定

```http
POST /api/auth/login
Content-Type: application/json
```

请求：

```json
{
  "account": "admin",
  "password": "123456"
}
```

成功结构：

```json
{
  "code": 200,
  "msg": "success",
  "data": {
    "accessToken": "<access-token>",
    "refreshToken": "<refresh-token>",
    "email": "admin@offerpilot.com",
    "role": "ADMIN"
  }
}
```

- 字段是 `account`，不是 `userName`。
- 支持用户名、邮箱或手机号查询，具体以服务实现为准。
- `LoginVO` 没有 `id`、`username` 字段。
- 登录不需要验证码；注册需要 `captchaCode` 和 `uuid`。
- 这里只使用源码内的演示账号，不公开本机私有账号口令。

#### 3.3.2 后端调用链

```text
AuthController.login(LoginDTO)
    ↓
SysUserService / SysUserServiceImpl.login(...)
    ↓
查询用户 → 检查状态 → BCrypt 验证
    ↓
JwtUtils.createToken(...)
    ↓
LoginVO → Result.success(...)
```

控制器摘录：

```java
@PostMapping("/login")
public Result<LoginVO> login(@RequestBody LoginDTO dto) {
    return Result.success(sysUserService.login(dto));
}
```

`@RequestBody` 将 JSON 体转换为 DTO。控制器协调 HTTP，业务放在 Service。

**为什么不用参考教程里的 MD5？**

MD5 是快速摘要，不适合直接保存密码。本项目使用 BCrypt：

```java
// 设置密码时保存哈希
String passwordHash = BCrypt.hashpw(rawPassword, BCrypt.gensalt());

// 登录时验证
boolean matched = BCrypt.checkpw(inputPassword, passwordHash);
```

BCrypt 自带盐，同一明文两次哈希通常不同。不能重新 hash 后用字符串相等比较，应使用 `checkpw`。不能在日志中输出明文密码，也不能向前端返回密码哈希。

#### 3.3.3 前端保存与携带凭证

阅读以下文件：

- `OfferPilot-UI/src/views/Login.vue`
- `OfferPilot-UI/src/utils/request.ts`
- `OfferPilot-UI/src/router/index.ts`

请求拦截逻辑的等价写法：

```typescript
const token = localStorage.getItem('accessToken');
if (token) {
  config.headers.Authorization = 'Bearer ' + token;
}
```

实际源码使用模板字符串，含义相同。不是把 Token 放在 URL，也不是由前端自报用户 ID。

**注意响应解包：**

后端返回 `{ code, msg, data }`，但本项目 Axios 拦截器成功时返回 `res.data`：

```typescript
// 教学示例：拿到的已经是业务 data，不是 AxiosResponse
const loginData = await request.post('/api/auth/login', {
  account,
  password
});
```

不要连续再取两次 `data`。PowerShell、Apifox、原生 `fetch` 未经过此拦截器，拿到的仍是完整 `Result`。这解释了同一个接口在不同工具中的读取差异。

#### 3.3.4 后续接口如何识别用户

**当前已存在后端 JWT 拦截器，不是只在前端检查登录。**

```text
请求 /api/resumes/list
   ↓
WebMvcConfig：/api/**，排除 /api/auth/**
   ↓
JwtAuthInterceptor
   ├── OPTIONS 放行
   ├── 读取 Authorization
   ├── 解析并验证 JWT
   ├── 检查封禁与强制下线状态
   └── 写入 userId / userRole / userEmail 请求属性
   ↓
Controller / Service 执行业务与数据归属检查
```

请求示例：

```http
GET /api/resumes/list
Authorization: Bearer <access-token>
```

前端路由守卫只是交互辅助。修改浏览器存储或手工输入路由，不能因此获得服务端数据权限。

#### 3.3.5 当前安全边界

不能把“使用 JWT”直接理解成“生产安全已完成”：

1. `JwtUtils.parseToken` 显式调用签名验证，当前未看到显式 `exp / nbf` 时间验证；不能只根据错误文案断言已完整处理过期。
2. 虽返回 access / refresh Token，但没有刷新接口，也没有完善的类型区分；不能声称前端会自动续期。
3. 启动类会在每次启动时将演示 `admin` 密码重设为 `123456`。真实部署前应改成受控的首次初始化。
4. 当前 CORS 较宽松，生产应限制来源；localStorage 使用也需结合 XSS 风险评估。
5. 部分控制器仍有身份属性缺失时的演示回退值；当前正常入口会经过拦截器，但仍应清理回退，避免未来绕过。
6. 管理员角色变化后旧 Token 的行为、日志脱敏和越权检查都应继续审查。

这些是后续加固任务，不是让你关闭鉴权来通过测试。

#### 3.3.6 PowerShell 最小登录联调

使用真实 Token，再执行只读列表查询：

```powershell
$ErrorActionPreference = 'Stop'
$Base = 'http://127.0.0.1:18080'
# IDEA 开发时可换成 http://127.0.0.1:9999 直接测后端

$body = @{
    account = 'admin'
    password = '123456'
} | ConvertTo-Json

$loginArgs = @{
    Method = 'Post'
    Uri = "$Base/api/auth/login"
    ContentType = 'application/json; charset=utf-8'
    Body = $body
    TimeoutSec = 15
}
$login = Invoke-RestMethod @loginArgs

if ($login.code -ne 200 -or -not $login.data.accessToken) {
    throw "登录失败：$($login.msg)"
}

$Headers = @{ Authorization = "Bearer $($login.data.accessToken)" }

$paths = @(
    '/api/resumes/list',
    '/api/jobs/list',
    '/api/interviews',
    '/api/reports',
    '/api/learning-plans'
)

foreach ($path in $paths) {
    $result = Invoke-RestMethod -Uri "$Base$path" -Headers $Headers -TimeoutSec 15
    if ($result.code -ne 200) {
        throw "$path 失败：$($result.msg)"
    }
    Write-Host "PASS $path"
}
```

说明：

- `ConvertTo-Json` 构造 JSON，避免手拼引号。
- `@loginArgs` 是 PowerShell 参数展开写法，将哈希表传入命令。
- `ContentType` 告诉后端请求体是 JSON。
- `Authorization` 携带真实凭证。
- 每条都检查业务码，不是只看 HTTP 200。
- 空列表是合法结果，不必直接改数据库来“补数据”。
- 真实账号密码不要硬编码进脚本；这里仅为本地演示默认值。
- 不输出 Token，不执行封禁、重置密码、删除记录等写操作。

**反向验证：不带 Token 应被拒绝。**

```powershell
$anonymous = Invoke-RestMethod -Uri "$Base/api/resumes/list" -TimeoutSec 10
if ($anonymous.code -eq 200) {
    throw '异常：未携带 Token 仍成功，请检查运行版本和拦截器。'
}
$anonymous.msg
```

当前异常处理可能以 HTTP 200 包装 `code=500`。如果后续改成标准 HTTP 401，此请求可能直接抛出 HTTP 错误，也属于被拒绝，结合响应检查即可。

> **旧验证脚本提醒：**当前 `deploy/verify-local.ps1` 和部分旧浏览器脚本仍有未携带真实 JWT 的业务请求，与新增拦截器不完全匹配。不要因此关闭鉴权。`verify-phase3-phase4.ps1` 含封禁、密码和配额等写操作，不作为课堂安全冒烟入口。本次没有修改这些脚本。

### 3.4 常用命令与排错

#### 3.4.1 容器检查

```powershell
docker ps -a --filter "name=offerpilot-" --format "table {{.Names}}\t{{.Status}}\t{{.Ports}}"
docker logs --tail 100 offerpilot-api
docker logs --tail 100 offerpilot-ui
docker network inspect offerpilot-net
docker volume inspect offerpilot-mysql-data
```

| 命令 | 作用 |
| --- | --- |
| `docker ps -a` | 看运行、停止的容器及端口 |
| `docker logs --tail 100` | 看最近 100 行日志 |
| `docker network inspect` | 看网络和接入容器 |
| `docker volume inspect` | 看卷元信息，不是备份 |

日志对外发送前先脱敏。

#### 3.4.2 检查 Windows 端口

```powershell
Get-NetTCPConnection -State Listen -ErrorAction SilentlyContinue |
    Where-Object { $_.LocalPort -in @(5173, 18080, 9999, 13306, 16379) } |
    Select-Object LocalAddress, LocalPort, OwningProcess
```

作用：只读查看监听与进程 ID。确认占用程序后再处理，不直接结束不认识的系统进程。

#### 3.4.3 常见问题

| 现象 | 检查点 | 处理思路 |
| --- | --- | --- |
| Docker 无 Server | Desktop、Linux 引擎 | 等待就绪，查看诊断，不注销数据盘 |
| `npm.ps1` 不允许运行 | 调用入口 | 使用 `npm.cmd`，不永久放开全局策略 |
| `npm ci` 锁文件不一致 | 依赖声明与锁是否同步 | 审查后更新锁，不盲目删锁 |
| Maven 不支持 Java 17 | Maven 实际 JDK | 对照 Wrapper、IDEA、JAVA_HOME |
| 页面打开但登录失败 | Network、API 日志 | 页面服务可用不代表后端可用 |
| 代理拒绝连接 / 502 | API 监听、目标主机 | 容器用服务名，本机用 localhost |
| 9999 占用 | API 容器与 IDEA | 同时只运行一个后端 |
| MySQL 失败 | 地址、端口、用户与真实密码 | 改 env 不会修改已有库账号密码 |
| Redis `NOAUTH / WRONGPASS` | 三份配置口令一致性 | 计划性同步配置和重建应用容器 |
| 验证码错误 | UUID、图片、有效期 | 5 分钟内使用同一次获取的值 |
| HTTP 200 仍失败 | 响应 `code / msg` | 区分网络与业务成功 |
| 提示先登录 | Bearer、真实 Token | 重登，排查旧脚本与错误存储 |
| AI 401 / 429 / 超时 | Key、额度、URL、模型、网络 | 看脱敏日志，不只延长前端等待 |
| 上传失败 | 大小、格式、权限、OCR | 单文件 20 MB，先用小型脱敏文本文件 |
| 数据库缺字段 | 真实表结构、迁移历史 | 备份后增量迁移，不重跑 DROP |
| 更新后还是旧版 | 镜像、env、容器创建时间 | 按更新流程重建应用容器 |

排查顺序：

```text
环境 → 进程与端口 → 请求地址 → 代理 → 凭证
    → 参数 → MySQL / Redis → AI 服务 → 页面状态
```

**不要直接拿以下操作排障：**

- `docker system prune --volumes`
- 删除 MySQL 或上传卷
- `wsl --unregister docker-desktop`
- 对已有库重跑 `DROP TABLE` 初始化
- Redis `FLUSHALL`

这些不是普通重启，可能造成不可恢复的数据丢失。

---

## 4. 导入接口文档

### 4.1 前后端分离开发流程

前后端分离不等于“前端猜字段，后端最后解释”。先对齐接口契约：

```text
需求 → 接口契约（路径、方法、字段、权限、响应、错误）
             ├── 前端开发 / Mock
             └── 后端实现与测试
                        ↓
                   联调与验收
```

| 项目 | 登录接口示例 |
| --- | --- |
| 路径 | `/api/auth/login` |
| 方法 | POST |
| 请求类型 | application/json |
| 是否登录 | 否 |
| 请求字段 | `account, password` |
| 成功结果 | `Result<LoginVO>` |
| 失败场景 | 账号不存在、密码错误、封禁等 |
| 敏感性 | 不记录明文密码，不公开 Token |

统一响应：

```json
{
  "code": 200,
  "msg": "success",
  "data": {}
}
```

业务失败示意：

```json
{
  "code": 500,
  "msg": "具体业务错误",
  "data": null
}
```

这里的 `code` 是项目业务码，不是 HTTP 状态。接口工具显示 200 OK 时，仍需检查响应体。

### 4.2 导入配套 OpenAPI 文件

`OfferPilot-day01.openapi.json` 按控制器与 DTO 整理，覆盖登录及核心业务流程。复杂会话、报告嵌套响应以通用对象说明，**不是全量自动生成文档**。

步骤：

1. 打开 Apifox，创建本地学习项目。
2. 选择导入 OpenAPI / Swagger，导入同目录 JSON。菜单名称可能随版本变化。
3. Postman 可通过 Import → File 导入同一文件。
4. 设置基础地址：
   - 全容器：`http://127.0.0.1:18080`。
   - 直连后端：`http://127.0.0.1:9999`。
   - Vite dev：终端实际打印的前端地址。
5. 先调用登录等公开接口。
6. 将 `data.accessToken` 设置为 Bearer Token；工具的 Bearer 输入框通常只填 Token 本身，不再加第二次 `Bearer`。
7. 调用简历列表验证授权配置。
8. 使用普通用户走通简历 → 岗位 → 面试 → 报告 → 计划。

配套文件没有真实口令、Token、API Key，也不包含删除或封禁接口。**创建接口仍会写数据或调用 AI，执行前先了解费用和隐私影响。**

创建面试需要新的 `requestId`，可以在 PowerShell 中生成：

```powershell
([guid]::NewGuid()).ToString()
```

作用：生成标准 UUID，复制到创建面试的请求体。同一次请求重试保留该值；开始另一场面试时重新生成，不要把文档中的固定 ID 当成所有请求共用的 ID。

#### 4.2.1 核心接口速查

ID 必须来自当前用户拥有的记录，不复制其他用户 ID。

| 模块 | 方法与路径 | 请求要点 |
| --- | --- | --- |
| 验证码 | GET `/api/auth/captcha` | 无需登录；返回 `uuid, base64Img` |
| 注册 | POST `/api/auth/register` | `account, username, password, captchaCode, uuid` |
| 登录 | POST `/api/auth/login` | `account, password` |
| 简历上传 | POST `/api/resumes/upload` | multipart：`file` |
| 简历列表 | GET `/api/resumes/list` | 携带 Token |
| 岗位解析 | POST `/api/jobs/parse` | multipart：`file` 或 `jdText`，可有 `jobName` |
| 岗位保存 | POST `/api/jobs/add` | `jobName, rawContent, parsedJd` 等 |
| 岗位列表 | GET `/api/jobs/list` | 携带 Token |
| 投递阶段 | PUT `/api/jobs/{id}/status` | `applicationStatus` |
| 优化建议 | POST `/api/resume-revisions/generate` | `resumeId, jobId` |
| 采纳优化 | POST `/api/resume-revisions/apply` | `resumeId, jobId?, appliedJson` |
| 面试列表 | GET `/api/interviews` | 最近会话摘要 |
| 创建面试 | POST `/api/interviews` | `resumeId, jobId, difficulty, questionCount, requestId` |
| 面试详情 | GET `/api/interviews/{sessionId}` | 当前可见会话 |
| 提交回答 | POST `/api/interviews/{sessionId}/answers` | `questionIndex, answer` |
| 报告列表 | GET `/api/reports` | 只包含完成面试 |
| 报告详情 | GET `/api/reports/{sessionId}` | ID 是面试会话 ID |
| 计划列表 | GET `/api/learning-plans` | 当前用户计划 |
| 创建计划 | POST `/api/learning-plans` | `sessionId, durationDays, startDate?` |
| 计划详情 | GET `/api/learning-plans/{planId}` | 自己的计划 |
| 更新任务 | PUT `/api/learning-plans/{planId}/tasks/{taskId}` | `completed: true / false` |

后台读接口示例：`GET /api/admin/overview/stats`、`GET /api/admin/users`、`GET /api/admin/logs`、`GET /api/admin/ai/usage`。本课不用封禁、重置密码、重置用量接口作为冒烟测试。

#### 4.2.2 三个容易混淆的契约

**一、字符串中还有 JSON**

部分解析、AI 接口当前是 `Result<String>`，字符串内容本身是一段 JSON：

```json
{
  "code": 200,
  "msg": "success",
  "data": "{\"summary\":\"示例摘要\"}"
}
```

`data` 是字符串，不能直接按对象读取。先确认类型，再按契约解析。不要对所有响应无条件再 `JSON.parse`。`parsedContent`、`parsedJd` 也应核对真实类型。

**二、采纳优化并不始终覆盖**

```json
{
  "resumeId": 101,
  "jobId": 201,
  "appliedJson": "{\"summary\":\"面向目标岗位的内容\"}"
}
```

`appliedJson` 是 JSON 字符串。示例 ID 要换成自己的数据。

返回示意：

```json
{
  "code": 200,
  "msg": "success",
  "data": {
    "mode": "BRANCH",
    "resumeId": 102,
    "title": "Java开发简历 (针对: Java开发工程师)",
    "versionNum": 1
  }
}
```

不带 `jobId` 是同一主记录追加版本，对应 `mode=VERSION`。

**三、创建计划与修改周期不同**

```json
{
  "sessionId": 301,
  "durationDays": 7,
  "startDate": "2026-11-10"
}
```

- 周期只能是 7、14、30。
- 开始日期可省略；允许当天至未来 90 天。示例是编写当天，实际要换成合法日期。
- 已有计划时返回原计划，不会因为换成 14 天就自动重建清空进度。
- 面试未完成时不能生成正式报告对应的计划。
- 更新任务使用显式布尔值 `completed`，不是“切换一下”；重复提交更可预测。

### 4.3 完整联调验收清单

使用独立普通测试用户，不修改别人的数据：

- [ ] 注册成功，验证码 UUID 与图片匹配。
- [ ] 错误密码失败，正确密码返回真实 Token。
- [ ] 无 Token 的业务请求被拒绝。
- [ ] 上传脱敏简历后能在列表查看。
- [ ] 保存岗位后可维护投递阶段。
- [ ] 常规编辑追加版本，岗位优化新建主记录。
- [ ] 面试顺序推进，重复或越序请求不破坏状态。
- [ ] 完成后打开报告，平均分包含 0 分。
- [ ] 报告可导出 Markdown。
- [ ] 同一报告重复生成计划返回同一计划，不丢进度。
- [ ] 完成、撤销任务后刷新仍正确。
- [ ] 保存失败时提示明确，勾选状态不会假装已保存。
- [ ] 修改 URL 或 ID 不能读取他人记录。

本课 PowerShell 冒烟只覆盖登录与只读接口，不替代上述完整验收。

---

## 5. Swagger / OpenAPI

### 5.1 介绍

| 名称 | 作用 |
| --- | --- |
| OpenAPI | 描述 HTTP API 的规范 |
| Swagger UI | 将 OpenAPI 展示为可交互网页 |
| springdoc-openapi | 从 Spring Boot 生成 OpenAPI 的集成库 |
| Apifox / Postman | 导入文档、管理环境、发送与验证请求 |

```text
Spring 控制器 + DTO + 注解
           ↓ springdoc
     /v3/api-docs
           ↓
Swagger UI / Apifox / Postman
```

**当前未接入 springdoc**，不能把 `/v3/api-docs` 和 `/swagger-ui/index.html` 当作已有地址。配套 JSON 是手工教学文档，不是运行时生成结果。

### 5.2 使用步骤（选学，本次不改应用代码）

参考教程中的 Springfox、`Docket` 和 Swagger 2 注解不宜直接复制到 Spring Boot 3。应选择与 Boot 3.2 兼容的 springdoc 2.x。

#### 5.2.1 添加依赖

`offer-server/pom.xml` 的示例：

```xml
<dependency>
    <groupId>org.springdoc</groupId>
    <artifactId>springdoc-openapi-starter-webmvc-ui</artifactId>
    <version>2.5.0</version>
</dependency>
```

这里是兼容 Boot 3.2 的固定版本举例，不表示最新版。升级先核对官方兼容矩阵，不盲目安装面向另一个 Spring Boot 主版本的依赖。

#### 5.2.2 配置文档与 Bearer 认证

后续练习可在 `com.offerpilot.server.config` 创建：

```java
package com.offerpilot.server.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI offerPilotOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("OfferPilot API")
                        .version("day01")
                        .description("本地开发接口文档"))
                .components(new Components().addSecuritySchemes(
                        "bearerAuth",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                ))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
    }
}
```

- `Info` 描述名称、版本。
- `SecurityScheme` 提供 Swagger UI 授权入口。
- 这只是文档声明，**不会实现真正鉴权**。
- 登录、验证码、注册是公开接口，可用方法级 `@SecurityRequirements` 覆盖全局文档安全要求。
- 真正鉴权仍由 JWT 拦截器及业务权限控制完成。

#### 5.2.3 访问地址与代理陷阱

完成依赖、配置并重启后，直连后端：

- `http://127.0.0.1:9999/v3/api-docs`
- `http://127.0.0.1:9999/swagger-ui/index.html`

**当前 Vite 只代理 /api。**没有代理 `/v3/api-docs`、`/swagger-ui`，不能声称在前端 18080 加同路径就一定可用。

现有拦截规则匹配 `/api/**`，文档路径不在其内。未来扩大规则或接入 Spring Security 时，要重新处理文档策略。生产宜关闭文档或限制网络与身份，不无条件开放。

#### 5.2.4 调用受保护接口

1. 登录接口获取 `data.accessToken`。
2. Authorize 中填 Token 本身。
3. 调用简历列表，检查请求头。
4. 检查业务码，而不仅是 HTTP 200。
5. 共享电脑使用后退出授权。

不把真实 Token 写进注解、示例、截图和仓库。

### 5.3 常用注解

使用 `io.swagger.v3.oas.annotations`，不是旧版 `io.swagger.annotations`。

| 注解 | 位置 | 用途 |
| --- | --- | --- |
| `@Tag` | Controller | 模块分组 |
| `@Operation` | 方法 | 摘要与描述 |
| `@Parameter` | 参数 | 路径或查询参数说明 |
| `@Schema` | DTO / VO / 字段 | 结构、说明与示例 |
| `@ApiResponse` | 方法 | 响应说明 |
| `@SecurityRequirement` | 类 / 方法 | 所需认证方案 |
| `@SecurityRequirements` | 方法 | 可覆盖公开方法的安全要求 |

示例：

```java
@Tag(name = "认证接口")
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    @Operation(summary = "用户登录", description = "返回访问凭证与角色")
    @io.swagger.v3.oas.annotations.security.SecurityRequirements
    @PostMapping("/login")
    public Result<LoginVO> login(@RequestBody LoginDTO dto) {
        return Result.success(sysUserService.login(dto));
    }
}
```

片段省略注入与 import，只展示注解位置，不要另复制一个同名控制器。

DTO 示例：

```java
@Schema(description = "登录请求")
public class LoginDTO {

    @Schema(description = "用户名、邮箱或手机号", example = "demo-user")
    private String account;

    @Schema(description = "输入密码", accessMode = Schema.AccessMode.WRITE_ONLY)
    private String password;

    // 使用项目既有 getter / setter 或 Lombok 写法
}
```

注解只描述文档，不自动实现非空验证、角色控制与密码哈希。验证仍需业务逻辑或 Jakarta Validation 等机制。

---

## 6. 本日总结与练习

### 6.1 本日重点

1. 业务闭环：简历、岗位、模拟面试、报告、学习计划。
2. 当前架构：Vue 3、Element Plus、Spring Boot 3、MySQL、Redis。
3. 容器与 IDEA 的连接地址不同，不能混用。
4. 当前代理是 Vite，没有 Nginx 或负载均衡。
5. BCrypt、JWT 与拦截器已经实现，但生产加固尚有工作。
6. Axios 解包、JSON 字符串、HTTP 码与业务码必须区分。
7. 初始化、迁移、镜像更新是不同操作，不能一律删除数据重来。
8. Swagger 是选学，不是当前已安装功能。

### 6.2 课堂练习

**练习一：画登录调用链**

包含浏览器、Vite、Controller、Service、Mapper、MySQL、Redis 状态检查、JWT、前端存储。

**练习二：解释端口**

为什么 IDEA 连接 MySQL 用 13306，而 API 容器中用 3306？为什么容器的 localhost 不能指代 Windows？

**练习三：记录两种失败**

尝试错误密码与无 Token 列表请求，记录 URL、方法、HTTP 状态、业务码、脱敏错误信息，并说明失败发生在哪一层。不要记录密码或 Token。

**练习四：验证分支规则**

1. 常规编辑一次，观察主记录不变、版本增加。
2. 按岗位采纳一次，观察新主记录与标题。
3. 确认原简历仍存在。
4. 解释共用原文件路径与共用主记录的差别。

**练习五：列出生产化差距**

至少五项：受控管理员初始化、Token 时间与刷新、HTTPS、来源限制、备份、日志脱敏、上传校验、生产前端托管。

### 6.3 本课验收表

| 检查项 | 通过标准 |
| --- | --- |
| 结构 | 找到 Java 父工程、三个模块、Vue 与部署目录 |
| 启动 | 能区分全容器和 IDEA 开发 |
| 基础依赖 | 清楚数据库、Redis 地址和持久化 |
| 前端 | 登录页可开，Network 能看到请求 |
| 登录 | 正确密码有 Token，错误密码被拒绝 |
| 鉴权 | 带真实 Token 成功，无 Token 被拒绝 |
| 文档 | 能导入 JSON，配置基础地址与授权 |
| 安全 | 未删数据卷、未重跑破坏性初始化 |
| 验证边界 | 不把构建成功或旧测试当作全流程通过 |

### 6.4 源码阅读索引

下表路径相对工作区根目录：

| 目标 | 位置 |
| --- | --- |
| Java 依赖与模块 | `OfferPilot/pom.xml` |
| 启动与演示管理员 | `OfferPilot/offer-server/src/main/java/com/offerpilot/server/OfferPilotApplication.java` |
| 登录接口 | `OfferPilot/offer-server/src/main/java/com/offerpilot/server/controller/AuthController.java` |
| 用户业务 | `OfferPilot/offer-server/src/main/java/com/offerpilot/server/service/impl/SysUserServiceImpl.java` |
| JWT | `OfferPilot/offer-common/src/main/java/com/offerpilot/common/utils/JwtUtils.java` |
| 鉴权拦截器 | `OfferPilot/offer-server/src/main/java/com/offerpilot/server/config/JwtAuthInterceptor.java` |
| MVC 与跨域 | `OfferPilot/offer-server/src/main/java/com/offerpilot/server/config/WebMvcConfig.java` |
| 前端路由 | `OfferPilot-UI/src/router/index.ts` |
| HTTP 封装 | `OfferPilot-UI/src/utils/request.ts` |
| 代理 | `OfferPilot-UI/vite.config.ts` |
| SQL | `OfferPilot/sql/` |
| 环境变量版配置 | `OfferPilot/docker/application.yml` |
| 本地脚本 | `deploy/prepare-local.ps1`、`deploy/start-local.ps1` |

> 维护提示：本讲义按 2026-11-10 源码整理。后续接口、鉴权或部署变化时，同步更新讲义与配套 JSON，避免教学文档停留在旧版本。
