# Offline verification only. Propagate Python failures to the calling process.
$ErrorActionPreference = 'Stop'
$runner = Join-Path -Path $PSScriptRoot -ChildPath 'test_guard.py'
python -I -B $runner
$testExit = $LASTEXITCODE
if ($testExit -ne 0) {
    Write-Host 'Guardrail tests failed.' -ForegroundColor Red
    exit $testExit
}
Write-Host 'Local guardrail tests passed. Editor activation is a separate check.' -ForegroundColor Green
exit 0
