$ErrorActionPreference = "Stop"

Write-Host "==> Building standalone Windows bundle via PyInstaller..."
& .\.venv\Scripts\pyinstaller.exe --noconfirm --clean .\installer\prism_pdf.spec
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

$iscc = "C:\Users\akhte\AppData\Local\Programs\Inno Setup 6\ISCC.exe"
if (-not (Test-Path $iscc)) {
    throw "Inno Setup 6 compiler not found at $iscc"
}

Write-Host "==> Compiling Windows Installer Setup.exe via Inno Setup 6..."
& $iscc .\installer\prism_pdf.iss
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

Write-Host "==> Build complete:"
Get-ChildItem .\dist_installer
