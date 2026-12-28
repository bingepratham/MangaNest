# Lets XML screens use their own fonts again. A backup is made first. Safe to run twice.
$ErrorActionPreference = 'Stop'
$res = Join-Path (Get-Location) 'app\src\main\res'
if (-not (Test-Path (Join-Path $res 'font\body.xml'))) { throw 'Run this from the project folder, after P21.' }
$backup = Join-Path (Split-Path (Get-Location) -Parent) ('MangaNest-backup-xmlfonts-' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
Copy-Item $res $backup -Recurse
$utf8 = New-Object System.Text.UTF8Encoding($false)

function Save($path, $old, $new) {
    if ($new -cne $old) {
        [IO.File]::WriteAllText($path, $new, $utf8)
        Write-Host "fixed $(Split-Path $path -Leaf)"
    }
}

# 1. The theme's plain "fontFamily" beats every view's android:fontFamily. Remove it.
foreach ($file in Get-ChildItem $res -Recurse -File -Filter *.xml | Where-Object { $_.Directory.Name -like 'values*' }) {
    $text = [IO.File]::ReadAllText($file.FullName)
    Save $file.FullName $text ([regex]::Replace($text, '[ \t]*<item name="fontFamily">@font/body</item>\r?\n?', ''))
}

# 2. Make XML weights match the Compose screens: body = Medium, headings = Bold.
function Set-NormalWeight($family, $font) {
    $path = Join-Path $res "font\$family.xml"
    $text = [IO.File]::ReadAllText($path)
    $entry = "<font android:font=`"@font/$font`" android:fontStyle=`"normal`" android:fontWeight=`"400`" app:font=`"@font/$font`" app:fontStyle=`"normal`" app:fontWeight=`"400`" />"
    # Drop any 400 entry and the semi-bold heading entry, then add the wanted one.
    $new = [regex]::Replace($text, '[ \t]*<font [^>]*android:fontWeight="400"[^>]*/>\r?\n?', '')
    if ($family -eq 'display') { $new = [regex]::Replace($new, '[ \t]*<font [^>]*sora_semibold[^>]*/>\r?\n?', '') }
    $new = $new.Replace('</font-family>', "    $entry`n</font-family>")
    Save $path $text $new
}
Set-NormalWeight 'body' 'inter_medium'
Set-NormalWeight 'display' 'sora_bold'
Write-Host "`nDone. Backup: $backup"
