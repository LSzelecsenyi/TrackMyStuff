# Resets Founding Tester participation for one user in the local Docker database.
# FounderOnly keeps workouts, plans, schedules, and preferences.
# FullReset also clears that debug app's local user data on the one attached emulator
# and keeps the Google session. It refuses production databases and non-emulator devices.
param(
    [Parameter(Mandatory = $true)]
    [string]$UserId,
    [ValidateSet("FounderOnly", "FullReset")]
    [string]$Mode = "FounderOnly"
)

$ErrorActionPreference = "Stop"
if ($UserId -notmatch '^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$') {
    throw "UserId must be a UUID."
}

$published = docker port strict-postgres 5432
if ($published.Trim() -ne "127.0.0.1:5433") {
    throw "Refusing to reset. strict-postgres is not published only on 127.0.0.1:5433 ($published)."
}
$database = (docker exec strict-postgres psql -U strict -d strict -t -A -c "select current_database();").Trim()
if ($database -ne "strict") {
    throw "Refusing to reset. The container database is '$database', not strict."
}

$packageName = "com.strictworkout.app.debug"
$serial = $null
if ($Mode -eq "FullReset") {
    $repoRoot = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
    $propertiesPath = Join-Path $repoRoot "local.properties"
    if (Test-Path $propertiesPath) {
        $api = Select-String -Path $propertiesPath -Pattern '^\s*strict\.api\.baseUrl\s*=' | Select-Object -Last 1
        if ($null -ne $api -and $api.Line -notmatch '127\.0\.0\.1|localhost|10\.0\.2\.2') {
            throw "Refusing FullReset. strict.api.baseUrl is not a local backend."
        }
    }
    $serials = @()
    foreach ($line in @(adb devices)) {
        if ($line -match '^(emulator-\d+)\s+device$') {
            $serials += $Matches[1]
        }
    }
    if ($serials.Count -ne 1) {
        throw "FullReset requires exactly one local emulator. Found: $($serials -join ', ')."
    }
    $serial = $serials[0]
    $packagePath = adb -s $serial shell pm path $packageName
    if ($packagePath -notmatch "package:") {
        throw "Refusing FullReset. $packageName is not installed on $serial."
    }
    Write-Output "emulator $serial package $packageName"
}

$allowAbsent = if ($Mode -eq "FullReset") { "1" } else { "0" }
$backupRoot = Join-Path $env:TEMP ("strict-founder-reset-" + (Get-Date -Format "yyyyMMdd-HHmmss") + "-" + $Mode)
New-Item -ItemType Directory -Path $backupRoot | Out-Null
Write-Output "backup $backupRoot"

function Export-LocalTable([string]$Name, [string]$Sql) {
    $destination = Join-Path $backupRoot "$Name.csv"
    docker exec strict-postgres psql -U strict -d strict -c $Sql | Out-File -FilePath $destination -Encoding utf8
    if ($LASTEXITCODE -ne 0) {
        throw "Could not back up $Name. Nothing was reset."
    }
}

Export-LocalTable "founder_application" "COPY (SELECT * FROM founder_application WHERE user_id = '$UserId') TO STDOUT WITH CSV HEADER"
Export-LocalTable "founder_workout_event" "COPY (SELECT e.* FROM founder_workout_event e JOIN founder_application a ON a.id = e.founder_application_id WHERE a.user_id = '$UserId') TO STDOUT WITH CSV HEADER"
Export-LocalTable "founder_program_capacity" "COPY (SELECT * FROM founder_program_capacity WHERE id = 1) TO STDOUT WITH CSV HEADER"
Export-LocalTable "account_status_grant" "COPY (SELECT * FROM account_status_grant WHERE user_id = '$UserId') TO STDOUT WITH CSV HEADER"
Export-LocalTable "entitlement_grant" "COPY (SELECT * FROM entitlement_grant WHERE user_id = '$UserId') TO STDOUT WITH CSV HEADER"

if ($Mode -eq "FullReset") {
    adb -s $serial shell am force-stop $packageName | Out-Null
    $python = Get-Command python -ErrorAction SilentlyContinue
    if ($null -eq $python) {
        throw "FullReset needs Python to back up application files without changing their bytes."
    }
    $backupScript = Join-Path $backupRoot "backup-app-data.py"
    @'
import pathlib, subprocess, sys
serial, package, destination = sys.argv[1:]
root = pathlib.Path(destination)
root.mkdir(parents=True, exist_ok=True)
existing = []
for name in ("files", "no_backup", "databases", "shared_prefs"):
    probe = subprocess.run(["adb", "-s", serial, "shell", "run-as", package, "ls", name], capture_output=True)
    if probe.returncode == 0:
        existing.append(name)
if not existing:
    raise SystemExit("no application directories to back up")
data = subprocess.check_output(["adb", "-s", serial, "exec-out", "run-as", package, "tar", "-c", *existing])
(root / "app-data.tar").write_bytes(data)
'@ | Set-Content -Path $backupScript -Encoding ascii
    python $backupScript $serial $packageName $backupRoot
    if ($LASTEXITCODE -ne 0) {
        throw "Application data backup failed. Nothing was reset."
    }
}

$before = docker exec strict-postgres psql -U strict -d strict -t -A -c @"
select coalesce(status, 'NONE') || '|' ||
       (select enrolled_count || '|' || capacity || '|' || lifecycle from founder_program_capacity where id = 1) || '|' ||
       (select count(*) from founder_application where user_id <> '$UserId')
from (select status from founder_application where user_id = '$UserId') application
right join (select 1) present on true;
"@
Write-Output "mode $Mode"
Write-Output "before $before"

$script = Join-Path $PSScriptRoot "reset-local-founder-test-account.sql"
Get-Content -Raw $script | docker exec -i strict-postgres psql -U strict -d strict -v target_user="$UserId" -v allow_absent="$allowAbsent" -v ON_ERROR_STOP=1
if ($LASTEXITCODE -ne 0) {
    throw "Local founder reset failed and was rolled back."
}

if ($Mode -eq "FullReset") {
    $wipeScript = Join-Path $backupRoot "wipe-app-data.py"
    @'
import subprocess, sys
serial, package = sys.argv[1:]
keep = {"strict_session.bin", "active_account.txt", "verified_account.json"}

def adb_run(*args):
    return subprocess.run(["adb", "-s", serial, "shell", "run-as", package, *args], capture_output=True, text=True)

def exists(path):
    return adb_run("ls", path).returncode == 0

def run(*args):
    completed = adb_run(*args)
    if completed.returncode != 0:
        raise SystemExit(completed.stderr.strip() or completed.stdout.strip() or "wipe command failed")

for name in keep:
    if not exists(f"no_backup/{name}"):
        raise SystemExit(f"missing no_backup/{name}; refusing to wipe")
run("rm", "-rf", "files/datastore", "files/strict_user_data", "databases", "shared_prefs", "cache")
listing = adb_run("ls", "files")
if listing.returncode == 0:
    for name in listing.stdout.split():
        if name.startswith("progress_photos") or name == "privacy_policy_notice.txt":
            run("rm", "-rf", f"files/{name}")
preserved = adb_run("ls", "no_backup")
if preserved.returncode == 0:
    for name in preserved.stdout.split():
        if name not in keep and name not in {".", ".."}:
            run("rm", "-rf", f"no_backup/{name}")
for name in keep:
    if not exists(f"no_backup/{name}"):
        raise SystemExit(f"identity file no_backup/{name} was removed")
for path in ("files/strict_user_data", "files/datastore", "databases", "shared_prefs"):
    if exists(path):
        raise SystemExit(f"{path} is still present")
print("local-data FRESH")
'@ | Set-Content -Path $wipeScript -Encoding ascii
    python $wipeScript $serial $packageName
    if ($LASTEXITCODE -ne 0) {
        throw "FullReset removed the founder application, but local application data could not be cleared."
    }
    $transports = @(adb -s $serial shell bmgr list transports)
    $wiped = 0
    foreach ($line in $transports) {
        if ($line -match '([A-Za-z0-9_.]+/[A-Za-z0-9_.]+)') {
            adb -s $serial shell bmgr wipe $Matches[1] $packageName | Out-Null
            if ($LASTEXITCODE -eq 0) {
                $wiped += 1
            }
        }
    }
    if ($wiped -eq 0) {
        Write-Output "bmgr wipe did not find a transport. Local files are already cleared and the app was not launched."
    } else {
        Write-Output "bmgr wiped $wiped transport(s)"
    }
    adb -s $serial reverse tcp:8082 tcp:8082 | Out-Null
}

$after = docker exec strict-postgres psql -U strict -d strict -t -A -c @"
select (select count(*) from founder_application where user_id = '$UserId') || '|' ||
       (select count(*) from founder_workout_event e join founder_application a on a.id = e.founder_application_id where a.user_id = '$UserId') || '|' ||
       (select enrolled_count || '|' || capacity || '|' || lifecycle from founder_program_capacity where id = 1) || '|' ||
       (select count(*) from founder_application where user_id <> '$UserId') || '|' ||
       (select count(*) from account_status_grant where user_id = '$UserId') || '|' ||
       (select count(*) from entitlement_grant where user_id = '$UserId' and source in ('FOUNDER_PRO', 'FOUNDER_LIFETIME'));
"@
Write-Output "after $after"
