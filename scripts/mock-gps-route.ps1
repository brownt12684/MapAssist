param(
    [string]$Device = '48161FDAS0061B',
    [double]$StartLatitude = [double]::NaN,
    [double]$StartLongitude = [double]::NaN,
    [int]$StepMeters = 18,
    [int]$StepDelayMs = 1200,
    [switch]$KeepProvider
)

$ErrorActionPreference = 'Stop'

function Invoke-Adb {
    param([string[]]$Arguments)
    & adb -s $Device @Arguments
}

function Get-CurrentLatLng {
    $dump = Invoke-Adb @('shell', 'dumpsys', 'location')
    $match = [regex]::Match($dump, 'last location=Location\[(?:gps|fused) ([\-0-9.]+),([\-0-9.]+)')
    if (-not $match.Success) {
        throw 'Could not determine current device latitude/longitude from dumpsys location.'
    }
    [pscustomobject]@{
        Latitude = [double]$match.Groups[1].Value
        Longitude = [double]$match.Groups[2].Value
    }
}

function Add-TestProvider {
    Invoke-Adb @(
        'shell', 'cmd', 'location', 'providers', 'add-test-provider', 'gps',
        '--requiresSatellite',
        '--supportsAltitude',
        '--supportsSpeed',
        '--supportsBearing',
        '--powerRequirement', '1'
    ) | Out-Null
    Invoke-Adb @('shell', 'cmd', 'location', 'providers', 'set-test-provider-enabled', 'gps', 'true') | Out-Null
}

function Remove-TestProvider {
    Invoke-Adb @('shell', 'cmd', 'location', 'providers', 'remove-test-provider', 'gps') | Out-Null
}

function Set-MockLocation {
    param(
        [double]$Latitude,
        [double]$Longitude,
        [double]$Bearing,
        [double]$SpeedMps = 7.5
    )

    $now = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds()
    Invoke-Adb @(
        'shell', 'cmd', 'location', 'providers', 'set-test-provider-location', 'gps',
        '--location', ('{0},{1}' -f $Latitude.ToString([Globalization.CultureInfo]::InvariantCulture), $Longitude.ToString([Globalization.CultureInfo]::InvariantCulture)),
        '--accuracy', '5.0',
        '--time', $now
    ) | Out-Null
}

function Move-Point {
    param(
        [double]$Latitude,
        [double]$Longitude,
        [double]$NorthMeters,
        [double]$EastMeters
    )

    $latDelta = $NorthMeters / 111111.0
    $lonDelta = $EastMeters / (111111.0 * [Math]::Cos($Latitude * [Math]::PI / 180.0))
    [pscustomobject]@{
        Latitude = $Latitude + $latDelta
        Longitude = $Longitude + $lonDelta
    }
}

if ([double]::IsNaN($StartLatitude) -or [double]::IsNaN($StartLongitude)) {
    $origin = Get-CurrentLatLng
    $StartLatitude = $origin.Latitude
    $StartLongitude = $origin.Longitude
}

$segments = @(
    @{ North = 1; East = 0; Bearing = 0.0; Steps = 6 },
    @{ North = 0; East = 1; Bearing = 90.0; Steps = 6 },
    @{ North = -1; East = 0; Bearing = 180.0; Steps = 6 },
    @{ North = 0; East = -1; Bearing = 270.0; Steps = 6 }
)

$currentLat = $StartLatitude
$currentLon = $StartLongitude

Write-Output ("Starting mock route at {0}, {1}" -f $currentLat, $currentLon)

try {
    Add-TestProvider

    foreach ($segment in $segments) {
        for ($i = 0; $i -lt $segment.Steps; $i++) {
            $nextPoint = Move-Point -Latitude $currentLat -Longitude $currentLon -NorthMeters ($segment.North * $StepMeters) -EastMeters ($segment.East * $StepMeters)
            $currentLat = $nextPoint.Latitude
            $currentLon = $nextPoint.Longitude
            Set-MockLocation -Latitude $currentLat -Longitude $currentLon -Bearing $segment.Bearing
            Write-Output ("Mock location -> {0}, {1} bearing {2}" -f $currentLat, $currentLon, $segment.Bearing)
            Start-Sleep -Milliseconds $StepDelayMs
        }
    }
} finally {
    if (-not $KeepProvider) {
        Remove-TestProvider
        Write-Output 'Removed mock gps test provider.'
    }
}
