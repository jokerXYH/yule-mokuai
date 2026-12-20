<#
.SYNOPSIS
    星图游廊（yule-mokuai）一键发版脚本：编译签名 APK -> 生成 version.js -> 创建 GitHub Release -> 触发宝塔服务器自动同步与公网验签。
.EXAMPLE
    .\tools\publish-release.ps1 -Notes @("新增应用内自动更新", "全面升级复古星图图标与硬件加色特效")
#>
[CmdletBinding(PositionalBinding=$false)]
param(
    [string[]]$Notes = @(
        "星海四舰：接入 24 张 Kenney CC0 贴图与原生硬件加色辉光特效管线",
        "星海四舰：经 10,000 局双端仿真精调，10 艘战舰极差收口至 4.55%、0 和局",
        "全新定制复古星图应用图标与三款游戏专属徽标",
        "新增应用内自动检测更新，经 jokerx.top 下载并做 SHA-256 与签名校验"
    ),
    [string]$GradleBat = "",
    [string]$ExpectedCertSha256 = "65:06:75:28:2E:DA:6A:76:D6:3B:F9:4D:08:3F:DF:26:E6:6B:84:7D:88:AE:40:03:31:78:32:EA:8D:56:3E:30",
    [switch]$SkipBuild,
    [switch]$SkipMirror
)

# 兼容 -File 传单个用 | 分隔的字符串
if ($Notes.Count -eq 1 -and $Notes[0] -match '\|') {
    $Notes = $Notes[0].Split('|') | ForEach-Object { $_.Trim() } | Where-Object { $_ }
}

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

# 自动补充本机常见工具路径（Gradle / JDK / Android SDK / GitHub CLI）
if (-not $GradleBat) {
    $gradleCandidates = @(
        (Join-Path $HOME '.gradle\wrapper\dists\gradle-8.2.1-all\3ou6vv8g2udg8ml25g7mesvsk\gradle-8.2.1\bin\gradle.bat'),
        'C:\Users\35954\.gradle\wrapper\dists\gradle-8.2.1-all\3ou6vv8g2udg8ml25g7mesvsk\gradle-8.2.1\bin\gradle.bat'
    )
    foreach ($cand in $gradleCandidates) {
        if (Test-Path $cand) { $GradleBat = $cand; break }
    }
    if (-not $GradleBat) {
        $foundGradle = Get-Command gradle -ErrorAction SilentlyContinue
        if ($foundGradle) { $GradleBat = $foundGradle.Source }
    }
}
if (-not $env:JAVA_HOME) {
    $jdkDir = Get-ChildItem 'F:\Android\jdk21' -Directory -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($jdkDir) { $env:JAVA_HOME = $jdkDir.FullName }
}
if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin')) -and ($env:PATH -notlike "*$(Join-Path $env:JAVA_HOME 'bin')*")) {
    $env:PATH = "$(Join-Path $env:JAVA_HOME 'bin');$env:PATH"
}
if (-not $env:ANDROID_HOME -and (Test-Path 'F:\Android\sdk')) {
    $env:ANDROID_HOME = 'F:\Android\sdk'
    $env:ANDROID_SDK_ROOT = 'F:\Android\sdk'
}
$ghLocalBin = Join-Path $env:LOCALAPPDATA 'Programs\gh\bin'
if (-not (Get-Command gh -ErrorAction SilentlyContinue) -and (Test-Path (Join-Path $ghLocalBin 'gh.exe'))) {
    $env:PATH = "$ghLocalBin;$env:PATH"
}

$repo = 'jokerXYH/yule-mokuai'
$hubRepo = 'jokerXYH/jokerx-hub-private'
$baseUrl = 'https://jokerx.top/downloads/yule-mokuai'

# 1. 从 android/app/build.gradle 读取当前 versionCode 与 versionName
$gradleText = Get-Content -Raw -Encoding UTF8 (Join-Path $root 'android\app\build.gradle')
if ($gradleText -notmatch 'versionCode\s+(\d+)') { throw '未能解析 versionCode' }
$versionCode = [int]$matches[1]
if ($gradleText -notmatch 'versionName\s+"([^"]+)"') { throw '未能解析 versionName' }
$versionName = $matches[1]
$tag = "v$versionName"
$apkName = "xingtu-youlang-$versionName.apk"

Write-Host "==> 准备发布星图游廊 $tag (versionCode=$versionCode)" -ForegroundColor Cyan

# 2. 离线编译 Release APK
if (-not $SkipBuild) {
    Push-Location (Join-Path $root 'android')
    try {
        & $GradleBat --offline --no-daemon assembleRelease
        if ($LASTEXITCODE -ne 0) { throw 'Gradle Release 构建失败' }
    } finally {
        Pop-Location
    }
}

$rawApk = Join-Path $root 'android\app\build\outputs\apk\release\app-release.apk'
if (-not (Test-Path $rawApk)) { throw "未找到构建产物：$rawApk" }

# 3. 校验签名证书指纹，防止意外使用 debug 签名发版
$certInfo = & keytool -printcert -jarfile $rawApk 2>&1
if ($LASTEXITCODE -ne 0) { throw '无法读取 APK 签名证书' }
$certStr = ($certInfo -join "`n")
if ($ExpectedCertSha256 -and ($certStr -notmatch [regex]::Escape($ExpectedCertSha256))) {
    throw "APK 签名证书不匹配！预期 SHA256=$ExpectedCertSha256，请确认本机 $HOME\.android\yule-mokuai-signing.properties 存在。"
}
Write-Host "    签名校验通过：$ExpectedCertSha256" -ForegroundColor Green

# 4. 打包 dist/<tag>/ 发布目录（APK + version.js + 下载页静态文件）
$distDir = Join-Path $root "dist\$tag"
New-Item -ItemType Directory -Force -Path $distDir | Out-Null
$apkOut = Join-Path $distDir $apkName
Copy-Item -Force $rawApk $apkOut

$apkSize = (Get-Item $apkOut).Length
$apkSha256 = (Get-FileHash -Algorithm SHA256 $apkOut).Hash.ToLowerInvariant()

$manifestObj = [ordered]@{
    versionCode  = $versionCode
    versionName  = $versionName
    apk          = $apkName
    apkUrl       = "$baseUrl/$apkName"
    sha256       = $apkSha256
    size         = $apkSize
    releaseNotes = $Notes
    notes        = $Notes
}
$manifestPath = Join-Path $distDir 'version.js'
$manifestJson = $manifestObj | ConvertTo-Json -Depth 5
[IO.File]::WriteAllText($manifestPath, $manifestJson + "`n", [Text.UTF8Encoding]::new($false))

Copy-Item -Force (Join-Path $root 'release-page\index.html') (Join-Path $distDir 'index.html')
Copy-Item -Force (Join-Path $root 'release-page\download.js') (Join-Path $distDir 'download.js')
Copy-Item -Force (Join-Path $root 'web\assets\icon_512.png') (Join-Path $distDir 'icon.png')
Copy-Item -Force (Join-Path $root 'preview.png') (Join-Path $distDir 'preview.png')

Write-Host "    产物就绪：$apkName ($('{0:N2}' -f ($apkSize / 1MB)) MB, sha256=$apkSha256)" -ForegroundColor Green

# 5. 创建或更新 GitHub Release（自动上传全部发布资产）
$assets = @(
    $apkOut,
    $manifestPath,
    (Join-Path $distDir 'index.html'),
    (Join-Path $distDir 'download.js'),
    (Join-Path $distDir 'icon.png'),
    (Join-Path $distDir 'preview.png')
)
$notesMd = "## 星图游廊 $tag`n`n" + (($Notes | ForEach-Object { "- $_" }) -join "`n") + "`n`n- 安装包：``$apkName```n- 大小：$([math]::Round($apkSize / 1MB, 2)) MB`n- SHA-256：``$apkSha256```n- 国内高速下载：$baseUrl/"

$exists = $false
try {
    $null = gh release view $tag -R $repo --json tagName 2>$null
    if ($LASTEXITCODE -eq 0) { $exists = $true }
} catch { $exists = $false }

if ($exists) {
    Write-Host "==> 更新已有 GitHub Release $tag" -ForegroundColor Cyan
    gh release upload $tag $assets -R $repo --clobber
    if ($LASTEXITCODE -ne 0) { throw 'GitHub Release 资产上传失败' }
    gh release edit $tag -R $repo --title "星图游廊 $tag" --notes $notesMd --latest
    if ($LASTEXITCODE -ne 0) { throw 'GitHub Release 说明更新失败' }
} else {
    Write-Host "==> 创建 GitHub Release $tag" -ForegroundColor Cyan
    gh release create $tag $assets -R $repo --title "星图游廊 $tag" --notes $notesMd --latest
    if ($LASTEXITCODE -ne 0) { throw 'GitHub Release 创建失败' }
}

# 6. 触发宝塔服务器镜像同步工作流（mirror-yule-mokuai.yml）
if (-not $SkipMirror) {
    Write-Host "==> 触发宝塔服务器同步（$hubRepo -> mirror-yule-mokuai.yml, tag=$tag）" -ForegroundColor Cyan
    gh workflow run mirror-yule-mokuai.yml -R $hubRepo -f tag=$tag
    if ($LASTEXITCODE -ne 0) { throw '触发 mirror-yule-mokuai.yml 失败' }
    Start-Sleep -Seconds 4
    $runId = gh run list -R $hubRepo --workflow mirror-yule-mokuai.yml --limit 1 --json databaseId --jq '.[0].databaseId'
    if ($runId) {
        Write-Host "==> 等待服务器同步完成（Run ID: $runId）..." -ForegroundColor Cyan
        gh run watch $runId -R $hubRepo --exit-status
        if ($LASTEXITCODE -ne 0) { throw '服务器镜像同步失败' }
    }

    # 7. 公网拉回校验 version.js 与 APK 哈希一致
    Write-Host "==> 公网拉回验签：$baseUrl/version.js" -ForegroundColor Cyan
    $remoteManifest = curl.exe --fail --silent --show-error --max-time 30 "$baseUrl/version.js?check=$([guid]::NewGuid())"
    if ($LASTEXITCODE -ne 0) { throw '公网访问 version.js 失败' }
    $parsed = $remoteManifest | ConvertFrom-Json
    if ($parsed.versionName -ne $versionName -or $parsed.sha256 -ne $apkSha256) {
        throw "公网 version.js 与本次构建不符！"
    }
    Write-Host "发布成功！" -ForegroundColor Green
    Write-Host "  下载页：$baseUrl/"
    Write-Host "  清单页：$baseUrl/version.js"
    Write-Host "  软件页：https://jokerx.top/projects/software/index.html"
}
