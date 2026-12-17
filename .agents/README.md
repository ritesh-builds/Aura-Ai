# My Todo agent guard

The [security policy](rules/guardrails.md) applies to every agent. The Python checker evaluates a subset of tool events before execution. It never executes command strings. The project uses Python 3.13 or newer and the standard library. Start sessions at the workspace root with a trusted Python interpreter on PATH.

## Registration

| Client | Project file | Scope |
| --- | --- | --- |
| Codex | [.codex/hooks.json](../.codex/hooks.json) | PreToolUse for matched shell and file tools, including apply_patch |
| Cursor | [.cursor/hooks.json](../.cursor/hooks.json) | preToolUse for matched tools with failClosed enabled |
| Claude Code | [.claude/settings.json](../.claude/settings.json) | PreToolUse for matched shell and file tools |
| Windsurf | [.windsurf/hooks.json](../.windsurf/hooks.json) | pre_run_command, pre_read_code and pre_write_code |

[hooks.json](hooks.json) inside this directory is the checker's policy data. Client registration lives in the files above. Review and trust local hooks in each client before use. In Codex CLI, inspect the exact definition under `/hooks`. Restart or reload the client if required. Review changes to the referenced Python file separately.

## Approval workflow

1. The agent presents its plan and the exact command or edit. Only a human can approve. Never paste secrets into a tool request.
2. A supported shell command or edit without approval is denied. The message contains `approval_required`, the missing grant filenames and a line in the format `issuedUnixSeconds:sha256`. For a shell command, the human can independently check the exact text with `python -I -B .agents/guard.py "Get-Location"`. This inspects the request and writes a decision record without executing the supplied command.
3. After reviewing the request, the human may paste the line into each named file under `.agents/` as plain UTF-8. Only the human may do this. An identical retry works for up to five minutes from issuance. To revoke early, the human can clear the contents. Never share grants or commit these files.
4. Every command and edit needs `APPROVED`. A supported HTTPS request also needs `ALLOW_NET`. Package installation needs both plus `ALLOW_INSTALL`. Approved builds may resolve dependencies and need network permission. Review project scripts and dependency changes separately before granting them. Each file holds one action at a time. Blank, malformed, future or expired grants confer no permission.
5. Structured single-file reads are path checked. Protected settings and policies are read-only. Secrets, audit data and human grants are inaccessible. Deletion, moves, Git, direct database access, interactive shell input, unrecognized shell syntax and unsupported matched tools are denied. A grant never overrides a denial.

A grant is a short-lived matching record, not a digital signature. A writer with direct access to the approval files could forge one. Keep policy, approval files, interpreter and hook configuration under human control with host permissions. Use client sandbox restrictions for filesystem access and network egress. Tool hooks cannot constrain programs started outside the client, project build scripts, unmatched tools, MCP, indexing, or a client that skips a failed or untrusted hook. Do not rely on hooks as the sole security boundary.

## Verification

Run `python -I -B .agents/test_guard.py` or `.agents/verify.ps1` from the root. Tests use fake approvals and an in-memory audit sink. They do not execute test command strings. The runner propagates failures.

After enabling a client, verify the registration with a harmless `Get-Location` request without a grant. Expect an approval denial before execution. Verify that the decision was recorded. If the hook did not run, stop agent execution and check client trust, working directory, Python availability and hook event support. Unit tests alone cannot verify live client activation.

New audit entries contain only the UTC epoch, decision and a fixed reason code. Existing log entries are preserved. Treat older logs as private because previous versions included raw commands. Audit write failure denies the request.

Reference guides for [Codex](https://developers.openai.com/codex/hooks/), [Cursor](https://cursor.com/docs/hooks), [Claude Code](https://code.claude.com/docs/en/hooks) and [Windsurf](https://docs.windsurf.com/windsurf/cascade/hooks).
