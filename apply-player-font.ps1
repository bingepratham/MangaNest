# Makes text styled in code use the app font. Edits your files in place; a backup is made first.
$ErrorActionPreference = 'Stop'
$main = Join-Path (Get-Location) 'app\src\main'
if (-not (Test-Path (Join-Path $main 'res\font\body.xml'))) { throw 'Merge the P21 fonts first, and run this from the project folder.' }
$backup = Join-Path (Split-Path (Get-Location) -Parent) ('MangaNest-backup-playerfont-' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
Copy-Item $main $backup -Recurse
$utf8 = New-Object System.Text.UTF8Encoding($false)

$rules = @(
    @('setTypeface\((?:android\.graphics\.)?Typeface\.DEFAULT, (?:android\.graphics\.)?Typeface\.BOLD\)', 'setTypeface(com.example.manhwanest.ui.theme.AppFonts.bold)'),
    @('(?:android\.graphics\.)?Typeface\.create\("sans-serif-medium", (?:android\.graphics\.)?Typeface\.NORMAL\)', 'com.example.manhwanest.ui.theme.AppFonts.medium'),
    @('(?:android\.graphics\.)?Typeface\.create\("sans-serif", (?:android\.graphics\.)?Typeface\.BOLD\)', 'com.example.manhwanest.ui.theme.AppFonts.bold'),
    @('(?:android\.graphics\.)?Typeface\.DEFAULT_BOLD\b', 'com.example.manhwanest.ui.theme.AppFonts.bold'),
    @('else (?:android\.graphics\.)?Typeface\.DEFAULT\b', 'else com.example.manhwanest.ui.theme.AppFonts.regular')
)

$changed = 0
foreach ($file in Get-ChildItem (Join-Path $main 'java') -Recurse -File -Include *.kt,*.java) {
    if (@('AppFonts.kt','SubtitleStyler.kt') -contains $file.Name) { continue }
    $text = [IO.File]::ReadAllText($file.FullName)
    $new = $text
    foreach ($rule in $rules) { $new = [regex]::Replace($new, $rule[0], $rule[1]) }
    if ($new -cne $text) {
        [IO.File]::WriteAllText($file.FullName, $new, $utf8)
        Write-Host "updated $($file.Name)"
        $changed++
    }
}

# The fonts are loaded once, when the app starts.
$manifest = Join-Path $main 'AndroidManifest.xml'
$xml = [IO.File]::ReadAllText($manifest)
if ($xml -notmatch 'android:name="\.ManhwaApp"') {
    $xml = ([regex]'<application\b').Replace($xml, '<application android:name=".ManhwaApp"', 1)
    [IO.File]::WriteAllText($manifest, $xml, $utf8)
}
Write-Host "`n$changed files updated. Backup: $backup"
