# Points the XML screens at the new fonts. Edits your files in place; a backup is made first.
$ErrorActionPreference = 'Stop'
$res = Join-Path (Get-Location) 'app\src\main\res'
if (-not (Test-Path $res)) { throw 'Run this from the project folder.' }
$backup = Join-Path (Split-Path (Get-Location) -Parent) ('MangaNest-backup-fonts-' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
Copy-Item $res $backup -Recurse
$utf8 = New-Object System.Text.UTF8Encoding($false)
$changed = 0

foreach ($file in Get-ChildItem $res -Recurse -File -Filter *.xml) {
    if ($file.Directory.Name -eq 'font') { continue }
    $text = [IO.File]::ReadAllText($file.FullName)
    $new = $text.Replace('fontFamily="sans-serif-black"', 'fontFamily="@font/display"')
    $new = [regex]::Replace($new, 'fontFamily="sans-serif(-medium)?"', 'fontFamily="@font/body"')
    $new = [regex]::Replace($new, '(name="(android:)?fontFamily">)sans-serif-black<', '${1}@font/display<')
    $new = [regex]::Replace($new, '(name="(android:)?fontFamily">)sans-serif(-medium)?<', '${1}@font/body<')
    # The app theme covers every text view that names no font.
    if ($file.Name -eq 'themes.xml' -and $new -notmatch '@font/body') {
        $items = "`n        <item name=`"android:fontFamily`">@font/body</item>`n        <item name=`"fontFamily`">@font/body</item>"
        $new = ([regex]'<item name="android:windowBackground">@color/bg</item>').Replace($new, ('$0' + $items), 1)
    }
    if ($new -cne $text) {
        [IO.File]::WriteAllText($file.FullName, $new, $utf8)
        Write-Host "updated $($file.Name)"
        $changed++
    }
}
Write-Host "`n$changed files updated. Backup: $backup"
