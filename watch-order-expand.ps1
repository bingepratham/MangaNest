$ErrorActionPreference = 'Stop'
$path = Join-Path $PSScriptRoot 'app\src\main\java\com\example\manhwanest\DetailInfoBinder.java'
$code = [IO.File]::ReadAllText($path)

$pattern = '(?s)private void showWatchOrder\(\) \{.*?(?=private void openMedia\()'
if (-not [regex]::IsMatch($code, $pattern)) {
    throw 'showWatchOrder() was not found. Nothing was changed.'
}

$method = @'
private void showWatchOrder() {
        final boolean[] cancelled = {false};
        final com.example.manhwanest.ui.stream.StreamCard card =
                new com.example.manhwanest.ui.stream.StreamCard(activity, () -> cancelled[0] = true);
        card.loading();

        Manga self = new Manga(mediaId, mediaTitle, coverUrl, "");
        self.setType(mediaType);

        WatchOrder.build(activity.getApplicationContext(), self, relationEdges, mediaType, (list, index) -> {
            if (cancelled[0] || activity.isFinishing() || activity.isDestroyed()) return;

            String[] names = new String[list.size()];
            for (int i = 0; i < list.size(); i++) {
                Manga m = list.get(i);
                String line = (i + 1) + ". " + m.getTitle();
                if (!TextUtils.isEmpty(m.getSubtitle())) line += "  (" + m.getSubtitle() + ")";
                names[i] = (i == index ? "\u25B6 " : "") + line;
            }
            card.options(anime ? activity.getString(R.string.watch_order_title) : activity.getString(R.string.reading_order_title), names,
                    which -> {
                        card.close();
                        if (which != index) openMedia(list.get(which));
                    });
        });
    }

    
'@

$code = [regex]::Replace($code, $pattern, { param($m) $method })
[IO.File]::WriteAllText($path, $code, (New-Object Text.UTF8Encoding($false)))
Write-Host 'Watch order now expands from the M card.'
