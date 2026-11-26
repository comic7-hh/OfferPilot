param([string]$RedisRoot = 'D:\Redis\OfferPilot-Docker')
$ErrorActionPreference = 'Stop'
$DeployRoot = $PSScriptRoot
$ProjectRoot = Split-Path -Parent $DeployRoot
$Utf8 = New-Object System.Text.UTF8Encoding($false)

function New-LocalSecret {
    $bytes = New-Object byte[] 32
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    return ([BitConverter]::ToString($bytes)).Replace('-', '').ToLowerInvariant()
}
function Write-NewText([string]$Path, [string]$Text) {
    if (-not (Test-Path -LiteralPath $Path)) {
        [System.IO.File]::WriteAllText($Path, $Text.Replace("`r`n", "`n") + "`n", $Utf8)
        Write-Host "Created: $Path"
    }
}
function Read-EnvValue([string]$Path, [string]$Key) {
    $line = Get-Content -LiteralPath $Path | Where-Object { $_.StartsWith($Key + '=') } | Select-Object -First 1
    if (-not $line) { throw "Missing $Key in $Path" }
    return $line.Substring($Key.Length + 1)
}

foreach ($dir in @($RedisRoot, "$RedisRoot\data", "$DeployRoot\mysql-init", "$DeployRoot\backups")) {
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
}
$mysqlEnv = Join-Path $DeployRoot 'mysql.env'
Write-NewText $mysqlEnv (@(
    'MYSQL_ROOT_PASSWORD=' + (New-LocalSecret)
    'MYSQL_DATABASE=offer_pilot'
    'MYSQL_USER=offerpilot'
    'MYSQL_PASSWORD=' + (New-LocalSecret)
    'TZ=Asia/Shanghai'
) -join "`n")
$redisEnv = Join-Path $DeployRoot 'redis.env'
Write-NewText $redisEnv ('REDISCLI_AUTH=' + (New-LocalSecret))
$redisPassword = Read-EnvValue $redisEnv 'REDISCLI_AUTH'
$redisConfig = Join-Path $RedisRoot 'redis.conf'
Write-NewText $redisConfig (@(
    'bind 0.0.0.0'
    'protected-mode yes'
    'port 6379'
    'daemonize no'
    'dir /data'
    'appendonly yes'
    'appendfsync everysec'
    'save 900 1'
    'save 300 10'
    'save 60 10000'
    'requirepass ' + $redisPassword
    'logfile ""'
) -join "`n")
if (-not ((Get-Content -LiteralPath $redisConfig) -contains ('requirepass ' + $redisPassword))) {
    throw 'redis.conf and redis.env have different passwords. Reconcile them manually; no existing file was overwritten.'
}
$dbPassword = Read-EnvValue $mysqlEnv 'MYSQL_PASSWORD'
Write-NewText (Join-Path $DeployRoot 'app.env') (@(
    'SPRING_DATASOURCE_URL=jdbc:mysql://offerpilot-mysql:3306/offer_pilot?useUnicode=true&characterEncoding=utf-8&useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true'
    'SPRING_DATASOURCE_USERNAME=offerpilot'
    'SPRING_DATASOURCE_PASSWORD=' + $dbPassword
    'SPRING_DATA_REDIS_HOST=offerpilot-redis'
    'SPRING_DATA_REDIS_PORT=6379'
    'SPRING_DATA_REDIS_PASSWORD=' + $redisPassword
    'JWT_SECRET=' + (New-LocalSecret)
    'AI_PROXY_API_KEY=REPLACE_WITH_YOUR_DEEPSEEK_API_KEY'
    'TZ=Asia/Shanghai'
) -join "`n")
foreach ($item in @(
    @('init.sql', '01-init.sql'),
    @('update.sql', '02-update.sql'),
    @('resume_module.sql', '03-resume-module.sql'),
    @('interview_module.sql', '04-interview-module.sql'),
    @('audit_module.sql', '05-audit-module.sql'),
    @('risk_module.sql', '06-risk-module.sql'),
    @('learning_module.sql', '07-learning-module.sql'),
    @('job_status_module.sql', '08-job-status-module.sql')
)) {
    $source = Join-Path $ProjectRoot ('OfferPilot\sql\' + $item[0])
    $target = Join-Path $DeployRoot ('mysql-init\' + $item[1])
    Write-NewText $target ([System.IO.File]::ReadAllText($source))
}
Write-Host 'Prepared local configuration only. No Docker container was started.'
Write-Host 'Set AI_PROXY_API_KEY in deploy/app.env before testing AI features. Existing files were preserved.'
