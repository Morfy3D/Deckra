[CmdletBinding()]
param(
    [string]$Repository = "Morfy3D/Deckra",
    [string]$KeystorePath = "",
    [string]$KeyAlias = ""
)

$ErrorActionPreference = "Stop"
$PackageId = "com.velasmart.deckramobile"
$CurrentApkUrl = "https://raw.githubusercontent.com/Morfy3D/Deckra/main/mobile/DECKRA-Mobile.apk"

function Get-PlainText([Security.SecureString]$Value) {
    $pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($Value)
    try { return [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer) }
}

function Find-AndroidTool([string]$Name) {
    $command = Get-Command $Name -ErrorAction SilentlyContinue
    if ($command) { return $command.Source }

    $roots = @($env:ANDROID_SDK_ROOT, $env:ANDROID_HOME, "$env:LOCALAPPDATA\Android\Sdk") |
        Where-Object { -not [string]::IsNullOrWhiteSpace($_) } |
        Select-Object -Unique

    foreach ($root in $roots) {
        $found = Get-ChildItem -Path $root -Filter $Name -File -Recurse -ErrorAction SilentlyContinue |
            Sort-Object FullName -Descending |
            Select-Object -First 1
        if ($found) { return $found.FullName }
    }
    return $null
}

Write-Host ""
Write-Host "DEKRA Mobile | Configuração segura da atualização interna" -ForegroundColor Cyan
Write-Host "Repositório: $Repository"
Write-Host ""

$gh = Get-Command gh -ErrorAction SilentlyContinue
if (-not $gh) {
    throw "GitHub CLI (gh) não encontrado. Instale em https://cli.github.com/ e execute gh auth login."
}
& $gh.Source auth status --hostname github.com
if ($LASTEXITCODE -ne 0) { throw "Entre no GitHub primeiro com: gh auth login" }

$keytool = Get-Command keytool -ErrorAction SilentlyContinue
if (-not $keytool) { throw "keytool não encontrado. Instale um JDK 17 e abra um novo PowerShell." }

$apksigner = Find-AndroidTool "apksigner.bat"
if (-not $apksigner) { $apksigner = Find-AndroidTool "apksigner" }
if (-not $apksigner) {
    throw "apksigner não encontrado. Instale Android SDK Build-Tools pelo Android Studio ou configure ANDROID_SDK_ROOT."
}

if ([string]::IsNullOrWhiteSpace($KeystorePath)) {
    $candidatePaths = @(
        "$env:USERPROFILE\.android\debug.keystore",
        "$env:LOCALAPPDATA\DEKRA\deckra-mobile.jks",
        "$env:APPDATA\DEKRA\deckra-mobile.jks"
    )

    $projectRoot = Split-Path -Parent $PSScriptRoot
    if (Test-Path $projectRoot) {
        $candidatePaths += Get-ChildItem -Path $projectRoot -File -Recurse -Include *.jks,*.keystore -ErrorAction SilentlyContinue |
            Select-Object -ExpandProperty FullName
    }

    $candidatePaths = $candidatePaths |
        Where-Object { Test-Path $_ -PathType Leaf } |
        Select-Object -Unique

    if ($candidatePaths.Count -eq 1) {
        $KeystorePath = $candidatePaths[0]
        Write-Host "Chave local encontrada: $KeystorePath" -ForegroundColor Green
    }
    elseif ($candidatePaths.Count -gt 1) {
        Write-Host "Foram encontradas estas chaves:"
        for ($i = 0; $i -lt $candidatePaths.Count; $i++) {
            Write-Host "[$($i + 1)] $($candidatePaths[$i])"
        }
        $choice = Read-Host "Número da chave usada para assinar o DEKRA Mobile instalado"
        $index = 0
        if (-not [int]::TryParse($choice, [ref]$index) -or $index -lt 1 -or $index -gt $candidatePaths.Count) {
            throw "Seleção inválida."
        }
        $KeystorePath = $candidatePaths[$index - 1]
    }
    else {
        $KeystorePath = Read-Host "Caminho completo do arquivo .jks/.keystore original"
    }
}

$KeystorePath = [IO.Path]::GetFullPath($KeystorePath)
if (-not (Test-Path $KeystorePath -PathType Leaf)) {
    throw "Arquivo de assinatura não encontrado: $KeystorePath. Sem a chave original, o Android não aceita atualização por cima."
}

$isDefaultDebug = ([IO.Path]::GetFileName($KeystorePath) -ieq "debug.keystore")
if ([string]::IsNullOrWhiteSpace($KeyAlias)) {
    if ($isDefaultDebug) { $KeyAlias = "androiddebugkey" }
    else { $KeyAlias = Read-Host "Alias da chave dentro do keystore" }
}

if ($isDefaultDebug) {
    $storePassword = "android"
    $keyPassword = "android"
    Write-Host "Usando credenciais padrão do Android debug keystore." -ForegroundColor Yellow
}
else {
    $storePassword = Get-PlainText (Read-Host "Senha do keystore" -AsSecureString)
    $keyPassword = Get-PlainText (Read-Host "Senha da chave (Enter usa a senha do keystore)" -AsSecureString)
    if ([string]::IsNullOrEmpty($keyPassword)) { $keyPassword = $storePassword }
}

$tempRoot = Join-Path $env:TEMP ("deckra-signing-check-" + [guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $tempRoot | Out-Null
try {
    $installedApk = Join-Path $tempRoot "installed.apk"
    $adb = Get-Command adb -ErrorAction SilentlyContinue
    $usedInstalledApk = $false

    if ($adb) {
        $deviceLines = & $adb.Source devices 2>$null
        $connected = @($deviceLines | Where-Object { $_ -match "^\S+\s+device$" })
        if ($connected.Count -eq 1) {
            $remote = & $adb.Source shell pm path $PackageId 2>$null |
                Where-Object { $_ -match "^package:" } |
                Select-Object -First 1
            if ($remote) {
                $remotePath = $remote -replace "^package:", ""
                & $adb.Source pull $remotePath $installedApk | Out-Null
                if ($LASTEXITCODE -eq 0 -and (Test-Path $installedApk)) {
                    $usedInstalledApk = $true
                    Write-Host "Certificado será comparado com o APK instalado no celular." -ForegroundColor Green
                }
            }
        }
    }

    if (-not $usedInstalledApk) {
        $installedApk = Join-Path $tempRoot "published-current.apk"
        Write-Host "Celular não encontrado via ADB; usando o APK atualmente publicado como referência." -ForegroundColor Yellow
        Invoke-WebRequest -Uri $CurrentApkUrl -OutFile $installedApk
    }

    $apkSignatureText = (& $apksigner verify --print-certs $installedApk 2>&1 | Out-String)
    if ($LASTEXITCODE -ne 0) { throw "Não foi possível verificar a assinatura do APK de referência." }
    $apkMatch = [regex]::Match($apkSignatureText, "Signer #1 certificate SHA-256 digest:\s*([0-9A-Fa-f]{64})")
    if (-not $apkMatch.Success) { throw "O apksigner não retornou o certificado SHA-256 do APK." }
    $apkFingerprint = $apkMatch.Groups[1].Value.ToUpperInvariant()

    $certificateFile = Join-Path $tempRoot "keystore-certificate.der"
    & $keytool.Source -exportcert -keystore $KeystorePath -alias $KeyAlias -storepass $storePassword -file $certificateFile 2>&1 | Out-Null
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path $certificateFile)) {
        throw "Não foi possível abrir o keystore com esse alias/senha."
    }
    $keyFingerprint = (Get-FileHash -Path $certificateFile -Algorithm SHA256).Hash.ToUpperInvariant()

    Write-Host ""
    Write-Host "Certificado APK:       $apkFingerprint"
    Write-Host "Certificado keystore:  $keyFingerprint"
    if ($apkFingerprint -ne $keyFingerprint) {
        throw "A chave não corresponde ao APK instalado/publicado. NÃO configure essa chave: a atualização seria rejeitada pelo Android. Informe o keystore original."
    }

    Write-Host ""
    Write-Host "Assinatura compatível confirmada." -ForegroundColor Green
    Write-Host "Configurando os secrets privados do GitHub..."

    $keystoreBase64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes($KeystorePath))
    $secretValues = [ordered]@{
        DECKRA_ANDROID_KEYSTORE_BASE64 = $keystoreBase64
        DECKRA_ANDROID_KEYSTORE_PASSWORD = $storePassword
        DECKRA_ANDROID_KEY_ALIAS = $KeyAlias
        DECKRA_ANDROID_KEY_PASSWORD = $keyPassword
    }

    foreach ($secretName in $secretValues.Keys) {
        $secretValues[$secretName] | & $gh.Source secret set $secretName --repo $Repository
        if ($LASTEXITCODE -ne 0) { throw "Falha ao configurar o secret $secretName. Verifique se sua conta tem permissão de administração no repositório." }
        Write-Host "  OK: $secretName" -ForegroundColor Green
    }

    Write-Host ""
    Write-Host "Disparando a publicação assinada..."
    & $gh.Source workflow run deckra-mobile-apk.yml --repo $Repository --ref main
    if ($LASTEXITCODE -ne 0) { throw "Secrets configurados, mas não consegui iniciar o workflow. Rode: gh workflow run deckra-mobile-apk.yml --repo $Repository --ref main" }

    Write-Host ""
    Write-Host "Pronto. O GitHub vai compilar a versão assinada e atualizar mobile/versao.json automaticamente." -ForegroundColor Green
    Write-Host "Acompanhe em: https://github.com/$Repository/actions/workflows/deckra-mobile-apk.yml"
}
finally {
    Remove-Item -Path $tempRoot -Recurse -Force -ErrorAction SilentlyContinue
}
