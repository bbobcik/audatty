# Run in the same PowerShell process that launches Gradle on the Windows runner.
$ErrorActionPreference = 'Stop'
$user = [Security.Principal.WindowsIdentity]::GetCurrent().User

# Elevated runners can create files owned by Administrators even with a private ACL.
# Set only the default owner for this process and its children to the current user.
if ([Security.Principal.WindowsIdentity]::GetCurrent().Owner -ne $user) {
    Add-Type -TypeDefinition @'
using System;
using System.ComponentModel;
using System.Runtime.InteropServices;
using System.Security.Principal;
using Microsoft.Win32.SafeHandles;

public static class BuildFileOwner {
    private const int TokenOwner = 4;

    [DllImport("advapi32.dll", SetLastError = true)]
    private static extern bool SetTokenInformation(SafeAccessTokenHandle token,
        int informationClass, ref IntPtr owner, int size);

    public static void UseCurrentUser(SecurityIdentifier user) {
        using var identity = WindowsIdentity.GetCurrent(TokenAccessLevels.AdjustDefault);
        var bytes = new byte[user.BinaryLength];
        user.GetBinaryForm(bytes, 0);
        var pin = GCHandle.Alloc(bytes, GCHandleType.Pinned);
        try {
            var owner = pin.AddrOfPinnedObject();
            if (!SetTokenInformation(identity.AccessToken, TokenOwner, ref owner, IntPtr.Size))
                throw new Win32Exception(Marshal.GetLastWin32Error());
        } finally {
            pin.Free();
        }
    }
}
'@
    [BuildFileOwner]::UseCurrentUser($user)
}

# Key enrollment and credential migration require owner-only access.
# Use a full path so the SFTP tests see the same directory after canonicalization.
$acl = [Security.AccessControl.DirectorySecurity]::new()
$acl.SetAccessRuleProtection($true, $false)
$acl.SetOwner($user)
$acl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new(
  $user, 'FullControl', 'ContainerInherit,ObjectInherit', 'None', 'Allow'))
$dir = [IO.DirectoryInfo]::new((Join-Path $env:RUNNER_TEMP ([guid]::NewGuid())))
[IO.FileSystemAclExtensions]::Create($dir, $acl)
$probe = New-Item -ItemType File -Path (Join-Path $dir.FullName 'access-check')
$access = Get-Acl -LiteralPath $probe.FullName
$owned = $access.GetOwner([Security.Principal.SecurityIdentifier]) -eq $user
$private = $access.Access.Count -eq 1 -and $access.Access[0].IdentityReference.Translate(
  [Security.Principal.SecurityIdentifier]) -eq $user
Write-Host "Test file owned by runner=$owned owner-only ACL=$private"
if (!$owned -or !$private) {
    throw 'Windows tests need a private temporary directory with files owned by the runner.'
}
$env:TMP = $env:TEMP = $dir.FullName
