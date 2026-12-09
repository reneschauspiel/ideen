# Hinterlegt den Signaturschluessel (derselbe wie bei der Pro-Media-App) als GitHub-Secret der Ideen-App und startet den Build.
$ErrorActionPreference = "Stop"
$dir = "C:\Users\rene-\OneDrive\Claude\pro-media-business-os\android-app\keystore"
$repo = "reneschauspiel/ideen"
$b64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes((Join-Path $dir "release.keystore")))
$pw = (Get-Content (Join-Path $dir "passwort.txt") -Raw).Trim()
$b64 | gh secret set ANDROID_KEYSTORE_B64 -R $repo
$pw  | gh secret set ANDROID_KEYSTORE_PASSWORD -R $repo
gh workflow run android-apk.yml -R $repo
Write-Host ""
Write-Host "Fertig: Schluessel hinterlegt, Build laeuft (ca. 3-5 Min.). Claude Bescheid geben." -ForegroundColor Green
