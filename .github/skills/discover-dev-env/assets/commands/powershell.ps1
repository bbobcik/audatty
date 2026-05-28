# Machine-local command adapter for Windows PowerShell.
#
# This file is machine-bound and should not be committed.
# Keep it thin, explicit, and close to verified repository workflows.

Set-StrictMode -Version Latest

function Get-DevRepoRoot {
    $scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
    return (Resolve-Path (Join-Path $scriptDir "..\..")).Path
}

function Invoke-DevSetup {
    throw "Invoke-DevSetup: no machine-local setup configured for PowerShell"
}

function Invoke-DevBuild {
    param(
        [Parameter(ValueFromRemainingArguments = $true)]
        [string[]] $Args
    )
    throw "Invoke-DevBuild: no machine-local build command configured for PowerShell"
}

function Invoke-DevTest {
    param(
        [Parameter(ValueFromRemainingArguments = $true)]
        [string[]] $Args
    )
    throw "Invoke-DevTest: no machine-local test command configured for PowerShell"
}

function Invoke-DevPackage {
    param(
        [Parameter(ValueFromRemainingArguments = $true)]
        [string[]] $Args
    )
    throw "Invoke-DevPackage: no machine-local package command configured for PowerShell"
}

function Test-DevHasJava {
    return $null -ne (Get-Command java -ErrorAction SilentlyContinue)
}

function Test-DevHasDocker {
    return $null -ne (Get-Command docker -ErrorAction SilentlyContinue)
}

function Invoke-DevCheckAll {
    Write-Output ("repo_root=" + (Get-DevRepoRoot))
    if (Test-DevHasJava) {
        Write-Output "java=present"
    } else {
        Write-Output "java=missing"
    }
    if (Test-DevHasDocker) {
        Write-Output "docker=present"
    } else {
        Write-Output "docker=missing"
    }
}

param(
    [Parameter(Position = 0)]
    [string] $Command,

    [Parameter(Position = 1, ValueFromRemainingArguments = $true)]
    [string[]] $RemainingArgs
)

switch ($Command) {
    "" { }
    "repo_root" { Get-DevRepoRoot }
    "setup" { Invoke-DevSetup }
    "build" { Invoke-DevBuild @RemainingArgs }
    "test" { Invoke-DevTest @RemainingArgs }
    "package" { Invoke-DevPackage @RemainingArgs }
    "check_all" { Invoke-DevCheckAll }
    default {
        throw "Unknown command: $Command. Supported commands: repo_root, setup, build, test, package, check_all"
    }
}
