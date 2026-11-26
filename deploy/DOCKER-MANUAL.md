# OfferPilot：Windows Docker Desktop 手动部署教程

> 更新：已完成自动部署，实际前端端口为 **18080**（8080 被其他服务占用）。实际运行状态、验证结果和一键启动命令见同目录 `DEPLOYED.md`。下文保留手动教学用的 8080 示例；操作现有部署时使用 18080，不要重复创建同名容器。原先引擎不可用的描述属于初次检查记录，现已恢复并完成 Docker 构建。

本教程对应当前目录下的 Java + Vue 版本，不部署两个 Python 项目。按你的最新要求，不配置 Nginx；前端容器使用 Vite preview 做本机学习、联调，**它不是正式生产 Web 服务器**。不使用 Compose，逐条操作以理解镜像、网络、容器、卷的关系。

已准备配置文件与必要的代码适配，但没有替你创建或启动容器。检查时 Docker CLI 可用，Docker Desktop Linux 引擎尚不能连接。下文所有 Docker 构建、容器运行、OCR 原生库加载，仍需在启动引擎后实际验证。

实际验证记录：本机 `npm.cmd run build` 已通过（有资源包体积提示，不影响构建）；Java 工程 `mvnw.cmd -B -ntp package` 已通过，并成功执行 Spring Boot `repackage`。工程目前没有测试用例，因此这不代表业务集成测试通过。配置准备脚本重复执行保留了原文件，MySQL/Redis 的后端凭据对应关系已检查一致。本机 Maven 使用 PATH 中的 JDK，Dockerfile 则明确使用 JDK 17；Linux 镜像构建尚未验证。Python 测试目录未改动。

## 0. 实际结构、准备工作

```text
OfferPilot/                         工作区根目录
├─ OfferPilot/                      Java Maven 聚合工程
│  ├─ offer-common/                 JWT、文档/OCR 解析、AI 调用
│  ├─ offer-pojo/                   Entity、DTO、VO
│  ├─ offer-server/                 Spring Boot，实际端口 9999
│  ├─ sql/                         原始数据库脚本
│  ├─ tessdata/                    中英文 OCR 模型
│  ├─ docker/application.yml       镜像专用配置，不含真实凭据
│  └─ Dockerfile
├─ OfferPilot-UI/                   Vue 3 + Element Plus + Vite
│  └─ Dockerfile                   构建 dist，再运行预览服务
├─ OfferPilot-Python/               本次不部署
├─ OfferPilot-UI-Python/            本次不部署
└─ deploy/
   ├─ prepare-local.ps1            准备配置；不启动容器
   ├─ mysql-init/                  按编号执行的初始化 SQL
   ├─ mysql.env                    数据库本地凭据
   ├─ redis.env                    Redis CLI 认证凭据
   ├─ app.env                      后端运行环境变量
   └─ DOCKER-MANUAL.md

D:/Redis/
├─ Redis-x64-3.2.100/               原有 Windows Redis，保持不动
├─ Another Redis Desktop Manager/  原有客户端，保持不动
└─ OfferPilot-Docker/
   ├─ redis.conf                   新容器配置（含随机密码）
   └─ data/                        新容器持久化目录
```

后端必须同时依赖 **MySQL、Redis、Tesseract/Leptonica 原生库和 tessdata 模型**。Redis 用于验证码；AI 使用 DeepSeek 兼容接口，不需要另建 AI 容器。

先在 Windows 启动 Docker Desktop，使用 Linux containers / WSL 2 引擎，等待引擎就绪。下面命令在 **PowerShell** 执行；多行末尾的反引号是续行符，后面不能留空格。

```powershell
$ProjectRoot = 'D:\IntelliJ IDEA 2025.2.1\work\OfferPilot'
$DeployRoot = Join-Path $ProjectRoot 'deploy'
$RedisRoot = 'D:\Redis\OfferPilot-Docker'
Set-Location $ProjectRoot
docker version
docker info --format '{{.OSType}}'
```

前三条定义后续路径，`Set-Location` 切换工作目录；`docker version` 必须同时显示 Client 和 Server，最后一条应返回 `linux`。新开 PowerShell 窗口后需要重新定义这些路径变量。

配置已生成。需要在另一份工作区重做时，执行：

```powershell
& "$DeployRoot\prepare-local.ps1"
```

脚本创建目录、随机生成 MySQL/Redis/JWT 密钥、写入 UTF-8 无 BOM 配置、按顺序复制 SQL；重复执行保留现有文件，不会改数据库或启动服务。如果系统执行策略阻止你运行这个已审阅的脚本，可仅对当前进程放行：

```powershell
Set-ExecutionPolicy -Scope Process Bypass
& "$DeployRoot\prepare-local.ps1"
```

`Scope Process` 只影响当前 PowerShell 会话。脚本只用于初始准备，不是密码轮换工具；以后改密码必须同步服务端、客户端和后端配置。

用编辑器打开 `deploy/app.env`，将 `AI_PROXY_API_KEY=REPLACE_WITH_YOUR_DEEPSEEK_API_KEY` 的占位值替换为自己的 Key。不要加引号；Docker 的 env-file 不会像 shell 一样替你展开变量。没有有效 Key 仍可验证登录、验证码，但 AI 解析不能成功。

真实凭据只放本地文件，不提交代码、不拷进镜像；`.gitignore` 已忽略 deploy 下的 env 文件。`D:\Redis\OfferPilot-Docker\redis.conf` 也含密码，应仅限本机有权限的用户读取。原 Java 本地 `application.yml` 没有删除，但已通过 `.dockerignore` 排除出 Docker 构建上下文。

**部署边界：**当前代码缺少完整 JWT 请求校验和资源归属校验，并且 `OfferPilotApplication.initAdmin` 每次启动都会把 admin 密码重置为 `123456`。因此本教程将端口只绑定到 `127.0.0.1`，用于本机学习；正式上线前必须修复这两项，不能仅修改一次数据库密码就认为已解决。

## 1. 前后端镜像：构建方法和 Dockerfile 原理

### 1.1 前端

文件：`OfferPilot-UI/Dockerfile`。

```dockerfile
FROM node:24-bookworm-slim AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build

# 本机预览使用；不是生产静态托管方案
FROM node:24-bookworm-slim
WORKDIR /app
COPY --from=build /app/package.json /app/package-lock.json ./
COPY --from=build /app/node_modules/ ./node_modules/
COPY --from=build /app/vite.config.ts ./vite.config.ts
COPY --from=build /app/dist/ ./dist/
EXPOSE 4173
CMD ["npm", "run", "preview", "--", "--host", "0.0.0.0", "--port", "4173", "--strictPort"]
```

- `FROM` 选择基础镜像；Node 24 用于当前较新的 Vite/TypeScript 工具链。
- `WORKDIR` 设置后续指令的工作目录。
- 先复制依赖清单再 `npm ci`，让依赖层可被缓存；`ci` 严格按 lock 文件安装，清单不一致会报错。
- `.dockerignore` 排除 Windows 的 `node_modules`、旧 `dist` 和 env 文件，避免把 Windows 原生依赖拷进 Linux。
- `npm run build` 先执行 `vue-tsc -b` 检查类型，再产出 `dist`。已修复实际发现的 4 个 TS7053 和 1 个未使用导入报错，不跳过检查。
- 第二阶段仅复制预览所需内容。由于你暂不配置静态 Web 服务器，仍需保留 Vite 及其依赖；这不是最小化生产镜像。
- `EXPOSE` 只是声明端口，**不等于向 Windows 开放端口**；真正映射由 `docker run -p` 完成。
- `--host 0.0.0.0` 让预览服务监听容器全部网卡，否则宿主机可能无法访问；`--strictPort` 防止端口占用时悄悄切换。

前端请求已改为同源 `/api/...`。开发模式通过 Vite 代理到 `localhost:9999`；预览模式通过运行时 `API_PROXY_TARGET` 选择后端，避免把浏览器里的 localhost 错当成容器地址。不要再给 baseURL 额外添加 `/api`，现有接口路径已经包含 `/api`。

```powershell
docker build --progress=plain -t offerpilot-ui:local "$ProjectRoot\OfferPilot-UI"
```

`build` 按该目录 Dockerfile 构建；`--progress=plain` 展示完整构建日志；`-t` 给镜像命名和打标签；最后的路径是构建上下文，不是输出路径。此时不会启动容器。

### 1.2 后端

文件：`OfferPilot/Dockerfile`。

```dockerfile
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /workspace
COPY . .
COPY docker/application.yml offer-server/src/main/resources/application.yml
RUN mvn -B -ntp clean package

FROM eclipse-temurin:17-jre-noble
RUN apt-get update && apt-get install -y --no-install-recommends \
    tesseract-ocr libtesseract-dev libleptonica-dev libgomp1 libfontconfig1 fonts-dejavu-core \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY --from=build /workspace/offer-server/target/offer-server-1.0-SNAPSHOT.jar /app/app.jar
COPY tessdata/ /app/tessdata/
EXPOSE 9999
ENTRYPOINT ["java", "-Djava.awt.headless=true", "-jar", "/app/app.jar"]
```

- 必须以 **Java 聚合工程根目录** 为上下文，不能只构建 `offer-server`，否则缺少 `offer-common`、`offer-pojo`。
- Java 17 对应 POM 的编译目标。Maven 构建阶段带 JDK，运行阶段只带 JRE 和 OCR/字体依赖。
- `-B` 为非交互模式，`-ntp` 减少下载进度噪音，`clean package` 清理并构建全部模块。
- 已给 Spring Boot Maven 插件固定为 `${spring-boot.version}`，并绑定 `repackage`。仅存在插件声明并不能保证普通 jar 被转成含依赖、可 `java -jar` 启动的 Boot jar。
- Docker 构建专用配置覆盖原配置路径，但不修改本机 IDEA 使用的原文件；真实密码和 API Key 在启动时注入。
- Linux 容器不能使用硬编码的 Windows D 盘上传目录。两个 Service 已支持配置：容器写入 `/app/uploads/resumes`、`/app/uploads/jobs`；本机默认路径保持可用。
- `WORKDIR /app` 使原代码的相对 `tessdata` 解析成 `/app/tessdata`。Tess4J 需要 Linux 动态库，不是只把 Java jar 和语言模型复制进去就够了。
- 字体与 `headless=true` 支持服务器环境下生成图形验证码。

```powershell
docker build --progress=plain -t offerpilot-api:local "$ProjectRoot\OfferPilot"
docker image ls
```

第一条构建后端镜像；第二条查看镜像列表，确认两个 `:local` 镜像存在。教程使用可读的版本系列标签；首次验证通过后，可记录镜像 digest 固定环境，避免标签后续更新带来差异。

## 2. MySQL 与 Redis：创建、初始化和持久化

### 2.1 先创建通信网络和卷

```powershell
docker network create offerpilot-net
docker volume create offerpilot-mysql-data
docker volume create offerpilot-uploads
```

- 自定义 bridge 网络为容器提供隔离和按名字解析的 DNS。
- `offerpilot-mysql-data` 保存 MySQL 数据；删除容器不删除命名卷。
- `offerpilot-uploads` 保存后端上传文件，否则重建后端容器会丢原文件。
- Redis 按你的要求使用 Windows 目录绑定，不使用命名卷。
- 已存在同名网络时先用 `docker network inspect offerpilot-net` 核对后复用，无需删除。已有卷可能含历史数据，初始化行为与全新卷不同。

### 2.2 创建 MySQL

```powershell
docker run -d --name offerpilot-mysql `
  --network offerpilot-net `
  --restart unless-stopped `
  -p 127.0.0.1:13306:3306 `
  --env-file "$DeployRoot\mysql.env" `
  --mount type=volume,source=offerpilot-mysql-data,target=/var/lib/mysql `
  --mount "type=bind,source=$DeployRoot\mysql-init,target=/docker-entrypoint-initdb.d,readonly" `
  --health-cmd 'mysqladmin ping -h 127.0.0.1 --silent' `
  --health-interval 10s --health-timeout 5s --health-retries 12 --health-start-period 60s `
  mysql:8.4 `
  --character-set-server=utf8mb4 --collation-server=utf8mb4_unicode_ci
```

- `run` 创建并启动容器；`-d` 后台运行；`--name` 同时给出可在网络中解析的名字。
- `--restart unless-stopped` 引擎恢复后自动拉起容器，手动停止的容器保持停止；这不是依赖就绪管理。
- `-p 127.0.0.1:13306:3306` 把 Windows 本机 13306 转发到容器 3306，避开已有本机 MySQL 的 3306。
- env 文件创建 `offer_pilot` 数据库及应用用户 `offerpilot`，应用不使用 root。
- `/var/lib/mysql` 是数据目录，放在 Docker 管理的卷中；初始化目录只读挂载。
- 最后两个参数设置字符集和排序规则，支持中文。
- 健康检查通过 TCP 检测服务是否响应；`mysqladmin ping` 不等于验证业务账号或表结构，下一步仍要查询表。

**初始化脚本顺序：**

1. `01-init.sql`：建基础表。
2. `02-update.sql`：增加 `username/phone`，插入初始 admin。
3. `03-resume-module.sql`：用当前结构重建简历表，建立版本和岗位表。

它们含 `DROP TABLE`，**仅针对全新的学习数据库首次初始化**。不要在有真实数据的库里手动重跑。官方 MySQL 镜像只在数据目录为空时自动执行初始化文件；修改 SQL、env 或重启容器不会再次初始化，也不会自动变更已有数据库用户密码。

```powershell
docker logs --tail 150 offerpilot-mysql
docker inspect --format '{{.State.Health.Status}}' offerpilot-mysql
docker exec -it offerpilot-mysql mysql -uofferpilot -p offer_pilot
```

分别查看初始化日志、查看健康状态、进入 MySQL 客户端；最后一条提示输入密码时，使用 `deploy/mysql.env` 中 `MYSQL_PASSWORD` 的值。不要把密码直接写进命令历史。

以下在 **MySQL 提示符** 执行：

```sql
SHOW TABLES;
DESCRIBE sys_user;
DESCRIBE resume;
DESCRIBE resume_version;
DESCRIBE job_info;
EXIT;
```

确认有 `sys_user.username/phone`、`resume.title/original_file_path` 和两张新表。旧 `user_profile/job_posting` 仍可能存在，当前业务主要使用 `sys_user/resume/resume_version/job_info`。

### 2.3 创建 Redis（已准备 D:\Redis 下的配置）

`D:\Redis\OfferPilot-Docker\redis.conf` 的要点：

```conf
bind 0.0.0.0
protected-mode yes
port 6379
daemonize no
dir /data
appendonly yes
appendfsync everysec
save 900 1
save 300 10
save 60 10000
requirepass <脚本实际生成的随机密码，不是这行占位符>
logfile ""
```

- 容器内部监听全部网卡以接受后端连接；宿主机仅发布到 127.0.0.1，并启用密码。
- `daemonize no` 让 Redis 保持前台，Docker 才能管理其生命周期。
- `dir /data` 对应 Windows 的持久化目录。
- AOF 记录写入操作，`everysec` 通常每秒刷盘，故障时仍可能损失约一秒写入；不是零丢失保证。
- `save` 设置 RDB 快照触发条件。Redis 7 的 AOF 可能位于 `appendonlydir`，不要只找一个 `appendonly.aof`。
- `logfile ""` 把日志写到标准输出，供 `docker logs` 查看。

```powershell
docker run -d --name offerpilot-redis `
  --network offerpilot-net `
  --restart unless-stopped `
  -p 127.0.0.1:16379:6379 `
  --env-file "$DeployRoot\redis.env" `
  --mount "type=bind,source=$RedisRoot\data,target=/data" `
  --mount "type=bind,source=$RedisRoot\redis.conf,target=/usr/local/etc/redis/redis.conf,readonly" `
  --health-cmd 'redis-cli ping' `
  --health-interval 10s --health-timeout 5s --health-retries 6 `
  redis:7.4-bookworm redis-server /usr/local/etc/redis/redis.conf
```

这里把宿主机端口选为 **16379**，不占用旧 Windows Redis 可能使用的 6379；容器内部仍用标准 6379。配置以只读挂载，数据单独读写。官方 Redis 镜像不会因为设置一个叫 `REDIS_PASSWORD` 的环境变量就自动启用密码；本方案由 `redis.conf` 的 `requirepass` 真正启用认证，`redis.env` 的 `REDISCLI_AUTH` 仅供 CLI 和健康检查认证。

```powershell
docker exec offerpilot-redis redis-cli ping
docker exec offerpilot-redis redis-cli CONFIG GET appendonly
docker exec offerpilot-redis redis-cli INFO persistence
docker inspect --format '{{.State.Health.Status}}' offerpilot-redis
```

依次确认 `PONG`、AOF 为 `yes`、持久化状态、容器健康状态。CLI 从容器环境读取密码，无需把密码放在命令参数中。

验证数据确实能跨重启保存：

```powershell
docker exec offerpilot-redis redis-cli SET offerpilot:deployment-check ok
docker restart offerpilot-redis
docker exec offerpilot-redis redis-cli GET offerpilot:deployment-check
docker exec offerpilot-redis redis-cli DEL offerpilot:deployment-check
```

写入专用测试键、重启、读取应为 `ok`、删除测试键。如果重启后立即执行遇到连接拒绝，等 `ping` 返回 PONG 后再读。这验证正常重启持久化，不等于验证断电恢复。

在 **Another Redis Desktop Manager** 新建连接：Host `127.0.0.1`，Port `16379`，Password 使用 `deploy/redis.env` 中 `REDISCLI_AUTH` 的值，数据库 `0`，普通密码认证（若要求 ACL 用户名则填 `default`），本机未配置 TLS。不要误连旧 Redis 的 6379。未改动你现有管理工具的配置。

## 3. 网络、端口与通信原理

| 调用方 | 目标地址 | 说明 |
|---|---|---|
| Windows 浏览器 | http://localhost:8080 | 前端预览容器 |
| 前端预览代理 | http://offerpilot-api:9999 | Docker DNS 解析后端名称 |
| 后端容器 | offerpilot-mysql:3306 | 使用容器端口，不走宿主机 13306 |
| 后端容器 | offerpilot-redis:6379 | 使用容器端口，不走宿主机 16379 |
| Windows 数据库客户端 | 127.0.0.1:13306 | 宿主机端口映射 |
| Windows Redis 客户端 | 127.0.0.1:16379 | 宿主机端口映射 |
| Windows / IDEA 调用后端 | http://localhost:9999 | 后端端口映射或 IDEA 监听端口 |
| 容器访问 IDEA 后端 | http://host.docker.internal:9999 | Docker Desktop 提供的宿主机地址 |

牢记：**容器里的 localhost 是该容器自身，浏览器里的 localhost 是运行浏览器的电脑/手机。** 不要让浏览器直接请求 `offerpilot-api`，Windows 浏览器不使用 Docker 网络 DNS；同源 `/api` 请求由预览代理在容器内转发。

```powershell
docker network inspect offerpilot-net
docker port offerpilot-mysql
docker port offerpilot-redis
```

第一条查看网络中的容器与地址；后两条查看实际宿主机端口映射。不要把容器 IP 写进配置，容器重建后 IP 可能变化。

## 4. 启动顺序、后端容器和 IDEA 两种运行方式

正常顺序：**Docker 引擎 → 网络/卷 → MySQL 与 Redis → 数据库表检查 → 后端 → 前端 → 业务验证**。MySQL 与 Redis 可以独立启动；必须等就绪后再启后端，因为启动时 `initAdmin` 就要访问数据库。Docker 的后台运行、restart 策略和 healthcheck 都不会自动等待其他容器。

### 4.1 完整容器模式

```powershell
docker run -d --name offerpilot-api `
  --network offerpilot-net `
  --restart unless-stopped `
  -p 127.0.0.1:9999:9999 `
  --env-file "$DeployRoot\app.env" `
  --mount type=volume,source=offerpilot-uploads,target=/app/uploads `
  offerpilot-api:local

docker logs --tail 150 -f offerpilot-api
```

第一条运行已构建的后端镜像，注入密码和 AI Key，挂载上传卷；`logs -f` 持续跟踪输出，看到 Spring Boot 启动完成后按 Ctrl+C 退出跟踪（不会停止容器）。若出现 Restarting，先看异常，不要继续启动前端。

```powershell
Invoke-RestMethod 'http://localhost:9999/api/auth/captcha'
```

该真实接口应返回 `code=200`，`data` 包含 `uuid/base64Img`。它同时检查应用响应、字体验证码生成和 Redis 写入；不是仅检查端口开着。

```powershell
docker run -d --name offerpilot-ui `
  --network offerpilot-net `
  --restart unless-stopped `
  -p 127.0.0.1:8080:4173 `
  -e API_PROXY_TARGET=http://offerpilot-api:9999 `
  offerpilot-ui:local
```

前端容器的 4173 映射到 Windows 8080，`API_PROXY_TARGET` 在预览服务器启动时读取，前端资源里的 API 地址仍然是相对路径。

### 4.2 保持后端由 IDEA 启动

如果你想继续在 IDEA 调试，MySQL/Redis 容器照常运行，**跳过后端容器的创建**。若已运行后端容器，先停止它以释放 9999：

```powershell
docker stop offerpilot-api
```

在 IDEA 打开 `OfferPilot/pom.xml`，选择 JDK 17，运行 `com.offerpilot.server.OfferPilotApplication`。把工作目录设为 Java 工程根目录 `D:\IntelliJ IDEA 2025.2.1\work\OfferPilot\OfferPilot`，以正确找到 `tessdata`。

在 IDEA 的 Run/Debug Configuration → Environment variables 中设置：

```text
SPRING_DATASOURCE_URL=jdbc:mysql://127.0.0.1:13306/offer_pilot?useUnicode=true&characterEncoding=utf-8&useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true
SPRING_DATASOURCE_USERNAME=offerpilot
SPRING_DATASOURCE_PASSWORD=<mysql.env 中 MYSQL_PASSWORD 的实际值>
SPRING_DATA_REDIS_HOST=127.0.0.1
SPRING_DATA_REDIS_PORT=16379
SPRING_DATA_REDIS_PASSWORD=<redis.env 中 REDISCLI_AUTH 的实际值>
JWT_SECRET=<app.env 中 JWT_SECRET 的实际值>
AI_PROXY_API_KEY=<自己的 Key>
```

不要把尖括号占位符直接粘进去；IDEA 的 Environment variables 编辑器逐项设置即可。Spring Boot 环境变量覆盖原 application.yml。Windows 本地运行 OCR 使用其对应的 Windows 原生依赖，不能依赖容器内的 Linux 库。

前端可以继续容器化，改用另一个容器名以免和上一模式冲突：

```powershell
docker run -d --name offerpilot-ui-idea `
  --network offerpilot-net `
  -p 127.0.0.1:8080:4173 `
  -e API_PROXY_TARGET=http://host.docker.internal:9999 `
  offerpilot-ui:local
```

如果已有 `offerpilot-ui` 占用 8080，先 `docker stop offerpilot-ui`。IDEA 后端需要监听可由 Docker Desktop 访问的地址；项目未设置 `server.address`，通常默认可用，若自己改成 127.0.0.1 绑定，则容器可能无法连接。

也可以完全不运行前端容器，在本机开发：

```powershell
Set-Location "$ProjectRoot\OfferPilot-UI"
npm.cmd ci
npm.cmd run dev -- --host 127.0.0.1
```

`npm ci` 安装 lock 文件对应依赖；`run dev` 启动热更新开发服务，浏览器访问命令实际输出的地址。已配置 `/api` 代理到本机 9999。该模式与容器部署是二选一的调试路径，不需要两个前端一起启动。

## 5. 微信小程序部署注意事项

当前目录未发现 `app.json/project.config.json/*.wxml` 等微信小程序工程。Vue + Element Plus 是 Web 前端，不能直接上传成微信小程序。本项目目前只能为将来的小程序提供后端接口。

1. **原生小程序调用 API：**使用小程序自己的页面与 `wx.request`/`wx.uploadFile`，后端部署到可公网访问的 HTTPS 域名。小程序构建和上传使用微信开发者工具；Docker 负责后端服务，不负责把 Vue 转为小程序。
2. **合法域名：**在小程序后台按用途配置 request、uploadFile、downloadFile、socket 合法域名；遵守微信对 HTTPS 证书、域名及适用备案的要求。不要使用 Docker 名称、localhost 或本教程的 HTTP 本地端口作为正式域名。
3. **真机与电脑不同：**手机的 localhost 指手机自己。开发者工具里的“忽略合法域名/证书校验”只适合受控调试，不能作为发布方案。本教程端口只绑定 127.0.0.1，因此默认不能由手机通过电脑局域网 IP 访问。
4. **鉴权：**小程序登录应由后端交换微信 code 并签发业务凭据；不能把 AppSecret、数据库密码或 AI Key 放到前端。当前项目还没有微信登录实现，已有 JWT 校验也需要补齐。
5. **上传和超时：**文件字段名与后端的 `file` 一致；小程序、代理和后端都存在上传/请求时限，不能照搬浏览器的长超时设置。正式 AI 长任务宜用任务 ID + 轮询，避免同步请求超时。
6. **web-view 路径：**若将来只是嵌入现有 H5 页面，还需满足对应账号类型和业务域名限制；它仍是 H5 页面，不是原生小程序。本次不配置 Nginx/HTTPS，这部分属于后续正式上线工作。

## 6. 验证和常用运维

### 6.1 按层验证

```powershell
docker ps -a
docker exec offerpilot-redis redis-cli ping
Invoke-RestMethod 'http://localhost:9999/api/auth/captcha'
Invoke-RestMethod 'http://localhost:8080/api/auth/captcha'
```

依次检查容器状态、Redis、直连后端、通过前端代理访问后端。前一个验证码成功、后一个失败时重点检查预览代理和 Docker 网络，不必先怀疑 MySQL。

浏览器访问 **http://localhost:8080**，按顺序验证：

- 页面可加载；刷新 `/dashboard`、`/resume` 等路由可正常返回页面。
- 在本机学习环境登录 `admin / 123456`，或用图形验证码注册测试账号。
- 新建/查看岗位，确认 MySQL 查询与写入链路。
- 先上传文本 PDF，再测试中文图片 OCR，区分 AI、文本提取和原生库问题。
- 配置有效 AI Key 后验证 JD 解析、匹配建议和保存定制简历。
- 重启后端后，确认记录和上传文件仍在；重启 MySQL/Redis 后再核查数据。

后端没有配置 Actuator；不要把访问 `/actuator/health` 或后端 `/` 返回 404 当成应用启动失败。

### 6.2 查看与启停

| 命令 | 作用 |
|---|---|
| `docker ps -a` | 所有容器，包括已退出的 |
| `docker logs --tail 100 offerpilot-api` | 后端最近 100 行日志 |
| `docker logs -f offerpilot-redis` | 跟踪 Redis 日志，Ctrl+C 退出跟踪 |
| `docker stats --no-stream` | CPU、内存、网络即时统计 |
| `docker exec -it offerpilot-api sh` | 进入后端容器检查文件，`exit` 退出 |
| `docker exec offerpilot-api ls -l /app/tessdata` | 检查 OCR 模型文件 |
| `docker exec offerpilot-redis redis-cli --scan --pattern 'captcha:*'` | 扫描验证码键，不使用阻塞的 KEYS * |
| `docker volume inspect offerpilot-mysql-data` | 查看数据卷信息，路径属于 Docker Linux 引擎 |
| `docker inspect --format '{{.State.Status}}' offerpilot-api` | 查看容器状态，不输出含凭据的完整配置 |

停止顺序：

```powershell
docker stop offerpilot-ui
docker stop offerpilot-api
docker stop offerpilot-redis
docker stop offerpilot-mysql
```

逐条优雅停止，不删除容器或数据。IDEA 模式对应停止 `offerpilot-ui-idea` 并在 IDEA 停止后端。

重新启动：

```powershell
docker start offerpilot-mysql offerpilot-redis
# 用前面的健康检查、日志及 SQL 检查确认就绪，然后再执行：
docker start offerpilot-api
# 验证验证码接口后再执行：
docker start offerpilot-ui
```

`docker start` 复用旧容器的配置。修改 env 文件或 Dockerfile 后只 restart 不会更新环境变量或镜像。

### 6.3 修改代码后更新容器

```powershell
docker build -t offerpilot-api:local "$ProjectRoot\OfferPilot"
docker stop offerpilot-api
docker rm offerpilot-api
```

第一条先构建新镜像，确认成功后再停止旧服务；`rm` 删除已停止的容器，不删除命名卷。然后原样重跑第 4.1 节的后端 `docker run`，检查日志与验证码接口。前端更新同理，使用对应 UI 镜像和 UI 创建命令。

重建同名容器后 IP 可能变化；如果前端代理仍有连接错误，重启前端并核对目标名称。已有上传卷继续挂载，文件不会因后端重建而丢失。**不要执行 `docker volume rm offerpilot-mysql-data` 或带卷清理选项的全局清理命令，除非明确要销毁数据。**

### 6.4 备份

MySQL 先进入容器 shell：

```powershell
docker exec -it offerpilot-mysql bash
```

以下一条在容器 **Bash** 中运行，不是在 PowerShell：

```bash
MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysqldump -uroot --single-transaction --routines --triggers --no-tablespaces --set-gtid-purged=OFF offer_pilot > /tmp/offer_pilot.sql
exit
```

它从容器已有环境读取 root 密码并导出库；`--single-transaction` 对 InnoDB 生成一致性快照，备份期间不要进行 DDL。然后回到 PowerShell：

```powershell
$Stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
docker cp offerpilot-mysql:/tmp/offer_pilot.sql "$DeployRoot\backups\offer_pilot-$Stamp.sql"
```

把容器内备份复制到 Windows，避免 Windows PowerShell 旧版重定向改变 SQL 编码。备份含用户数据，按私有文件保护。恢复时应先在独立测试库演练；不要盲目覆盖现有库。

Redis 学习环境的文件备份采用停机复制，确保 AOF/RDB 文件一致：

```powershell
docker stop offerpilot-api
docker stop offerpilot-redis
$Stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
Copy-Item -LiteralPath "$RedisRoot\data" -Destination "$DeployRoot\backups\redis-$Stamp" -Recurse
docker start offerpilot-redis
docker exec offerpilot-redis redis-cli ping
# 确认 PONG 后：
docker start offerpilot-api
```

不要在 Redis 持续写 AOF 时直接复制目录并当作一致性备份。若后端由 IDEA 运行，第一步在 IDEA 中停止它。

上传文件也要备份。对完整容器模式执行：

```powershell
docker stop offerpilot-api
$Stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$UploadBackup = Join-Path $DeployRoot "backups\uploads-$Stamp"
New-Item -ItemType Directory -Path $UploadBackup | Out-Null
docker cp offerpilot-api:/app/uploads/. "$UploadBackup"
docker start offerpilot-api
```

这些命令停止写入、创建独立时间戳目录、从已停止的后端容器拷出文件、恢复服务。只备份数据库不会包含简历原文件；IDEA 模式对应备份本机 Java 工程的 uploads 目录。

## 7. 常见错误和排查顺序

| 现象 | 排查和处理 |
|---|---|
| `dockerDesktopLinuxEngine` 管道不存在 | 当前检查就遇到此问题；启动 Docker Desktop，等引擎 ready，确认 Linux containers。`docker version` 只有 Client 不算就绪。 |
| `port is already allocated` | `Get-NetTCPConnection -State Listen -LocalPort 8080,9999,13306,16379` 查看占用；改 `-p` 左侧端口并同步客户端地址。右侧容器端口通常不变。 |
| `container name ... already in use` | `docker ps -a` 查已有容器；要复用就 start，要更改配置才 stop/rm 后重建，别先删数据卷。 |
| 镜像拉取超时/代理/证书错误 | 查看 Docker Desktop 的代理和网络配置，先试 `docker pull mysql:8.4`。不要修改项目业务配置来解决镜像仓库网络问题。 |
| `npm ci` 报 lock 不一致 | 检查 package.json 与 package-lock.json 是否配套；在本机有意更新锁文件后再构建，不要随手删除 lock。 |
| TS7053 / TS6133 | 原项目生产构建实际报过；已补工作台解析对象类型并删未使用 User 导入。若再出现，看文件行号修复，不跳过类型检查。 |
| Maven 依赖无法下载 | 从 `--progress=plain` 日志确认具体仓库、依赖与版本，检查代理/镜像配置；不能把现有 target 当成 Docker 已构建成功。 |
| `no main manifest attribute` | jar 不是 Boot 可执行 jar；确认插件 repackage 已绑定，并重新构建正确模块。 |
| MySQL `Access denied` | 核对 app.env 与创建数据库时的密码；非空卷不会因改 MYSQL_PASSWORD 自动重置账号。用现有有效凭据登录后正式修改密码。 |
| `Unknown column username/title` 或表不存在 | 初始化脚本漏执行或顺序错误，核对三个编号 SQL、表结构、首次初始化日志；老数据库需迁移，不可重跑带 DROP 的脚本。 |
| 后端 `Communications link failure` | 容器模式用 offerpilot-mysql:3306，IDEA 用 127.0.0.1:13306；确认网络、就绪状态和凭据。 |
| Redis `NOAUTH` / `WRONGPASS` | 核对 redis.conf requirepass、redis.env、app.env/IDEA 密码一致；修改配置后重启 Redis，修改容器 env 后重建相关容器。 |
| Redis 无法打开配置/数据 `Permission denied` | 检查 D 盘目录存在、Docker Desktop 文件共享权限、挂载路径；不要挂载整个旧 Redis 3.2 安装目录。 |
| 前端正常但 API 失败 | F12 查看请求是否为当前源 `/api/...`；容器模式代理目标 offerpilot-api:9999，IDEA 模式 host.docker.internal:9999。 |
| 验证码接口失败 | 查看 Redis 认证/连接，以及验证码字体或 AWT 异常；本镜像已安装字体并启用 headless。 |
| OCR 提示找不到 tessdata | 检查 `/app/tessdata/chi_sim.traineddata` 与 `eng.traineddata`，以及工作目录。 |
| OCR `UnsatisfiedLinkError` | 检查 Linux 架构、Tesseract/Leptonica 动态库；复制 Windows DLL 到 Linux 没用。可在容器执行 `ldconfig -p` 检查已安装库。 |
| AI 401/余额/模型错误 | 核对 app.env 的 Key、服务地址、模型和额度；查看后端日志，不要把 Key 放进浏览器。 |
| AI 超时 | 检查 OCR 时间、后端到 AI 的网络、模型耗时；当前文本 AI HTTP 超时 60 秒，前端 Axios 为 120 秒。增加浏览器等待时间不能消除上游超时。 |
| 重启后上传原文件消失 | 核对写入路径为 `/app/uploads/...` 且命名卷实际挂载；数据库仅存路径，不包含原文件。 |
| 改配置 restart 后无效 | 容器创建时读取 env 文件，需重建容器；绑定的 redis.conf 修改后需 Redis 重启，镜像内配置修改需重建镜像。 |
| admin 密码改完又变回 123456 | 应用 initAdmin 每次启动重置密码；必须修改初始化代码策略，不是 Docker 或 MySQL 故障。 |

排查遵循：**引擎 → 容器状态 → 日志 → 网络与端口 → 凭据 → 表结构/数据 → 业务与 AI**。保留准确错误信息，避免一次同时改多个层级。
