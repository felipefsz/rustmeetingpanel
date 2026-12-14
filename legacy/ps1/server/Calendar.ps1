# Domain calendar: Memorial date, year text and daily text (docs/DOMAIN-NOTES.md).
# Public official routes only, cached on disk; the panel works offline with the
# last good data. Refresh is lazy and rare (weekly for Memorial/year text,
# daily for the daily text).

function Get-CalendarCachePath {
    $root = if ($script:StorageRuntimeRoot) { $script:StorageRuntimeRoot } else { Join-Path $script:StorageRoot 'runtime' }
    if (-not (Test-Path -LiteralPath $root)) { New-Item -ItemType Directory -Force -Path $root | Out-Null }
    Join-Path $root 'calendar.json'
}

function ConvertFrom-HtmlText {
    param([string]$Html)
    $text = [regex]::Replace($Html, '(?is)<script.*?</script>|<style.*?</style>', ' ')
    $text = [regex]::Replace($text, '(?s)<[^>]+>', ' ')
    [regex]::Replace([System.Net.WebUtility]::HtmlDecode($text), '\s+', ' ').Trim()
}

function Get-CalendarInfo {
    $path = Get-CalendarCachePath
    $cache = $null
    if (Test-Path -LiteralPath $path -PathType Leaf) {
        try { $cache = Get-Content -LiteralPath $path -Raw -Encoding UTF8 | ConvertFrom-Json } catch { $cache = $null }
    }
    $today = (Get-Date).ToString('yyyy-MM-dd')
    $fresh = $cache -and $cache.fetchedOn -eq $today -and $cache.memorialDate
    if ($fresh) { return $cache }

    $info = [ordered]@{
        fetchedOn = $today
        memorialDate = if ($cache) { [string]$cache.memorialDate } else { '' }
        memorialDays = $null
        yearText = if ($cache) { [string]$cache.yearText } else { '' }
        dailyText = ''
        dailyDate = $today
        source = 'cache'
    }
    try {
        $memorial = (Get-RemoteText -Uri 'https://hub.jw.org/meetings/api/memorial' -Source 'jw' -TimeoutSeconds 10) | ConvertFrom-Json
        if ($memorial.memorialDate) { $info.memorialDate = [string]$memorial.memorialDate }
    } catch { }
    try {
        $availability = (Get-RemoteText -Uri 'https://wol.jw.org/wol/api/v1/availability/document/yeartext' -Source 'wol' -TimeoutSeconds 10) | ConvertFrom-Json
        $written = [string](Get-SourceProfile).writtenLanguage
        $entry = @($availability.items | Where-Object { $_.language -eq $written } | Select-Object -First 1)[0]
        if ($entry) {
            $page = Get-RemoteText -Uri ('https://wol.jw.org' + [string]$entry.finderUrl) -Source 'wol' -TimeoutSeconds 10
            if ($page -match '(?is)<title>(.*?)</title>') {
                $title = ConvertFrom-HtmlText $Matches[1]
                $info.yearText = ($title -replace '\s*[—-]\s*BIBLIOTECA.*$', '').Trim()
            }
        }
    } catch { }
    try {
        $now = Get-Date
        $dailyUrl = 'https://wol.jw.org/pt/wol/dt/r5/lp-t/{0}/{1}/{2}' -f $now.Year, $now.Month, $now.Day
        $daily = ConvertFrom-HtmlText (Get-RemoteText -Uri $dailyUrl -Source 'wol' -TimeoutSeconds 10)
        if ($daily -match 'Examine as Escrituras Diariamente.*?(\d{4})\s+(.+?—\s*.{0,24}?\d+:\d+\s*\.)') {
            $info.dailyText = $Matches[2].Trim()
        }
    } catch { }
    if ($info.memorialDate) {
        $info.memorialDays = [int]([datetime]$info.memorialDate - (Get-Date).Date).TotalDays
        $info.source = 'official'
    }
    $result = [pscustomobject]$info
    try { $result | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath $path -Encoding UTF8 } catch { }
    $result
}
