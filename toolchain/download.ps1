function Receive-PinnedFile([string]$Url,[string]$Destination,[string]$Digest) {
    if (!(Test-Path -LiteralPath $Destination -PathType Leaf)) {
        & curl.exe -fLsS --proto '=https' --proto-redir '=https' --connect-timeout 15 --max-time 1200 --retry 2 --output "$Destination.part" $Url
        if ($LASTEXITCODE -ne 0) {throw "Download failed for $Destination"}
        if ((Get-FileHash -LiteralPath "$Destination.part").Hash -ne $Digest) {throw "Checksum mismatch for $Destination"}
        Move-Item -LiteralPath "$Destination.part" -Destination $Destination
    }
    if ((Get-FileHash -LiteralPath $Destination).Hash -ne $Digest) {throw "Checksum mismatch for $Destination"}
}
