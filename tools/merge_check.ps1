<#
  Dry run of merging the original Material Files project into this fork. Changes nothing in the
  working tree: git merge-tree only writes objects. Lists the files that would conflict.

  Run:  powershell -File tools\merge_check.ps1
  Exit code = number of conflicting paths (0 means upstream would merge cleanly).
#>
$ErrorActionPreference = 'Stop'
Set-Location (Resolve-Path (Join-Path $PSScriptRoot '..')).Path

if (-not (git remote | Select-String -SimpleMatch 'upstream')) {
    git remote add upstream https://github.com/zhanghai/MaterialFiles.git
}
# The remote was cloned with a tag-only refspec, so name the branch explicitly.
git fetch upstream '+refs/heads/master:refs/remotes/upstream/master' 2>&1 | Out-Null
$base = git merge-base HEAD upstream/master
$ahead = git rev-list --count "$base..upstream/master"
Write-Host "Upstream has $ahead commit(s) since the last merge point ($($base.Substring(0, 8)))."
if ($ahead -eq 0) { Write-Host 'Nothing to merge.'; exit 0 }

git diff --stat "$base" upstream/master | Select-Object -Last 1 | Write-Host
$result = git merge-tree --write-tree --name-only HEAD upstream/master 2>&1 | Out-String
$conflicts = @($result -split "`n" | Where-Object { $_ -match '^CONFLICT' })
if ($conflicts.Count -eq 0) {
    Write-Host 'Clean: upstream would merge without conflicts.'
    exit 0
}
Write-Host "$($conflicts.Count) conflict(s):"
$conflicts | ForEach-Object { Write-Host "  $_" }
exit $conflicts.Count
