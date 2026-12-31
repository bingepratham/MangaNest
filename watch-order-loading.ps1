$ErrorActionPreference = 'Stop'
$path = Join-Path $PSScriptRoot 'app\src\main\java\com\example\manhwanest\DetailInfoBinder.java'
$code = [IO.File]::ReadAllText($path)

if ($code.Contains('ui.stream.StreamCard')) { Write-Host 'Already applied.'; exit 0 }

$old = 'final LoadingHandle loading = Sheets\.showLoading\(activity, activity\.getString\(R\.string\.building_order\),\s*\(\) -> cancelled\[0\] = true\);'
$new = @'
final com.example.manhwanest.ui.stream.StreamCard loading =
                new com.example.manhwanest.ui.stream.StreamCard(activity, () -> cancelled[0] = true);
        loading.loading();
'@.TrimEnd()

if (-not [regex]::IsMatch($code, $old) -or -not $code.Contains('loading.dismiss();')) {
    throw 'DetailInfoBinder.java differs from the expected code. Nothing was changed.'
}

$code = [regex]::Replace($code, $old, $new)
$code = $code.Replace('loading.dismiss();', 'loading.close();')
[IO.File]::WriteAllText($path, $code, (New-Object Text.UTF8Encoding($false)))
Write-Host 'Watch order now uses the M loader.'
