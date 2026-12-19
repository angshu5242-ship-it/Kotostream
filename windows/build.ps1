$ErrorActionPreference = 'Stop'
$winDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$repoRoot = Split-Path -Parent $winDir
$vendorDir = Join-Path $winDir 'vendor'
$wv2Dir = Join-Path $vendorDir 'wv2'
$coreDll = Join-Path $wv2Dir 'lib\net462\Microsoft.Web.WebView2.Core.dll'
$wfDll = Join-Path $wv2Dir 'lib\net462\Microsoft.Web.WebView2.WinForms.dll'
$nativeLoader = Join-Path $wv2Dir 'runtimes\win-x64\native\WebView2Loader.dll'
$icoPath = Join-Path $winDir 'Assets\KotoStream.ico'
$outExe = Join-Path $repoRoot 'releases\KotoStream-Windows-x64.exe'

if (-not (Test-Path $coreDll) -or -not (Test-Path $wfDll) -or -not (Test-Path $nativeLoader)) {
  New-Item -ItemType Directory -Force -Path $vendorDir | Out-Null
  $zip = Join-Path $vendorDir 'webview2.zip'
  Write-Host 'Downloading Microsoft.Web.WebView2 1.0.2903.40...'
  Invoke-WebRequest -UseBasicParsing -Uri 'https://www.nuget.org/api/v2/package/Microsoft.Web.WebView2/1.0.2903.40' -OutFile $zip
  Expand-Archive -Path $zip -DestinationPath $wv2Dir -Force
}

$csc = 'C:\Windows\Microsoft.NET\Framework64\v4.0.30319\csc.exe'
if (-not (Test-Path $csc)) {
  throw "C# compiler not found at $csc"
}

New-Item -ItemType Directory -Force -Path (Split-Path -Parent $outExe) | Out-Null

& $csc /nologo /optimize+ /platform:x64 /target:winexe `
  "/out:$outExe" `
  "/win32icon:$icoPath" `
  "/reference:System.dll" `
  "/reference:System.Drawing.dll" `
  "/reference:System.Windows.Forms.dll" `
  "/reference:System.Core.dll" `
  "/reference:Microsoft.CSharp.dll" `
  "/reference:$coreDll" `
  "/reference:$wfDll" `
  "/resource:$nativeLoader,KotoStream.Windows.WebView2Loader.dll" `
  "/resource:$coreDll,KotoStream.Windows.Microsoft.Web.WebView2.Core.dll" `
  "/resource:$wfDll,KotoStream.Windows.Microsoft.Web.WebView2.WinForms.dll" `
  "/resource:$icoPath,KotoStream.Windows.Assets.KotoStream.ico" `
  (Join-Path $winDir 'Program.cs')

if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
$item = Get-Item $outExe
Write-Host ("Built Windows executable: {0} ({1:N0} bytes)" -f $item.FullName, $item.Length)

# Try to build NSIS installer if available
$nsis = "C:\Program Files (x86)\NSIS\makensis.exe"
if (Test-Path $nsis) {
  Write-Host "Building NSIS installer..."
  $nsiFile = Join-Path $winDir 'KotoStream.nsi'
  & $nsis $nsiFile
  $installer = Join-Path $repoRoot 'releases\KotoStream-Setup-1.2.0-x64.exe'
  if (Test-Path $installer) {
    $instItem = Get-Item $installer
    Write-Host ("Built NSIS installer: {0} ({1:N0} bytes)" -f $instItem.FullName, $instItem.Length)
  }
} else {
  Write-Host "NSIS not found at $nsis - skipping installer build. Install NSIS from https://nsis.sourceforge.io/ to build the installer."
}