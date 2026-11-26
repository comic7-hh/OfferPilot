param([int]$WebPort = 18080, [switch]$Build)
$ErrorActionPreference = 'Stop'
$ProjectRoot = Split-Path -Parent $PSScriptRoot
$RedisRoot = 'D:\Redis\OfferPilot-Docker'
function Invoke-Docker {
    & docker @args
    if ($LASTEXITCODE -ne 0) { throw "Docker command failed: $($args[0])" }
}
function Ensure-Container([string]$Name, [string[]]$RunArgs) {
    $existing = & docker container ls -a --filter "name=^/$Name$" --format '{{.Names}}'
    if ($LASTEXITCODE -ne 0) { throw 'Cannot list containers' }
    if ($existing -eq $Name) { Invoke-Docker start $Name }
    else { Invoke-Docker run @RunArgs }
}
function Wait-Healthy([string]$Name) {
    for ($i=0; $i -lt 90; $i++) {
        $state = & docker inspect --format '{{.State.Health.Status}}' $Name
        if ($state -eq 'healthy') { return }
        Start-Sleep -Seconds 2
    }
    throw "$Name did not become healthy; inspect docker logs."
}
Invoke-Docker info --format '{{.OSType}}'
& "$PSScriptRoot\prepare-local.ps1"
if ($Build) {
    $mvnCmd = "D:\IntelliJ IDEA 2025.2.1\plugins\maven\lib\maven3\bin\mvn.cmd"
    if (-not (Test-Path -LiteralPath $mvnCmd)) { $mvnCmd = "mvn" }
    Push-Location "$ProjectRoot\OfferPilot"
    try {
        & $mvnCmd -B -ntp package -Pdocker-config -DskipTests
        if ($LASTEXITCODE -ne 0) { throw "Host Maven package (-Pdocker-config) failed" }
    } finally {
        Pop-Location
    }
    Push-Location "$ProjectRoot\OfferPilot-UI"
    try {
        & npm run build
        if ($LASTEXITCODE -ne 0) { throw "Host frontend npm run build failed" }
    } finally {
        Pop-Location
    }
    Invoke-Docker build -t offerpilot-api:local "$ProjectRoot\OfferPilot"
    Invoke-Docker build -t offerpilot-ui:local "$ProjectRoot\OfferPilot-UI"
    foreach ($svc in @('offerpilot-ui', 'offerpilot-api')) {
        $existingSvc = & docker container ls -a --filter "name=^/$svc$" --format '{{.Names}}'
        if ($existingSvc -eq $svc) {
            Invoke-Docker rm -f $svc
        }
    }
}
$networks = & docker network ls --format '{{.Name}}'
if ($networks -notcontains 'offerpilot-net') { Invoke-Docker network create offerpilot-net }
Invoke-Docker volume create offerpilot-mysql-data
Invoke-Docker volume create offerpilot-uploads
Ensure-Container 'offerpilot-mysql' @(
    '-d','--name','offerpilot-mysql','--network','offerpilot-net','--restart','unless-stopped',
    '--label','com.docker.compose.project=offerpilot',
    '--label','com.docker.compose.service=mysql',
    '-p','127.0.0.1:13306:3306','--env-file',"$PSScriptRoot\mysql.env",
    '--mount','type=volume,source=offerpilot-mysql-data,target=/var/lib/mysql',
    '--mount',"type=bind,source=$PSScriptRoot\mysql-init,target=/docker-entrypoint-initdb.d,readonly",
    '--health-cmd','mysqladmin ping -h 127.0.0.1 --silent','--health-interval','10s',
    '--health-timeout','5s','--health-retries','12','--health-start-period','60s',
    'mysql:8.4','--character-set-server=utf8mb4','--collation-server=utf8mb4_unicode_ci'
)
Ensure-Container 'offerpilot-redis' @(
    '-d','--name','offerpilot-redis','--network','offerpilot-net','--restart','unless-stopped',
    '--label','com.docker.compose.project=offerpilot',
    '--label','com.docker.compose.service=redis',
    '-p','127.0.0.1:16379:6379','--env-file',"$PSScriptRoot\redis.env",
    '--mount',"type=bind,source=$RedisRoot\data,target=/data",
    '--mount',"type=bind,source=$RedisRoot\redis.conf,target=/usr/local/etc/redis/redis.conf,readonly",
    '--health-cmd','redis-cli ping','--health-interval','10s','--health-timeout','5s','--health-retries','6',
    'redis:7.4-bookworm','redis-server','/usr/local/etc/redis/redis.conf'
)
Wait-Healthy 'offerpilot-mysql'
Wait-Healthy 'offerpilot-redis'
# Apply additive migrations; never replay the old DROP/ALTER init files.
Invoke-Docker cp "$ProjectRoot\OfferPilot\sql\learning_module.sql" 'offerpilot-mysql:/tmp/learning_module.sql'
Invoke-Docker exec offerpilot-mysql sh -c 'cat /tmp/learning_module.sql | MYSQL_PWD="$MYSQL_PASSWORD" mysql --default-character-set=utf8mb4 -u"$MYSQL_USER" -D "$MYSQL_DATABASE"'
Invoke-Docker cp "$ProjectRoot\OfferPilot\sql\interview_module.sql" 'offerpilot-mysql:/tmp/interview_module.sql'
Invoke-Docker exec offerpilot-mysql sh -c 'cat /tmp/interview_module.sql | MYSQL_PWD="$MYSQL_PASSWORD" mysql --default-character-set=utf8mb4 -u"$MYSQL_USER" -D "$MYSQL_DATABASE"'
Invoke-Docker cp "$ProjectRoot\OfferPilot\sql\audit_module.sql" 'offerpilot-mysql:/tmp/audit_module.sql'
Invoke-Docker exec offerpilot-mysql sh -c 'cat /tmp/audit_module.sql | MYSQL_PWD="$MYSQL_PASSWORD" mysql --default-character-set=utf8mb4 -u"$MYSQL_USER" -D "$MYSQL_DATABASE"'
Invoke-Docker cp "$ProjectRoot\OfferPilot\sql\risk_module.sql" 'offerpilot-mysql:/tmp/risk_module.sql'
Invoke-Docker exec offerpilot-mysql sh -c 'cat /tmp/risk_module.sql | MYSQL_PWD="$MYSQL_PASSWORD" mysql --default-character-set=utf8mb4 -u"$MYSQL_USER" -D "$MYSQL_DATABASE"'
Invoke-Docker cp "$ProjectRoot\OfferPilot\sql\job_status_module.sql" 'offerpilot-mysql:/tmp/job_status_module.sql'
Invoke-Docker exec offerpilot-mysql sh -c 'cat /tmp/job_status_module.sql | MYSQL_PWD="$MYSQL_PASSWORD" mysql --default-character-set=utf8mb4 -u"$MYSQL_USER" -D "$MYSQL_DATABASE"'
Invoke-Docker cp "$ProjectRoot\OfferPilot\sql\question_bank_module.sql" 'offerpilot-mysql:/tmp/question_bank_module.sql'
Invoke-Docker exec offerpilot-mysql sh -c 'cat /tmp/question_bank_module.sql | MYSQL_PWD="$MYSQL_PASSWORD" mysql --default-character-set=utf8mb4 -u"$MYSQL_USER" -D "$MYSQL_DATABASE"'
Ensure-Container 'offerpilot-api' @(
    '-d','--name','offerpilot-api','--network','offerpilot-net','--restart','unless-stopped',
    '--label','com.docker.compose.project=offerpilot',
    '--label','com.docker.compose.service=api',
    '-p','127.0.0.1:9999:9999','--env-file',"$PSScriptRoot\app.env",
    '--mount','type=volume,source=offerpilot-uploads,target=/app/uploads','offerpilot-api:local'
)
$ready=$false
for ($i=0; $i -lt 60; $i++) {
    try {
        $result=Invoke-RestMethod 'http://127.0.0.1:9999/api/auth/captcha' -TimeoutSec 5
        if ($result.code -eq 200) { $ready=$true; break }
    } catch { }
    Start-Sleep -Seconds 2
}
if (-not $ready) { throw 'API did not become ready; inspect docker logs offerpilot-api' }
Ensure-Container 'offerpilot-ui' @(
    '-d','--name','offerpilot-ui','--network','offerpilot-net','--restart','unless-stopped',
    '--label','com.docker.compose.project=offerpilot',
    '--label','com.docker.compose.service=ui',
    '-p',"127.0.0.1:${WebPort}:4173",'-e','API_PROXY_TARGET=http://offerpilot-api:9999','offerpilot-ui:local'
)
$uiReady=$false
for ($i=0; $i -lt 30; $i++) {
    try {
        $page=Invoke-WebRequest "http://127.0.0.1:$WebPort/login" -TimeoutSec 5
        if ($page.StatusCode -eq 200) { $uiReady=$true; break }
    } catch { }
    Start-Sleep -Seconds 1
}
if (-not $uiReady) { throw 'UI did not become ready; inspect docker logs offerpilot-ui' }
Write-Host "Local UI: http://localhost:$WebPort (existing containers retain their original port/configuration)"
Write-Host 'AI requires a valid AI_PROXY_API_KEY in app.env. Changed env/image requires container recreation.'
