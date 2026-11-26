# OfferPilot · AI 智能求职领航平台

> 一站式全栈 AI 求职助手：覆盖 **简历全维度解析与高保真 A4 导出**、**岗位 JD 三通道导入与投递看板**、**防幻觉简历定制对照审阅**、**多人设自适应追问模拟面试**、**复盘报告与三轮学习计划**，并支持 **BYOK（用户自带 API Key 零落盘）在线平台模式** 与 **企业级管理风控后台**。

---

## 核心功能特性

### 1. 求职者工作台全链路
- **个人求职工作台 (`/dashboard`)**：实时聚合简历完整度、岗位匹配度、历次模拟面试得分成长曲线与行动指南，支持一键直达各核心模块与个人错题本。
- **简历中心 (`/resume`)**：
  - 支持上传 `PDF / DOC / DOCX / 图片` 多格式简历，自动提取结构化全维度字段（个人信息、教育与主修课程、工作/项目经历、技能证书、自我评价）及原文件内嵌**个人证件照**。
  - 支持**多版本历史管理与一键无损回滚**、全字段在线分栏编辑，以及 **3 套高保真 A4 PDF 模板实时切换与导出**（经典商务蓝白 / 极简大厂黑白 ATS 风 / 现代紧凑技术风）。
- **目标岗位中心 (`/jobs`)**：
  - 支持 **粘贴文本**、**上传截图（Tesseract OCR）**、**粘贴岗位网页链接（直连 HTML 提取 + Jina Reader 云端动态渲染双通道 + SSRF/反爬防护）** 三种导入方式。
  - 内置 6 阶段投递进度看板与 **简历技能命中率实时可视化对照面板**（直观标出 `✓ 已命中` 与 `+ 待补充` 的核心/加分技能词，一键带入简历触发 AI 定制精修）。
  - **防幻觉简历精修**：严格基于原简历事实提炼，输出 Before/After 逐项对照审阅（`changeLog`）与独立岗位定制简历分支。
- **类 Gemini 对话式模拟面试舱 (`/interview`)**：
  - 采用仿 iOS 全局圆角的 **Gemini 沉浸式文字对答流**（流式打字机提问呈现、悬浮胶囊输入舱 `Enter` 发送 / `Shift+Enter` 换行、中途暂存无缝续答）。
  - 支持**单题即时破题思路提示（Hint，幂等缓存零重复扣费）**与**智能深挖追问**（针对薄弱回答自动追加至多 2 道深挖追问题）。
- **可视化复盘、个人高频错题本与学习计划 (`/reports` & `/plan`)**：
  - 内置 **多维考察能力雷达图** 与 **历次得分成长曲线**，公开每题考察要点与评分标准（`rubric`），支持 Markdown 报告一键导出。
  - **个人高频错题本**：支持单题收藏与一键收录本场薄弱题、自测遮挡参考答案、编写个人背诵笔记及标记掌握状态。
  - 基于低分薄弱题自动生成 `7 / 14 / 30 天` 的“复盘梳理 → 专项练习 → 表达复测”三轮打卡计划。
- **用户端 AI 策略与个人用量 (`/ai-strategy` & `/ai-usage`)**：
  - 可视化选择 4 种面试官人设（温和引导型 / 标准技术型 / 高压深挖型 / 业务全局型）与模型推理温度（`0.1 ~ 1.0`）。
  - 独立统计用户导入个人 API Key 的今日/累计与近 7 天 Token 消耗。

### 2. BYOK 零落盘密钥架构与安全设计
- **浏览器端本地加密 + 服务端用完即焚**：用户可在顶部导航栏导入自己的 API Key（预设支持 DeepSeek、硅基流动、阿里云百炼通义千问、Moonshot Kimi 及自定义 OpenAI 兼容接口）并一键测试连通性；密钥在浏览器 `localStorage` 加密存储，请求时经请求头透传至 `ThreadLocal`，服务端数据库与审计日志**绝不落盘存储**。
- **双轨免费体验风控**：未绑定个人 Key 的用户默认每日可免费体验 1 次平台公共额度（管理员可在后台按需调整为 `0 ~ 1000` 次）；绑定个人 Key 后无限畅享。
- **服务端 `AES-256-GCM` 配置加密**：支持将 `deploy/app.env` 或 `application.yml` 中的数据库密码、Redis 密码、JWT 密钥、管理员初始密码与 AI API Key 加密为 `ENC(...)` 密文格式存储，启动时通过环境变量 `CONFIG_MASTER_KEY` 自动解密。
- **鉴权与安全基线**：JWT 过期时间强校验 + `refreshToken` 静默无感续期、RBAC 角色隔离、资源归属 IDOR 拦截、SSRF 内网请求拦截、管理员封禁/踢下线实时生效与操作审计日志。

---

## 技术栈与项目结构

- **后端 (`OfferPilot/`)**：Java 17、Spring Boot 3.2.5、MyBatis-Plus 3.5.5、MySQL 8.4、Redis 7.4、Apache PDFBox / POI、Tess4J (Tesseract OCR)、Hutool、JBCrypt
- **前端 (`OfferPilot-UI/`)**：Vue 3、TypeScript、Vite 8、Vue Router、Element Plus、Axios、Nginx 1.27 Alpine
- **容器编排 (`deploy/`)**：Docker 多容器编排（`offerpilot-mysql`、`offerpilot-redis`、`offerpilot-api`、`offerpilot-ui`）

```text
OfferPilot/
├── OfferPilot/                 # Spring Boot 3 多模块后端
│   ├── offer-common/           # 通用工具（AI 代理、AES-GCM 加解密、JWT、文件解析与证件照提取、网页抓取）
│   ├── offer-pojo/             # 实体、DTO、VO
│   ├── offer-server/           # 业务服务、控制器、鉴权拦截器、单元测试
│   ├── sql/                    # schema_full.sql 全量建表脚本与增量迁移 SQL
│   └── Dockerfile              # 后端生产镜像（含 Tesseract OCR 运行时）
├── OfferPilot-UI/              # Vue 3 + TypeScript 前端
│   ├── src/                    # 页面视图、路由、BYOK 加密配置、全局圆角样式
│   ├── nginx.conf.template     # 生产 Nginx 静态托管与 /api 反向代理配置
│   └── Dockerfile              # nginx:1.27-alpine 轻量生产镜像
└── deploy/                     # 本地 Docker 一键部署脚本与脱敏环境模板
    ├── docker-compose.yml
    ├── prepare-local.ps1
    ├── start-local.ps1
    ├── app.env.example
    ├── mysql.env.example
    └── redis.env.example
```

---

## 快速开始

### 方式一：Docker 一键部署（推荐）

#### 1. 环境要求
- Docker Desktop（Linux 容器模式）
- JDK 17 + Maven 3.9+（用于宿主机快速编译 JAR）
- Node.js 20+（用于宿主机编译前端 `dist/`）

#### 2. 初始化环境配置
首次运行会在 `deploy/` 下自动生成本地随机密码文件（均已被 `.gitignore` 忽略，不会进入 Git）：
```powershell
.\deploy\prepare-local.ps1
```
或者直接复制 `deploy/*.env.example` 为对应的 `deploy/app.env`、`deploy/mysql.env`、`deploy/redis.env` 并填入自己的配置。

#### 3. 使用 `ENC(...)` 加密敏感配置（推荐）
您可以使用项目内置的零依赖 `ConfigCryptoUtil`（`AES-256-GCM`）将数据库密码、Redis 密码、JWT 密钥和 AI API Key 转换为密文：
```powershell
# 1. 先在 OfferPilot 目录完成编译
cd OfferPilot
mvn -B -ntp package -DskipTests

# 2. 生成 ENC(...) 密文（替换为您的主密钥与真实敏感值）
java -cp offer-common/target/offer-common-1.0-SNAPSHOT.jar com.offerpilot.common.utils.ConfigCryptoUtil encrypt "<你的CONFIG_MASTER_KEY>" "<你的API_KEY或密码>"
```
将生成的 `ENC(...)` 填入 `deploy/app.env`，并在同一文件或系统环境变量中配置 `CONFIG_MASTER_KEY=<你的主密钥>`，Spring Boot 启动时会自动完成解密。

#### 4. 一键构建并启动全部容器
```powershell
.\deploy\start-local.ps1 -Build
```
启动成功后：
- **前端访问地址**：`http://localhost:18080`
- **后端 API 地址**：`http://localhost:9999`

---

### 方式二：本地源码开发运行

1. **初始化数据库**：在 MySQL 8.x 中创建数据库 `offer_pilot`，执行全量脚本 `OfferPilot/sql/schema_full.sql`。
2. **启动 Redis**：确保本地 Redis 运行在 `127.0.0.1:6379`。
3. **启动后端**：
   - 在 IntelliJ IDEA 中打开 `OfferPilot/pom.xml`，在运行配置中注入以下环境变量（支持直接填明文或 `ENC(...)` 密文 + `CONFIG_MASTER_KEY`）：
     - `MYSQL_USER`、`MYSQL_PASSWORD`
     - `REDIS_PASSWORD`（若本地 Redis 无密码可留空）
     - `JWT_SECRET`（建议 64 位随机字符串）
     - `AI_PROXY_API_KEY`（可选，若不填也可直接用浏览器右上角 BYOK 模式）
     - `ADMIN_INIT_PASSWORD`（可选，仅库中尚无 `admin` 账号时生效）
   - 启动 `OfferPilotApplication`（支持 `Ctrl + F9` 自动热重启）。
4. **启动前端**：
   ```bash
   cd OfferPilot-UI
   npm install
   npm run dev
   ```
   浏览器访问 Vite 输出的本地地址（默认 `http://localhost:5173`）即可。

---

## 安全提示

- 请**切勿**将包含真实密钥的 `deploy/app.env`、`deploy/mysql.env`、`deploy/redis.env` 或 `CONFIG_MASTER_KEY` 提交到公开仓库。
- 面向公网部署到云服务器时，请在宿主机最外层配置 Nginx / Caddy 与 HTTPS（TLS）证书，保障登录凭证与 BYOK 请求头全程加密传输。
