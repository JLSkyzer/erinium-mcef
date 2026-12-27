# Copie les classes Java de notre fork de java-cef (source set `jcef`) et note le commit du fork.
# Usage : powershell -File tools\Synchroniser-JavaCef.ps1 [-Fork <clone de erinium-java-cef>]
# Sans -Fork, le clone est attendu a cote de ce depot, dans un dossier erinium-java-cef.
# Le fork doit etre propre (tout est commite) : le commit note decide des natifs telecharges par MCEF.
param([string]$Fork)
$ErrorActionPreference = 'Stop'
$racine = Split-Path -Parent $PSScriptRoot
if (-not $Fork) { $Fork = Join-Path (Split-Path -Parent $racine) 'erinium-java-cef' }
$cible  = Join-Path $racine 'src\jcef\java'

$sale = git -C $Fork status --porcelain --untracked-files=no
if ($LASTEXITCODE -ne 0) { throw "Pas un depot git : $Fork" }
if ($sale) { throw "Le fork a des modifications non commitees : commit d'abord.`n$sale" }
# Le dernier commit qui change autre chose que la documentation : un commit du README n'a pas de natifs publies.
$commit = (git -C $Fork log -1 --format=%H -- . ':(exclude)*.md').Trim()

if (Test-Path $cible) { Remove-Item $cible -Recurse -Force }
New-Item -ItemType Directory $cible | Out-Null
# Seul `org` est utile (les tests et le manifeste de java-cef ne vont pas dans le mod).
Copy-Item (Join-Path $Fork 'java\org') $cible -Recurse
Set-Content -Path (Join-Path $racine 'src\jcef\java-cef-commit.txt') -Value $commit -Encoding ASCII -NoNewline
$n = (Get-ChildItem $cible -Recurse -Filter *.java).Count
Write-Output "OK : $n fichiers Java copies, commit du fork $commit"
